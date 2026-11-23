/*
 * Copyright 2021-2026 OpenAIRE AMKE
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.service;

import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.SurveyAnswerRevisionsAggregation;
import eu.openaire.observatory.utils.JSONObjectUtils;
import gr.uoa.di.madgik.catalogue.service.ModelResponseValidator;
import gr.uoa.di.madgik.catalogue.service.id.IdGenerator;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.domain.Resource;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.registry.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

@Service
public class SurveyAnswerCrudService extends AbstractCrudService<SurveyAnswer> implements CrudService<SurveyAnswer> {

    private static final Logger logger = LoggerFactory.getLogger(SurveyAnswerCrudService.class);

    private final SurveyAnswerLocks surveyAnswerLocks;
    private final IdGenerator<String> idGenerator;
    private final CacheService<String, SurveyAnswerRevisionsAggregation> cacheService;

    public SurveyAnswerCrudService(ResourceTypeService resourceTypeService,
                                   ResourceService resourceService,
                                   SearchService searchService,
                                   VersionService versionService,
                                   ParserService parserService,
                                   IdGenerator<String> idGenerator,
                                   CacheService<String, SurveyAnswerRevisionsAggregation> cacheService,
                                   ModelResponseValidator validator,
                                   SurveyAnswerLocks surveyAnswerLocks) {
        super(resourceTypeService, resourceService, searchService, versionService, parserService, validator);
        this.surveyAnswerLocks = surveyAnswerLocks;
        this.idGenerator = idGenerator;
        this.cacheService = cacheService;
    }


    @Scheduled(fixedDelay = 120_000)
    void autoSaveCache() throws ResourceNotFoundException {
        Set<String> keys = cacheService.fetchKeys("sa-*");
        for (String key : keys) {
            try (var ignored = surveyAnswerLocks.acquire(key)) {
                SurveyAnswerRevisionsAggregation sara = cacheService.fetch(key);
                if (sara != null) {
                    long active = System.currentTimeMillis() - sara.getCreated().getTime();
                    if (active > 600_000) {
                        flush(sara);
                    }
                }
            } catch (RuntimeException e) {
                logger.warn("Failed to flush cached survey answer '{}'. Skipping entry for this run.", key, e);
            }
        }
    }


    /**
     * Persists a cached draft, or discards it when its answer matches the stored one (e.g. edits that were
     * later reverted), so that no version or history entry is created without an actual change.
     */
    private void flush(SurveyAnswerRevisionsAggregation sara) throws ResourceNotFoundException {
        SurveyAnswer draft = sara.getSurveyAnswer();
        if (JSONObjectUtils.sameContent(getPersisted(draft.getId()).getAnswer(), draft.getAnswer())) {
            logger.debug("Discarding cached survey answer '{}': its answer is unchanged.", draft.getId());
            cacheService.remove(draft.getId());
            return;
        }
        update(draft.getId(), draft);
    }

    @Override
    public String createId(SurveyAnswer resource) {
        return idGenerator.createId("sa-", 8);
    }

    @Override
    public String getResourceType() {
        return "survey_answer";
    }

    @Override // DO NOT REMOVE: needed to get caught from permissions aspect
    public SurveyAnswer add(SurveyAnswer surveyAnswer) {
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(1);
        filter.addFilter("surveyId", surveyAnswer.getSurveyId());
        filter.addFilter("stakeholderId", surveyAnswer.getStakeholderId());

        if (!super.getAll(filter).getResults().isEmpty()) {
            throw new ServiceException(String.format(
                    "SurveyAnswer already exists for surveyId='%s' and stakeholderId='%s'.",
                    surveyAnswer.getSurveyId(),
                    surveyAnswer.getStakeholderId()
            ));
        }
        return super.add(surveyAnswer);
    }


    /*
     * Overridden methods to check cache and fetch most recent resources.
     */

    @Override // DO NOT REMOVE: needed to get caught from permissions aspect
    public SurveyAnswer delete(String id) {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            cacheService.remove(id);
            return super.delete(id);
        }
    }

    @Override
    public SurveyAnswer get(String id) {
        SurveyAnswerRevisionsAggregation cached = cacheService.fetch(id);
        if (cached != null) {
            return cached.getSurveyAnswer();
        }
        return super.get(id);
    }

    @Override
    public Browsing<SurveyAnswer> getAll(FacetFilter filter) {
        Browsing<SurveyAnswer> browsing = super.getAll(filter);
        browsing.setResults(browsing.getResults()
                .stream()
                .map(this::resolveMostRecent)
                .toList());
        return browsing;
    }

    @Override
    public Browsing<SurveyAnswer> getMy(FacetFilter filter) {
        Browsing<SurveyAnswer> browsing = super.getMy(filter);
        browsing.setResults(browsing.getResults()
                .stream()
                .map(this::resolveMostRecent)
                .toList());
        return browsing;
    }

    @Override
    public Set<SurveyAnswer> getWithFilter(String key, String value) {
        return super.getWithFilter(key, value)
                .stream()
                .map(this::resolveMostRecent)
                .collect(Collectors.toSet());
    }

    @Override
    public SurveyAnswer update(String id, SurveyAnswer resource) throws ResourceNotFoundException {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            cacheService.remove(id);
            return super.update(id, resource);
        }
    }

    /** Persistence-only reads: erasure must not mistake a clean draft for clean stored data. */
    public Browsing<SurveyAnswer> getAllPersisted(FacetFilter filter) {
        return super.getAll(filter);
    }

    public SurveyAnswer getPersisted(String id) {
        return super.get(id);
    }

    /** Caller holds the answer lock across reading, scrubbing and version cleanup. */
    public SurveyAnswer saveScrubbed(String id, SurveyAnswer answer) {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            return super.update(id, answer);
        }
    }

    @Override
    public SurveyAnswer restore(String id, String versionId,
                                UnaryOperator<SurveyAnswer> transform) {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            return super.restore(id, versionId, transform);
        }
    }

    private SurveyAnswer resolveMostRecent(SurveyAnswer surveyAnswer) {
        SurveyAnswerRevisionsAggregation cached = cacheService.fetch(surveyAnswer.getId());
        if (cached != null) {
            return cached.getSurveyAnswer();
        }
        return surveyAnswer;
    }

    @Override
    public Resource getResource(String id) {
        // TODO: force update if found in cache and then return??
        return super.getResource(id);
    }
}
