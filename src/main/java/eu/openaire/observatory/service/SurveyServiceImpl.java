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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.domain.*;
import eu.openaire.observatory.dto.Diff;
import eu.openaire.observatory.dto.EditorDTO;
import eu.openaire.observatory.dto.HistoryDTO;
import eu.openaire.observatory.dto.HistoryEntryDTO;
import eu.openaire.observatory.dto.Modification;
import eu.openaire.observatory.dto.Node;
import eu.openaire.observatory.dto.Progress;
import eu.openaire.observatory.dto.StakeholderInfo;
import eu.openaire.observatory.dto.SurveyAnswerCounts;
import eu.openaire.observatory.dto.SurveyAnswerInfo;
import eu.openaire.observatory.dto.SurveyAnswerMetadataDTO;
import eu.openaire.observatory.dto.SurveyPatch;
import eu.openaire.observatory.permissions.Groups;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.permissions.Permissions;
import eu.openaire.observatory.permissions.SurveyAnswerPermissions;
import eu.openaire.observatory.utils.FieldKinds;
import eu.openaire.observatory.utils.JSONObjectUtils;
import gr.uoa.di.madgik.catalogue.ui.domain.FieldType;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.domain.Value;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.catalogue.service.GenericResourceService;
import gr.uoa.di.madgik.catalogue.ui.domain.FieldType;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.catalogue.ui.domain.Section;
import gr.uoa.di.madgik.catalogue.ui.domain.UiField;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SurveyServiceImpl implements SurveyService {

    private static final Logger logger = LoggerFactory.getLogger(SurveyServiceImpl.class);

    private final CrudService<Stakeholder> stakeholderCrudService;
    private final CrudService<SurveyAnswer> surveyAnswerCrudService;
    private final GenericResourceService genericResourceService;
    private final PermissionService permissionService;
    private final ModelService modelService;
    private final UserService userService;
    private final ObjectMapper objectMapper;
    private final CacheService<String, SurveyAnswerRevisionsAggregation> cacheService;
    private final EmailSurveyService emailSurveyService;
    private final SurveySettingsService surveySettingsService;
    private final SurveyAnswerLocks surveyAnswerLocks;

    /** The most values that a facet returns */
    @org.springframework.beans.factory.annotation.Value("${elastic.aggregation.bucketSize:100}")
    private int facetSize = 100;

    public SurveyServiceImpl(CrudService<Stakeholder> stakeholderCrudService,
                             CrudService<SurveyAnswer> surveyAnswerCrudService,
                             GenericResourceService genericResourceService,
                             PermissionService permissionService,
                             ModelService modelService,
                             UserService userService,
                             ObjectMapper objectMapper,
                             CacheService<String, SurveyAnswerRevisionsAggregation> cacheService,
                             EmailSurveyService emailSurveyService,
                             SurveySettingsService surveySettingsService,
                             SurveyAnswerLocks surveyAnswerLocks) {
        this.stakeholderCrudService = stakeholderCrudService;
        this.surveyAnswerCrudService = surveyAnswerCrudService;
        this.genericResourceService = genericResourceService;
        this.permissionService = permissionService;
        this.modelService = modelService;
        this.userService = userService;
        this.objectMapper = objectMapper;
        this.cacheService = cacheService;
        this.emailSurveyService = emailSurveyService;
        this.surveySettingsService = surveySettingsService;
        this.surveyAnswerLocks = surveyAnswerLocks;
    }

    @Override
    public Browsing<Model> getByType(FacetFilter filter, String type) {
        filter.setResourceType("model");
        if (type != null && !"".equals(type)) {
            filter.addFilter("type", type);
        }
        Browsing<Model> surveyBrowsing = this.genericResourceService.getResults(filter);
        return surveyBrowsing;
    }

    @Override
    public Browsing<Model> getByStakeholder(FacetFilter filter, String stakeholderId) {
        filter.setResourceType("model");
        if (stakeholderId != null && !"".equals(stakeholderId)) {
            Stakeholder stakeholder = stakeholderCrudService.get(stakeholderId);
            filter.addFilter("type", stakeholder.getType());
        }
        Browsing<Model> surveyBrowsing = this.genericResourceService.getResults(filter);
        return surveyBrowsing;
    }

    @Override
    public SurveyAnswer getLatest(String surveyId, String stakeholderId) {
//        Model survey = genericItemService.get("model", surveyId);
        FacetFilter filter = new FacetFilter();
        filter.addFilter("surveyId", surveyId);
        filter.addFilter("stakeholderId", stakeholderId);
        applyCreationDateDescOrder(filter);

        Browsing<SurveyAnswer> answersBrowsing = surveyAnswerCrudService.getAll(filter);
        SurveyAnswer answer = null;
        if (!answersBrowsing.getResults().isEmpty()) {
            answer = answersBrowsing.getResults().get(0);
        }
        return answer;
    }

    private static void applyCreationDateDescOrder(FacetFilter filter) {
        Map<String, Object> orderType = new HashMap<>();
        orderType.put("order", "desc");
        Map<String, Object> sortBy = new HashMap<>();
        sortBy.put("creationDate", orderType);
        filter.setOrderBy(sortBy);
    }

    @Override
    public List<SurveyAnswer> getAllByStakeholder(String id) {
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(10000);
        filter.addFilter("stakeholderId", id);
        return surveyAnswerCrudService.getAll(filter).getResults();
    }

    @Override
    public SurveyAnswer update(String id, SurveyAnswer surveyAnswer, String comment, Authentication authentication) throws ResourceNotFoundException {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            Date date = new Date();
            SurveyAnswer existing = surveyAnswerCrudService.get(id);
            User user = User.of(authentication);
            String userRole = getUserRole(authentication, existing.getStakeholderId());

            surveyAnswer.setHistory(existing.getHistory());
            surveyAnswer.getHistory().addEntry(user.getId(), userRole, comment, date, History.HistoryAction.UPDATED);
            surveyAnswer.getMetadata().setModifiedBy(user.getId());
            surveyAnswer.getMetadata().setModificationDate(date);
            return surveyAnswerCrudService.update(id, surveyAnswer);
        }
    }

    @Override
    public void edit(String id, Revision revision, Authentication authentication) {
        try (var ignored = surveyAnswerLocks.acquire(id)) {
            SurveyAnswerRevisionsAggregation sara = getMostRecent(id);
            User user = User.of(authentication);
            Editor editor = new Editor();
            editor.setUser(user.getId());
            editor.setRole(getUserRole(authentication, sara.getSurveyAnswer().getStakeholderId()));
            if (sara.applyRevision(revision, editor)) {
                cacheService.save(sara.getSurveyAnswer().getId(), sara);
            }
        }
    }

    private SurveyAnswerRevisionsAggregation getMostRecent(String surveyAnswerId) {
        SurveyAnswerRevisionsAggregation sara = cacheService.fetch(surveyAnswerId);
        if (sara == null) {
            sara = new SurveyAnswerRevisionsAggregation(surveyAnswerCrudService.get(surveyAnswerId));
        }
        return sara;
    }

    @Override
    public SurveyAnswer importAnswer(String surveyAnswerId, String modelFrom, Authentication authentication) throws ResourceNotFoundException {
        Model modelToImport = modelService.get(modelFrom);
        try (var ignored = surveyAnswerLocks.acquire(surveyAnswerId)) {
            Date date = new Date();
            SurveyAnswer surveyAnswer = surveyAnswerCrudService.get(surveyAnswerId);

            Model model = modelService.get(surveyAnswer.getSurveyId());
            validateImportCompatibility(model, modelToImport);

            prefill(modelToImport, surveyAnswer);

            User user = User.of(authentication);
            String userRole = getUserRole(authentication, surveyAnswer.getStakeholderId());

            surveyAnswer.getHistory().addEntry(user.getId(), userRole, String.format("Imported data from '%s'", modelToImport.getName()), date, History.HistoryAction.IMPORTED);
            surveyAnswer.getMetadata().setModifiedBy(user.getId());
            surveyAnswer.getMetadata().setModificationDate(date);
            return surveyAnswerCrudService.update(surveyAnswerId, surveyAnswer);
        }
    }

    /**
     * Prefills a survey answer based on a previous model's response.
     * When the stakeholder has no answer for the previous model, the survey answer is set to an empty answer.
     *
     * @param previousModel the previous model to check for compatibility
     * @param surveyAnswer the survey answer to prefill
     */
    private void prefill(Model previousModel, SurveyAnswer surveyAnswer) {
        SurveyAnswer previous = getLatest(previousModel.getId(), surveyAnswer.getStakeholderId());
        JSONObject previousAnswer = previous != null && previous.getAnswer() != null ? previous.getAnswer() : new JSONObject();
        Model model = modelService.get(surveyAnswer.getSurveyId());
        JSONObject toImport = removeInactiveAnswers(previousAnswer, previousModel, model);
        surveyAnswer.setAnswer(toImport);
    }

    /**
     * Creates a copy of a previous answer without the answers of questions that are paused, deprecated
     * or deleted in the new model, or whose question changed between having and not having sub-questions.
     * The previous answer is not modified.
     *
     * @param previousAnswer the answer to import
     * @param previousModel the model the previous answer belongs to
     * @param model the model the answer is imported to
     * @return the cleaned copy of the previous answer
     */
    private JSONObject removeInactiveAnswers(JSONObject previousAnswer, Model previousModel, Model model) {
        JSONObject answer = (JSONObject) JSONValue.parse(previousAnswer.toJSONString());
        cleanAnswers(answer, answerLevelOf(nonNull(previousModel.getSections()), List.of()),
                answerLevelOf(nonNull(model.getSections()), List.of()));
        return answer;
    }

    /**
     * Removes from the answers of a level the ones whose section or question is deleted or inactive in the new
     * model, together with everything under them, and cleans the remaining ones (recursive).
     *
     * @param answers the answers of the current level (object, or list of objects for repeatable groups)
     * @param previousLevel the current level in the previous model
     * @param level the current level in the new model
     */
    private void cleanAnswers(Object answers, AnswerLevel previousLevel, AnswerLevel level) {
        if (answers instanceof List<?> list) {
            for (Object element : list) {
                cleanAnswers(element, previousLevel, level);
            }
        } else if (answers instanceof Map<?, ?> map) {
            for (Map.Entry<String, AnswerLevel> previousSection : previousLevel.sections().entrySet()) {
                String name = previousSection.getKey();
                if (!map.containsKey(name)) {
                    continue;
                }
                AnswerLevel section = level.sections().get(name);
                if (section == null) {
                    map.remove(name);
                } else {
                    cleanAnswers(map.get(name), previousSection.getValue(), section);
                }
            }
            for (Map.Entry<String, Question> previousQuestion : previousLevel.questions().entrySet()) {
                String name = previousQuestion.getKey();
                if (!map.containsKey(name)) {
                    continue;
                }
                Question question = level.questions().get(name);
                if (question == null || !question.active()
                        || question.hasSubQuestions() != previousQuestion.getValue().hasSubQuestions()) {
                    map.remove(name);
                } else if (question.hasSubQuestions()) {
                    cleanAnswers(map.get(name), previousQuestion.getValue().subQuestions(), question.subQuestions());
                }
            }
        }
    }

    /**
     * Builds one level of the answer structure of a model. The given fields and the fields of the given sections
     * are questions of this level. A section with subsections also gets a nested level under its name, containing
     * its subsections (recursive). Same-named fields or sections of a level are merged, as they share one key in
     * the answer.
     *
     * @param sections the sections of the level
     * @param fields the fields of the level
     * @return the level
     */
    private static AnswerLevel answerLevelOf(List<Section> sections, List<UiField> fields) {
        Map<String, List<UiField>> fieldsByName = new HashMap<>();
        Map<String, List<Section>> subSectionsByName = new HashMap<>();
        List<UiField> allFields = new ArrayList<>(fields);
        for (Section section : sections) {
            allFields.addAll(nonNull(section.getFields()));
            if (section.getSubSections() != null) {
                subSectionsByName.computeIfAbsent(section.getName(), k -> new ArrayList<>()).addAll(section.getSubSections());
            }
        }
        for (UiField field : allFields) {
            fieldsByName.computeIfAbsent(field.getName(), k -> new ArrayList<>()).add(field);
        }

        Map<String, AnswerLevel> levels = new HashMap<>();
        subSectionsByName.forEach((name, subSections) -> levels.put(name, answerLevelOf(subSections, List.of())));
        Map<String, Question> questions = new HashMap<>();
        fieldsByName.forEach((name, sameNamed) -> questions.put(name, questionOf(sameNamed)));
        return new AnswerLevel(levels, questions);
    }

    /**
     * Merges same-named fields into one question. The question is active if any of the fields is active,
     * and its sub-questions are the sub-fields of all the fields.
     *
     * @param fields the fields sharing a name in one level
     * @return the question
     */
    private static Question questionOf(List<UiField> fields) {
        boolean active = fields.stream().anyMatch(field -> !isInactive(field));
        List<UiField> subFields = fields.stream().flatMap(field -> nonNull(field.getSubFields()).stream()).toList();
        return new Question(active, subFields.isEmpty() ? null : answerLevelOf(List.of(), subFields));
    }

    private static boolean isInactive(UiField field) {
        return field.isDeprecated() || FieldKinds.PAUSED.equals(field.getKind());
    }

    /**
     * A level of an answer: the nested section levels and the questions it contains, by their key in the answer.
     */
    private record AnswerLevel(Map<String, AnswerLevel> sections, Map<String, Question> questions) {
    }

    /**
     * A question of an answer level.
     *
     * @param active whether the question is asked
     * @param subQuestions the level of its sub-questions, or null if it has none
     */
    private record Question(boolean active, AnswerLevel subQuestions) {
        boolean hasSubQuestions() {
            return subQuestions != null;
        }
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list != null ? list : List.of();
    }

    /**
     * Ensure whether a previous model is <b>compatible</b> to be imported in a new model.
     *
     * @param model the new model
     * @param previousModel the model from which to import data
     * @throws UnsupportedOperationException when the models are incompatible
     */
    private void validateImportCompatibility(Model model, Model previousModel) {
        if (!model.getConfiguration().isPrefillable() || model.getConfiguration().getImportFrom() == null
                || model.getConfiguration().getImportFrom().isEmpty() || !model.getConfiguration().getImportFrom().contains(previousModel.getId())) {
            throw new UnsupportedOperationException("Import from '" + previousModel.getName() + "' is not supported.");
        }
    }

    @Override
    public SurveyAnswer updateAnswer(String surveyAnswerId, JSONObject answer, String comment, Authentication authentication) throws ResourceNotFoundException {
        try (var ignored = surveyAnswerLocks.acquire(surveyAnswerId)) {
            Date date = new Date();
            SurveyAnswer surveyAnswer = surveyAnswerCrudService.get(surveyAnswerId);
            if (!hasChanged(surveyAnswer.getAnswer(), answer)) {
                return surveyAnswer;
            }
            User user = User.of(authentication);
            String userRole = getUserRole(authentication, surveyAnswer.getStakeholderId());

            surveyAnswer.setAnswer(answer);
            surveyAnswer.getHistory().addEntry(user.getId(), userRole, comment, date, History.HistoryAction.UPDATED);
            surveyAnswer.getMetadata().setModifiedBy(user.getId());
            surveyAnswer.getMetadata().setModificationDate(date);
            return surveyAnswerCrudService.update(surveyAnswerId, surveyAnswer);
        }
    }

    @Override
    public Diff surveyAnswerDiff(String surveyAnswerId, String version1Id, String version2Id) {
        SurveyAnswer answer1 = surveyAnswerCrudService.getVersion(surveyAnswerId, version1Id);
        SurveyAnswer answer2 = surveyAnswerCrudService.getVersion(surveyAnswerId, version2Id);
        JsonNode node1 = null;
        JsonNode node2 = null;
        try {
            node1 = objectMapper.readTree(answer1.getAnswer().toJSONString());
            node2 = objectMapper.readTree(answer2.getAnswer().toJSONString());
        } catch (JsonProcessingException e) {
            logger.error("Could not parse versions [{}] and [{}] of survey answer [{}] for diffing",
                    version1Id, version2Id, surveyAnswerId, e);
        }
        Diff diff = new Diff();
        if (node1 != null && node2 != null && !node1.equals(node2)) {
            diff.setDifferences(getDiff(node2, node1));
        }
        return diff;
    }

    List<Node> getDiff(JsonNode latestRoot, JsonNode previousRoot) {
        List<Node> differences = new LinkedList<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = latestRoot.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> entry = it.next();
            if (previousRoot == null) {
                // skip children fields (show change only on top level field)
//                if (!entry.getValue().isNull()) {
//                    differences.add(new Node(entry.getKey(), new Modification(null, entry.getValue()), getDiff(entry.getValue(), null)));
//                }
            } else if (!entry.getValue().isNull() && previousRoot.get(entry.getKey()) != null && !previousRoot.get(entry.getKey()).isNull()) {
                if (entry.getValue().isMissingNode() != previousRoot.get(entry.getKey()).isMissingNode()
                        || (entry.getValue().isArray() && (!entry.getValue().equals(previousRoot.get(entry.getKey()))))) {
                    differences.add(new Node(entry.getKey(), new Modification(previousRoot.get(entry.getKey()), entry.getValue()), getDiff(entry.getValue(), previousRoot.get(entry.getKey()))));
                }
                List<Node> inside = getDiff(entry.getValue(), previousRoot.get(entry.getKey()));
                if (!inside.isEmpty()) {
                    differences.add(new Node(entry.getKey(), null, inside));
                }
            } else if (!entry.getValue().equals(previousRoot.get(entry.getKey()))) {
                differences.add(new Node(entry.getKey(), new Modification(previousRoot.get(entry.getKey()), entry.getValue()), getDiff(entry.getValue(), previousRoot.get(entry.getKey()))));
            }
        }
        return differences;
    }

    private boolean hasChanged(JSONObject before, JSONObject after) {
        JsonNode b;
        JsonNode a;
        try {
            b = objectMapper.readTree(before.toJSONString());
            a = objectMapper.readTree(after.toJSONString());
            return !b.equals(a);
        } catch (JsonProcessingException e) {
            logger.error("Error reading json.", e);
        }
        return true;
    }

    @Override
    public SurveyAnswer setAnswerValidated(String answerId, boolean validated, Authentication authentication) throws ResourceNotFoundException {
        SurveyAnswer validatedAnswer;
        String validatedBy;
        try (var ignored = surveyAnswerLocks.acquire(answerId)) {
            Date date = new Date();
            SurveyAnswer surveyAnswer = surveyAnswerCrudService.get(answerId);
            User user = User.of(authentication);
            String userRole = getUserRole(authentication, surveyAnswer.getStakeholderId());
            if (surveyAnswer.isValidated() == validated) {
                return surveyAnswer;
            }
            History.HistoryAction action = validated ? History.HistoryAction.VALIDATED : History.HistoryAction.INVALIDATED;
            surveyAnswer.getHistory().addEntry(user.getId(), userRole, "", date, action);
            surveyAnswer.getMetadata().setModifiedBy(user.getId());
            surveyAnswer.getMetadata().setModificationDate(date);
            if (!validated) {
                return invalidateAnswer(surveyAnswer);
            }
            validatedAnswer = validateAnswer(surveyAnswer);
            validatedBy = user.getId();
        }
        notifyValidationIfNeeded(validatedAnswer, validatedBy);
        return validatedAnswer;
    }

    /**
     * <p>Notifies the Coordinators and Administrators of the answer's type that it has been validated.</p>
     * <p>Skipped only when the survey type's {@link SurveySettings#isNotifyOnValidation() notifyOnValidation}
     * flag is explicitly disabled.</p>
     */
    private void notifyValidationIfNeeded(SurveyAnswer answer, String validatedBy) {
        try {
            if (!shouldNotifyOnValidation(answer.getType())) return;
            emailSurveyService.notifyAnswerValidated(answer, validatedBy);
        } catch (Exception e) {
            logger.warn("Failed to send answer validated email [answerId={}]", answer.getId(), e);
        }
    }

    /**
     * <p>{@link SurveySettingsService#getByType(String) getByType} throws when no settings record exists
     * for the type rather than returning null. A missing record means "not configured" and defaults to
     * notifying &mdash; treating it as "do not notify" would silence the feature everywhere, since no
     * survey type has a settings record until someone creates one.</p>
     */
    private boolean shouldNotifyOnValidation(String surveyType) {
        try {
            SurveySettings settings = surveySettingsService.getByType(surveyType);
            return settings == null || settings.isNotifyOnValidation();
        } catch (ResourceNotFoundException e) {
            return true;
        }
    }

    @Override
    public List<SurveyAnswer> generateAnswers(String surveyId, Authentication authentication) {
        Model survey = genericResourceService.get("model", surveyId);
        if (logger.isDebugEnabled()) {
            logger.debug("Generating new cycle of Survey Answers for Survey: [id={}] [name={}]",
                    survey.getId(), survey.getName());
        }
        List<SurveyAnswer> surveyAnswers = new ArrayList<>();
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(10000);
        filter.addFilter("type", survey.getType());
        List<Stakeholder> stakeholders = this.stakeholderCrudService.getAll(filter).getResults();

        for (Stakeholder stakeholder : stakeholders) {
            SurveyAnswer answer = getOrGenerateAnswer(stakeholder, survey, authentication);
            surveyAnswers.add(answer);
        }
        return surveyAnswers;
    }

    @Override
    public SurveyAnswer generateStakeholderAnswer(String stakeholderId, String surveyId, Authentication authentication) {
        Stakeholder stakeholder = stakeholderCrudService.get(stakeholderId);
        Model survey = genericResourceService.get("model", surveyId);
        return getOrGenerateAnswer(stakeholder, survey, authentication);
    }

    private SurveyAnswer getOrGenerateAnswer(Stakeholder stakeholder, Model survey, Authentication authentication) {
        SurveyAnswer existing = getLatest(survey.getId(), stakeholder.getId());
        if (existing != null) {
            if (logger.isDebugEnabled()) {
                logger.debug("Reusing existing SurveyAnswer: [surveyId={}] [stakeholderId={}] [answerId={}]",
                        survey.getId(), stakeholder.getId(), existing.getId());
            }
            return existing;
        }
        return generateAnswer(stakeholder, survey, authentication);
    }

    private SurveyAnswer generateAnswer(Stakeholder stakeholder, Model survey, Authentication authentication) {
        logger.info("Generating SurveyAnswer: [surveyId={}] [stakeholderId={}]", survey.getId(), stakeholder.getId());
        Metadata metadata = new Metadata(authentication);
        Date creationDate = metadata.getCreationDate();
        User user = User.of(authentication);
        String userRole = getUserRole(authentication, stakeholder.getId());

        // create answer for every stakeholder
        SurveyAnswer surveyAnswer = new SurveyAnswer();
        surveyAnswer.setMetadata(metadata);
        surveyAnswer.getHistory().addEntry(user.getId(), userRole, "", creationDate, History.HistoryAction.CREATED);

        surveyAnswer.setStakeholderId(stakeholder.getId());
        surveyAnswer.setSurveyId(survey.getId());
        surveyAnswer.setType(survey.getType());

        surveyAnswer = surveyAnswerCrudService.add(surveyAnswer);

        return surveyAnswer;
    }

    @Override
    public Map<String, SurveyAnswerCounts> countAnswers(String type) {
        Map<String, Long> validated = countAnswersBySurvey(type, "validated");
        Map<String, Long> published = countAnswersBySurvey(type, "published");
        Map<String, Long> both = countAnswersBySurvey(type, "validated", "published");

        Map<String, SurveyAnswerCounts> counts = new HashMap<>();
        countAnswersBySurvey(type).forEach((surveyId, total) -> {
            long responded = validated.getOrDefault(surveyId, 0L) + published.getOrDefault(surveyId, 0L) - both.getOrDefault(surveyId, 0L);
            counts.put(surveyId, new SurveyAnswerCounts(responded, total));
        });
        return counts;
    }

    /**
     * Counts the answers that have all the given flags set, by survey id.
     */
    private Map<String, Long> countAnswersBySurvey(String type, String... flags) {
        FacetFilter filter = new FacetFilter();
        filter.setResourceType("survey_answer");
        filter.setQuantity(0);
        filter.setBrowseBy(List.of("surveyId"));
        filter.addFilter("type", type);
        for (String flag : flags) {
            filter.addFilter(flag, true);
        }
        Map<String, Long> counts = genericResourceService.<SurveyAnswer>getResults(filter).getFacets()
                .stream()
                .filter(facet -> "surveyId".equals(facet.getField()))
                .flatMap(facet -> facet.getValues().stream())
                .collect(Collectors.toMap(Value::getValue, Value::getCount));
        if (counts.size() >= facetSize) {
            logger.warn("The answer counts of type [{}] may miss surveys: they cover {} surveys, the most that a facet returns", type, counts.size());
        }
        return counts;
    }

    @Override
    public Browsing<SurveyAnswerInfo> browseSurveyAnswersInfo(FacetFilter filter) {
        return browseSurveyAnswersInfo(filter, true);
    }

    @Override
    public Browsing<SurveyAnswerInfo> browseSurveyAnswersInfo(FacetFilter filter, boolean facets) {
        filter.setResourceType("survey_answer");
        Browsing<SurveyAnswer> surveyAnswerBrowsing = genericResourceService.getResults(filter);
        Browsing<SurveyAnswerInfo> surveyAnswerInfoBrowsing = new Browsing<>();
        surveyAnswerInfoBrowsing.setFrom(surveyAnswerBrowsing.getFrom());
        surveyAnswerInfoBrowsing.setTo(surveyAnswerBrowsing.getTo());
        surveyAnswerInfoBrowsing.setTotal(surveyAnswerBrowsing.getTotal());
        surveyAnswerInfoBrowsing.setFacets(facets ? surveyAnswerBrowsing.getFacets() : new ArrayList<>());

        // Pre-fetch all stakeholders to reduce db calls for every survey answer
        FacetFilter stakeholdersFilter = new FacetFilter();
        stakeholdersFilter.setResourceType("stakeholder");
        stakeholdersFilter.setQuantity(10000);
        Browsing<Stakeholder> stakeholders = genericResourceService.getResults(stakeholdersFilter);
        Map<String, StakeholderInfo> stakeholdersMap = stakeholders.getResults()
                .stream()
                .map(StakeholderInfo::of)
                .collect(Collectors.toMap(StakeholderInfo::getId, Function.identity()));

        // Pre-fetch models to Map to reduce db calls for every survey answer
        Set<String> models = surveyAnswerBrowsing.getResults()
                .stream()
                .map(SurveyAnswer::getSurveyId)
                .collect(Collectors.toSet());
        Map<String, Model> modelsMap = new HashMap<>();
        for (String modelId : models) {
            findSurvey(modelId).ifPresent(model -> modelsMap.put(modelId, model));
        }

        List<SurveyAnswerInfo> results = new ArrayList<>();
        for (SurveyAnswer answer : surveyAnswerBrowsing.getResults()) {
            if (logger.isDebugEnabled()) {
                logger.debug("SurveyAnswer [id={}]", answer.getId());
            }

            // Replaced db call with map.get() to speedup execution.
            Model survey = modelsMap.get(answer.getSurveyId());
            if (survey == null) {
                logger.warn("Skipping SurveyAnswer [id={}]: survey [id={}] does not exist", answer.getId(), answer.getSurveyId());
                continue;
            }
            // Replaced db call with map.get() to speedup execution.
            StakeholderInfo stakeholderInfo = stakeholdersMap.get(answer.getStakeholderId());

            SurveyAnswerInfo info = SurveyAnswerInfo.composeFrom(answer, survey, stakeholderInfo);
            setProgress(info, answer, survey);
            results.add(info);
        }
        surveyAnswerInfoBrowsing.setResults(results);
        return surveyAnswerInfoBrowsing;
    }

    private Optional<Model> findSurvey(String surveyId) {
        try {
            return Optional.of(genericResourceService.get("model", surveyId));
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }

    private void setProgress(SurveyAnswerInfo info, SurveyAnswer surveyAnswer, Model survey) {
        Map<String, UiField> sectionFieldsMap;

        Progress required = new Progress();
        Progress total = new Progress();

        for (Section section : survey.getSections()) {
            Map<String, ?> answer = (Map) surveyAnswer.getAnswer();
            if (answer != null && !answer.isEmpty() && answer.get(section.getName()) != null) {
                answer = (Map) surveyAnswer.getAnswer().get(section.getName());
            }
            sectionFieldsMap = getFieldsMap(modelService.getSectionFields(section));
            for (UiField field : sectionFieldsMap.values()) {
                if ("question".equals(field.getKind())) {
                    total.addToTotal(1);
                    if (Boolean.TRUE.equals(field.getForm().getMandatory())) {
                        required.addToTotal(1);
                    }

                    if (fieldIsAnswered(field, answer, sectionFieldsMap)) {
                        total.addToCurrent(1);
                        if (Boolean.TRUE.equals(field.getForm().getMandatory())) {
                            required.addToCurrent(1);
                        }
                    }
                }
            }
        }

        info.setProgressRequired(required);
        info.setProgressTotal(total);

    }

    public Map<String, UiField> getFieldsMap(List<UiField> fields) {
        Map<String, UiField> allFieldsMap = new TreeMap<>();

        for (UiField field : fields) {
            allFieldsMap.put(field.getId(), field);
        }
        return allFieldsMap;
    }

    private boolean fieldIsAnswered(UiField field, Map<String, ?> chapterAnswer, Map<String, UiField> allFields) {
        if (chapterAnswer != null && !chapterAnswer.isEmpty()) {
            if (field.getTypeInfo().getType() != FieldType.composite) {
                return getValueFromAnswer(field, chapterAnswer, allFields) != null;
            }
            for (UiField f : field.getSubFields()) {
                if (getValueFromAnswer(f, chapterAnswer, allFields) != null)
                    return true;
            }
        }
        return false;
    }

    @Override
    public Object getValueFromAnswer(UiField field, Map<String, ?> answer, Map<String, UiField> allFields) {
        if (answer == null) {
            return null;
        }
        Deque<UiField> fields = new ArrayDeque<>();
        while (field != null) {
            fields.push(field);
            field = field.getParentId() != null ? allFields.get(field.getParentId()) : null;
        }

        Object object = answer;
        while (!fields.isEmpty()) {
            field = fields.pop();
            if (object instanceof Map) {
                if (((Map) object).get(field.getName()) != null) {
                    object = ((Map) object).get(field.getName());
                } else {
                    return null;
                }
            }
        }
        if ("".equals(object)) {
            object = null;
        } else if (object instanceof Map) {
            return checkIfContainsNonNull((Map) object) ? true : null;
        }
        return object;
    }

    boolean checkIfContainsNonNull(Map<String, ?> object) {
        boolean contains = false;
        for (Object obj : object.values()) {
            if (obj == null) {
                continue;
            } else if (obj instanceof Map) {
                contains = checkIfContainsNonNull((Map) obj);
                if (contains) {
                    break;
                }
            } else {
                return true;
            }
        }
        return contains;
    }

    @Override
    public void lockSurveyAndAnswers(String surveyId, boolean lock) {
        Model survey = modelService.get(surveyId);
        survey.setLocked(lock);
        boolean open = SurveyAnswerPermissions.isOpen(survey);
        Set<Stakeholder> stakeholders = stakeholderCrudService.getWithFilter("type", survey.getType());
        Set<String> permissions = Collections.singleton(Permissions.WRITE.getKey());
        Set<String> managerPermissions = Set.of(Permissions.WRITE.getKey(), Permissions.MANAGE.getKey());
        for (Stakeholder stakeholder : stakeholders) {
            SurveyAnswer answer = getLatest(surveyId, stakeholder.getId());
            if (answer == null)
                continue;
            if (lock) {
                permissionService.removePermissions(stakeholder.getAdmins(), managerPermissions, Collections.singleton(answer.getId()));
                permissionService.removePermissions(stakeholder.getMembers(), permissions, Collections.singleton(answer.getId()));
            } else {
                permissionService.addPermissions(stakeholder.getAdmins(), SurveyAnswerPermissions.forManager(open, answer.isValidated()), Collections.singleton(answer.getId()), Groups.STAKEHOLDER_MANAGER.getKey());
                permissionService.addPermissions(stakeholder.getMembers(), SurveyAnswerPermissions.forContributor(open, answer.isValidated()), Collections.singleton(answer.getId()), Groups.STAKEHOLDER_CONTRIBUTOR.getKey());
            }
        }
        modelService.update(surveyId, survey);
    }

    @Override
    public Model patchSurvey(String surveyId, SurveyPatch patch, Authentication authentication) {
        Model survey = modelService.get(surveyId);
        patch.applyTo(survey);
        survey.setModifiedBy(User.getId(authentication));
        survey.setModificationDate(new Date());
        return modelService.update(surveyId, survey);
    }

    @Override
    public HistoryDTO getHistory(String surveyAnswerId) {
        HistoryDTO history = surveyAnswerCrudService.getHistory(surveyAnswerId, this::createHistoryEntry);
        return enrichHistory(history);
    }

    private HistoryDTO enrichHistory(HistoryDTO history) {
        List<HistoryEntryDTO> restored = history.getEntries()
                .stream()
                .filter(entry -> Objects.equals(entry.getAction().getType(), History.HistoryAction.RESTORED))
                .toList();
        if (!restored.isEmpty()) {
            Map<String, HistoryEntryDTO> byVersion = history.getEntries().stream().collect(Collectors.toMap(HistoryEntryDTO::getVersion, Function.identity()));
            for (HistoryEntryDTO entry : restored) {
                entry.getAction().setPointsTo(byVersion.get(entry.getAction().getRegistryVersion()));
            }
        }

        // Enrich Editors
        for (HistoryEntryDTO entryDTO : history.getEntries()) {
            for (EditorDTO editorDTO : entryDTO.getEditors()) {
                if (editorDTO.getEmail() == null || editorDTO.getEmail().isEmpty()) {
                    editorDTO.setFullname("unknown");
                    continue;
                }
                try {
                    User user = userService.get(editorDTO.getEmail());
                    editorDTO.setFullname(user.getFullname());
                } catch (ResourceNotFoundException e) {
                    editorDTO.setFullname("unknown");
                }
            }
        }
        return history;
    }

    private HistoryEntryDTO createHistoryEntry(Object object) {
        HistoryEntryDTO entry = new HistoryEntryDTO();
        if (object instanceof SurveyAnswer) {
            List<HistoryEntry> historyEntryList = ((SurveyAnswer) object).getHistory().getEntries();
            HistoryEntry latest = historyEntryList.get(historyEntryList.size() - 1);
            entry = HistoryEntryDTO.of(latest, resolveLatestEditor(latest));
        }
        return entry;
    }

    /**
     * Resolves the identity behind a history entry, for the deprecated flat fields on
     * {@link HistoryEntryDTO}. Reads the structured editor list rather than parsing
     * {@code metadata.modifiedBy}: that field carries a comma-joined list of everyone who edited
     * during a session, so the previous {@code userId.split(",", 2)[0]} reported whoever edited
     * <em>first</em> and silently dropped the rest. Taking the last editor reports the most recent
     * one instead, and is multi-editor correct by construction.
     *
     * <p>Falls back to the deprecated {@link HistoryEntry#getUserId()} for rows that predate the
     * editors list. Also removes a latent NPE: a null {@code modifiedBy} used to throw inside a
     * {@code try} that only caught {@link ResourceNotFoundException}.
     */
    private User resolveLatestEditor(HistoryEntry historyEntry) {
        String userId = null;
        if (historyEntry.getEditors() != null && !historyEntry.getEditors().isEmpty()) {
            userId = historyEntry.getEditors().get(historyEntry.getEditors().size() - 1).getUser();
        }
        if (userId == null) {
            userId = historyEntry.getUserId();
        }
        if (userId == null) {
            return new User();
        }
        try {
            return userService.get(userId);
        } catch (ResourceNotFoundException e) {
            User user = new User();
            user.setId(userId);
            return user;
        }
    }

    @Override
    public SurveyAnswerMetadataDTO getPublicMetadata(String surveyAnswerId) {
        SurveyAnswerMetadataDTO metadata = new SurveyAnswerMetadataDTO();
        SurveyAnswer surveyAnswer = this.surveyAnswerCrudService.get(surveyAnswerId);
        metadata.setLastUpdate(surveyAnswer.getMetadata().getModificationDate());
        Map<String, User> editors = new TreeMap<>();
        for (HistoryEntry entry : surveyAnswer.getHistory().getEntries()) {
            if (entry.getAction() == History.HistoryAction.UPDATED
                    || entry.getAction() == History.HistoryAction.VALIDATED) {
                if (entry.getUserId() != null) { // userId is legacy; entries created after the editors list existed never populate it
                    editors.putIfAbsent(entry.getUserId(), userService.getUser(entry.getUserId()));
                }
                for (Editor editor : Objects.requireNonNullElse(entry.getEditors(), new ArrayList<Editor>())) {
                    if (editor.getUser() != null) {
                        editors.putIfAbsent(editor.getUser(), userService.getUser(editor.getUser()));
                    }
                }
            }
        }
        metadata.setEditors(editors.values());
        return metadata;
    }

    @Override
    public List<String> getCountriesWithValidatedAnswer(String surveyId) {
        Model survey = genericResourceService.get("model", surveyId);
        // same rule as the tsv export: a stakeholder counts only if its latest answer is validated right now
        return stakeholderCrudService.getWithFilter("type", survey.getType())
                .stream()
                .filter(sh -> {
                    SurveyAnswer latest = getLatest(surveyId, sh.getId());
                    return latest != null && latest.isValidated();
                })
                .map(Stakeholder::getCountry)
                .sorted()
                .collect(Collectors.toList());
    }

    @Override
    public SurveyAnswer restore(String surveyAnswerId, String versionId) {
        try (var ignored = surveyAnswerLocks.acquire(surveyAnswerId)) {
            return surveyAnswerCrudService.restore(surveyAnswerId, versionId, a -> createRestoreHistory(a, versionId));
        }
    }

    private SurveyAnswer createRestoreHistory(SurveyAnswer answer, String version) {
        Date now = new Date();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = User.of(authentication);
        String userRole = getUserRole(authentication, answer.getStakeholderId());

        Metadata metadata = answer.getMetadata();
        metadata.setModifiedBy(user.getId());
        metadata.setModificationDate(now);
        answer.setMetadata(metadata);
        answer.getHistory().addEntry(user.getId(), userRole, "", now, History.HistoryAction.RESTORED, version);

        return answer;
    }

    private SurveyAnswer validateAnswer(SurveyAnswer surveyAnswer) throws ResourceNotFoundException {
        Stakeholder stakeholder = stakeholderCrudService.get(surveyAnswer.getStakeholderId());
        Set<String> members = new HashSet<>(stakeholder.getAdmins());
        members.addAll(stakeholder.getMembers());
        permissionService.removePermissions(
                members,
                Collections.singletonList(Permissions.WRITE.getKey()),
                Collections.singletonList(surveyAnswer.getId())
        );
        surveyAnswer.setValidated(true);
        return surveyAnswerCrudService.update(surveyAnswer.getId(), surveyAnswer);
    }

    private SurveyAnswer invalidateAnswer(SurveyAnswer surveyAnswer) throws ResourceNotFoundException {
        Stakeholder stakeholder = stakeholderCrudService.get(surveyAnswer.getStakeholderId());
        boolean open = isSurveyOpen(surveyAnswer.getSurveyId());
        List<String> answerIds = Collections.singletonList(surveyAnswer.getId());
        permissionService.addPermissions(stakeholder.getAdmins(), SurveyAnswerPermissions.forManager(open, false), answerIds, Groups.STAKEHOLDER_MANAGER.getKey());
        permissionService.addPermissions(stakeholder.getMembers(), SurveyAnswerPermissions.forContributor(open, false), answerIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());
        surveyAnswer.setValidated(false);
        return surveyAnswerCrudService.update(surveyAnswer.getId(), surveyAnswer);
    }

    /**
     * @return whether the survey is open; false if it doesn't exist.
     */
    private boolean isSurveyOpen(String surveyId) {
        try {
            return SurveyAnswerPermissions.isOpen(modelService.get(surveyId));
        } catch (ResourceNotFoundException e) {
            logger.warn("Survey not found, treating it as closed [surveyId={}]", surveyId);
            return false;
        }
    }

    public String getUserRole(Authentication authentication, String stakeholderId) {
        UserInfo userInfo = userService.getUserInfo(authentication);

        for (GrantedAuthority grantedAuth : authentication.getAuthorities()) {
            if (grantedAuth.getAuthority().contains("ADMIN")) {
                return Roles.Administrative.ADMINISTRATOR.getRoleName();
            }
        }

        Stakeholder stakeholder = stakeholderCrudService.get(stakeholderId);
        if (userInfo.getCoordinators() != null && userInfo.getCoordinators().stream().anyMatch(coordinator -> coordinator.getType().equals(stakeholder.getType()))) {
            return Roles.Coordinator.COORDINATOR_MEMBER.getRoleName();
        }
        if (stakeholder.getAdmins() != null && stakeholder.getAdmins().contains(userInfo.getUser().getId())) {
            return Roles.Stakeholder.MANAGER.getRoleName();
        }
        if (stakeholder.getMembers() != null && stakeholder.getMembers().contains(userInfo.getUser().getId())) {
            return Roles.Stakeholder.CONTRIBUTOR.getRoleName();
        }
        return null;
    }
}
