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

package eu.openaire.observatory.controller;

import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.User;
import eu.openaire.observatory.domain.UserGroup;
import eu.openaire.observatory.dto.Diff;
import eu.openaire.observatory.dto.HistoryDTO;
import eu.openaire.observatory.dto.SurveyAnswerCounts;
import eu.openaire.observatory.dto.SurveyAnswerInfo;
import eu.openaire.observatory.dto.SurveyAnswerMetadataDTO;
import eu.openaire.observatory.dto.SurveyPatch;
import eu.openaire.observatory.dto.SurveySummary;
import eu.openaire.observatory.service.*;
import gr.uoa.di.madgik.catalogue.controller.FormsController;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.exception.ResourceException;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Parameter;
import org.json.simple.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
public class SurveyController {

    private static final Logger logger = LoggerFactory.getLogger(SurveyController.class);

    private final FormsController formsController;
    private final CrudService<SurveyAnswer> surveyAnswerService;
    private final SurveyService surveyService;
    private final StakeholderService stakeholderService;
    private final CoordinatorService coordinatorService;
    private final AdministratorService administratorService;

    public SurveyController(FormsController formsController,
                            CrudService<SurveyAnswer> surveyAnswerService,
                            SurveyService surveyService,
                            StakeholderService stakeholderService,
                            CoordinatorService coordinatorService,
                            AdministratorService administratorService) {
        this.formsController = formsController;
        this.surveyAnswerService = surveyAnswerService;
        this.surveyService = surveyService;
        this.stakeholderService = stakeholderService;
        this.coordinatorService = coordinatorService;
        this.administratorService = administratorService;
    }

    /*-------------------------------------*/
    /*               Surveys               */
    /*-------------------------------------*/

    @GetMapping("surveys/{id}")
//    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Model> getSurvey(@PathVariable("id") String id) {
        return formsController.getModel(id);
    }

    @GetMapping("surveys")
    public ResponseEntity<Browsing<Model>> getSurveysByStakeholderOrType(@Parameter(hidden = true) @RequestParam MultiValueMap<String, Object> allRequestParams, @RequestParam(value = "stakeholderId", defaultValue = "") String stakeholderId, @RequestParam(value = "type", defaultValue = "") String type) {
        return new ResponseEntity<>(browseSurveys(allRequestParams, stakeholderId, type), HttpStatus.OK);
    }

    @GetMapping(value = "surveys", params = "summary=true")
    public ResponseEntity<Browsing<SurveySummary>> getSurveySummariesByStakeholderOrType(@Parameter(hidden = true) @RequestParam MultiValueMap<String, Object> allRequestParams, @RequestParam(value = "stakeholderId", defaultValue = "") String stakeholderId, @RequestParam(value = "type", defaultValue = "") String type) {
        Browsing<Model> surveys = browseSurveys(allRequestParams, stakeholderId, type);
        Browsing<SurveySummary> summaries = new Browsing<>();
        summaries.setTotal(surveys.getTotal());
        summaries.setFrom(surveys.getFrom());
        summaries.setTo(surveys.getTo());
        summaries.setFacets(surveys.getFacets());
        summaries.setResults(surveys.getResults().stream().map(SurveySummary::of).toList());
        return new ResponseEntity<>(summaries, HttpStatus.OK);
    }

    private Browsing<Model> browseSurveys(MultiValueMap<String, Object> allRequestParams, String stakeholderId, String type) {
        allRequestParams.remove("stakeholderId");
        allRequestParams.remove("summary");
        FacetFilter filter = FacetFilter.from(allRequestParams);
        if (StringUtils.hasText(stakeholderId)) {
            return surveyService.getByStakeholder(filter, stakeholderId);
        }
        return surveyService.getByType(filter, type);
    }

    @PostMapping("surveys")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Model> addSurvey(@RequestBody Model survey, @Parameter(hidden = true) Authentication authentication) {
        survey.setCreatedBy(User.getId(authentication));
        survey.setModifiedBy(survey.getCreatedBy());
        Date date = new Date();
        survey.setCreationDate(date);
        survey.setModificationDate(date);
        return formsController.addModel(survey);
    }

    @PutMapping("surveys/{id}")
    @PreAuthorize("hasAuthority('ADMIN') or (hasCoordinatorAccessOnSurvey(#id) and isCoordinatorOfType(#survey.type))")
    public ResponseEntity<Model> updateSurvey(@PathVariable("id") String id, @RequestBody Model survey, @Parameter(hidden = true) Authentication authentication) {
        survey.setModifiedBy(User.getId(authentication));
        survey.setModificationDate(new Date());
        // only the lock endpoint changes the lock, because it also changes the permissions
        survey.setLocked(formsController.getModel(id).getBody().isLocked());
        return formsController.updateModel(id, survey);
    }

    @PatchMapping("surveys/{id}")
    @PreAuthorize("hasAuthority('ADMIN') or hasCoordinatorAccessOnSurvey(#id)")
    public ResponseEntity<SurveySummary> patchSurvey(@PathVariable("id") String id, @RequestBody SurveyPatch patch, @Parameter(hidden = true) Authentication authentication) {
        return new ResponseEntity<>(SurveySummary.of(surveyService.patchSurvey(id, patch, authentication)), HttpStatus.OK);
    }

    @PostMapping("surveys/{id}/lock")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Void> lockSurvey(@PathVariable("id") String surveyId,
                                           @RequestParam("lock") Boolean lock,
                                           @Parameter(hidden = true) Authentication authentication) {
        if (lock != null) {
            surveyService.lockSurveyAndAnswers(surveyId, lock);
        }
        return new ResponseEntity<>(HttpStatus.OK);
    }


    /*-------------------------------------*/
    /*           Survey Answers            */
    /*-------------------------------------*/

    @GetMapping("surveys/{id}/answers/validated")
//    @PreAuthorize("hasAnyAuthority('ADMIN', 'COORDINATOR', 'STAKEHOLDER')")
    public ResponseEntity<List<String>> getCountriesWithValidatedAnswers(@PathVariable("id") String surveyId,
                                                                         @Parameter(hidden = true) Authentication authentication) {
        return new ResponseEntity<>(surveyService.getCountriesWithValidatedAnswer(surveyId), HttpStatus.OK);
    }

    @PutMapping("answers/{surveyAnswerId}/import/{model}")
    @PreAuthorize("hasPermission(#surveyAnswerId, 'write')")
    public ResponseEntity<SurveyAnswer> importSurveyAnswer(@PathVariable("surveyAnswerId") String surveyAnswerId,
                                                           @PathVariable("model") String modelFrom,
                                                           @Parameter(hidden = true) Authentication authentication) throws ResourceNotFoundException {
        return new ResponseEntity<>(surveyService.importAnswer(surveyAnswerId, modelFrom, authentication), HttpStatus.OK);
    }

    @PutMapping("answers/{surveyAnswerId}/answer")
    @PreAuthorize("hasPermission(#surveyAnswerId, 'write')")
    public ResponseEntity<SurveyAnswer> updateSurveyAnswer(@PathVariable("surveyAnswerId") String surveyAnswerId,
                                                           @RequestBody JSONObject object,
                                                           @RequestParam(name = "comment", defaultValue = "") String comment,
                                                           @Parameter(hidden = true) Authentication authentication) throws ResourceNotFoundException {
        return new ResponseEntity<>(surveyService.updateAnswer(surveyAnswerId, object, comment, authentication), HttpStatus.OK);
    }

    @DeleteMapping("answers/{surveyAnswerId}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<SurveyAnswer> deleteSurveyAnswer(@PathVariable("surveyAnswerId") String surveyAnswerId) throws ResourceNotFoundException {
        return new ResponseEntity<>(surveyAnswerService.delete(surveyAnswerId), HttpStatus.OK);
    }

    @PatchMapping("answers/{id}/validation")
    @PreAuthorize("hasPermission(#surveyAnswerId, 'manage')")
    public ResponseEntity<SurveyAnswer> validateSurveyAnswer(@PathVariable("id") String surveyAnswerId,
                                                             @RequestParam(value = "validated") boolean validated,
                                                             @Parameter(hidden = true) Authentication authentication) throws ResourceNotFoundException {
        return new ResponseEntity<>(surveyService.setAnswerValidated(surveyAnswerId, validated, authentication), HttpStatus.OK);
    }

    @GetMapping("answers")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ResponseEntity<Browsing<SurveyAnswer>> getAnswers(@Parameter(hidden = true) @RequestParam MultiValueMap<String, Object> allRequestParams) {
        FacetFilter filter = FacetFilter.from(allRequestParams);
        Browsing<SurveyAnswer> answers = surveyAnswerService.getAll(filter);
        return new ResponseEntity<>(answers, HttpStatus.OK);
    }

    @GetMapping("answers/latest")
    @PostAuthorize("hasPermission(returnObject, 'read') or hasCoordinatorAccess(returnObject) or hasStakeholderManagerAccess(returnObject)")
    public ResponseEntity<SurveyAnswer> getLatest(@RequestParam("surveyId") String surveyId, @RequestParam("stakeholderId") String stakeholderId) throws ResourceNotFoundException {
        SurveyAnswer surveyAnswer = surveyService.getLatest(surveyId, stakeholderId);
        if (surveyAnswer == null) {
            throw new ResourceNotFoundException();
        }
        return new ResponseEntity<>(surveyAnswer, HttpStatus.OK);
    }

    @GetMapping("answers/{id}")
    @PreAuthorize("hasPermission(#id, 'read') or hasCoordinatorAccess(#id) or hasStakeholderManagerAccess(#id)")
    public ResponseEntity<SurveyAnswer> getSurveyAnswer(@PathVariable("id") String id, @Parameter(hidden = true) Authentication authentication) {
        return new ResponseEntity<>(surveyAnswerService.get(id), HttpStatus.OK);
    }

    @GetMapping("answers/{id}/answer")
    @PreAuthorize("hasPermission(#id, 'read') or hasCoordinatorAccess(#id) or hasStakeholderManagerAccess(#id)")
    public ResponseEntity<?> getAnswer(@PathVariable("id") String id, @Parameter(hidden = true) Authentication authentication) {
        return new ResponseEntity<>(surveyAnswerService.get(id).getAnswer(), HttpStatus.OK);
    }

    @GetMapping(value = "answers/{id}/public", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getPublicAnswer(@PathVariable("id") String id) {
        return new ResponseEntity<>(surveyAnswerService.get(id).getAnswer(), HttpStatus.OK);
    }

    @GetMapping(value = "answers/public", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getPublicAnswer(@RequestParam("surveyId") String surveyId, @RequestParam("stakeholderId") String stakeholderId) throws ResourceNotFoundException {
        SurveyAnswer surveyAnswer = surveyService.getLatest(surveyId, stakeholderId);
        if (surveyAnswer == null) {
            throw new ResourceNotFoundException();
        }
        return new ResponseEntity<>(surveyAnswer.getAnswer(), HttpStatus.OK);
    }

    @GetMapping(value = "answers/public/metadata", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SurveyAnswerMetadataDTO> getPublicAnswerMetadata(@RequestParam("surveyId") String surveyId, @RequestParam("stakeholderId") String stakeholderId) throws ResourceNotFoundException {
        SurveyAnswer surveyAnswer = surveyService.getLatest(surveyId, stakeholderId);
        if (surveyAnswer == null) {
            throw new ResourceNotFoundException();
        }
        SurveyAnswerMetadataDTO metadataDTO = surveyService.getPublicMetadata(surveyAnswer.getId());
        return new ResponseEntity<>(metadataDTO, HttpStatus.OK);
    }

    @PostMapping("answers/generate/{surveyId}")
    @PreAuthorize("hasAuthority('ADMIN') or isAdministratorOfType(@formsController.getModel(#surveyId).body.getType())")
    public ResponseEntity<List<SurveyAnswer>> generateAnswers(@PathVariable("surveyId") String surveyId,
                                                              @RequestParam(value = "stakeholderId", required = false, defaultValue = "") String stakeholderId,
                                                              @Parameter(hidden = true) Authentication authentication) {
        List<SurveyAnswer> answers;
        if (StringUtils.hasText(stakeholderId)) {
            answers = Collections.singletonList(surveyService.generateStakeholderAnswer(stakeholderId, surveyId, authentication));
        } else {
            answers = surveyService.generateAnswers(surveyId, authentication);
        }
        return new ResponseEntity<>(answers, HttpStatus.CREATED);
    }

    /*---------------------------*/
    /*       Other methods       */
    /*---------------------------*/

    @GetMapping("answers/info")
    @PreAuthorize("hasAuthority('ADMIN') or isAdministrator(#groupId) or isCoordinator(#groupId) or isStakeholderManager(#groupId) " +
            "or (#groupId == #stakeholderId and isStakeholderMember(#groupId))")
    public ResponseEntity<Browsing<SurveyAnswerInfo>> getSurveyInfo(@RequestParam(name = "groupId") String groupId,
                                                                    @RequestParam(name = "stakeholderId", required = false) String stakeholderId,
                                                                    @RequestParam(name = "facets", defaultValue = "true") boolean facets,
                                                                    @Parameter(hidden = true) @RequestParam
                                                                    MultiValueMap<String, Object> allRequestParams) {
        allRequestParams.remove("groupId");
        allRequestParams.remove("facets");
        FacetFilter filter = FacetFilter.from(allRequestParams);
        filter.addFilter("type", getGroupType(groupId));
        Browsing<SurveyAnswerInfo> answers = facets
                ? surveyService.browseSurveyAnswersInfo(filter)
                : surveyService.browseSurveyAnswersInfo(filter, false);
        return new ResponseEntity<>(answers, HttpStatus.OK);
    }

    /**
     * Returns the type of the group with the given id.
     *
     * @param groupId the id of a coordinator, stakeholder or administrator group
     * @return the type of the group
     * @throws ResourceException with status 400 if the id is blank, 404 if no such group exists,
     *                           or 500 if the group has no type
     */
    private String getGroupType(String groupId) {
        if (!StringUtils.hasText(groupId)) {
            throw new ResourceException("groupId is missing", HttpStatus.BAD_REQUEST);
        }
        UserGroup group = getGroup(groupId);
        if (group == null) {
            throw new ResourceException("no such groupId", HttpStatus.NOT_FOUND);
        }
        if (!StringUtils.hasText(group.getType())) {
            throw new ResourceException("group has no type", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return group.getType();
    }

    /**
     * Returns the coordinator, stakeholder or administrator group with the given id.
     *
     * @param groupId the id of the group
     * @return the group, or null if the id has an unrecognized prefix or no such group exists
     */
    private UserGroup getGroup(String groupId) {
        try {
            if (groupId.startsWith("co-")) {
                return coordinatorService.get(groupId);
            } else if (groupId.startsWith("sh-")) {
                return stakeholderService.get(groupId);
            } else if (groupId.startsWith("admin-")) {
                return administratorService.get(groupId);
            }
        } catch (ResourceNotFoundException e) {
            // no such group
        }
        return null;
    }

    /**
     * Counts the answers of each survey of the group's type, by survey id.
     */
    @GetMapping("answers/counts")
    @PreAuthorize("hasAuthority('ADMIN') or isAdministrator(#groupId) or isCoordinator(#groupId)")
    public ResponseEntity<Map<String, SurveyAnswerCounts>> countAnswers(@RequestParam(name = "groupId") String groupId) {
        return new ResponseEntity<>(surveyService.countAnswers(getGroupType(groupId)), HttpStatus.OK);
    }

    @GetMapping("answers/{id}/history")
    @PreAuthorize("hasAuthority('ADMIN') or hasPermission(#id, 'read') or hasCoordinatorAccess(#id) or hasStakeholderManagerAccess(#id)")
    public ResponseEntity<HistoryDTO> history(@PathVariable("id") String id) {
        return new ResponseEntity<>(surveyService.getHistory(id), HttpStatus.OK);
    }

    @GetMapping("answers/{id}/versions/{version}")
    @PreAuthorize("hasAuthority('ADMIN') or hasPermission(#id, 'read') or hasCoordinatorAccess(#id) or hasStakeholderManagerAccess(#id)")
    public ResponseEntity<SurveyAnswer> version(@PathVariable("id") String id, @PathVariable("version") String version) {
        return new ResponseEntity<>(surveyAnswerService.getVersion(id, version), HttpStatus.OK);
    }

    @GetMapping(value = "answers/{id}/diff", produces = {MediaType.APPLICATION_JSON_VALUE})
    @PreAuthorize("hasAuthority('ADMIN') or hasPermission(#id, 'read') or hasCoordinatorAccess(#id) or hasStakeholderManagerAccess(#id)")
    public ResponseEntity<Diff> diff(@PathVariable("id") String id, @RequestParam("v1") String v1, @RequestParam("v2") String v2) {
        return new ResponseEntity<>(surveyService.surveyAnswerDiff(id, v1, v2), HttpStatus.OK);
    }

    @PutMapping(value = "answers/{id}/versions/{version}/restore", produces = {MediaType.APPLICATION_JSON_VALUE})
    @PreAuthorize("hasAuthority('ADMIN') or hasPermission(#id, 'write')")
    public ResponseEntity<SurveyAnswer> restoreVersion(@PathVariable("id") String id, @PathVariable("version") String version) {
        return new ResponseEntity<>(surveyService.restore(id, version), HttpStatus.OK);
    }
}
