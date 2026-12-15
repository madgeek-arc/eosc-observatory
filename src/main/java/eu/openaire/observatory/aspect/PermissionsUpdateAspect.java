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

package eu.openaire.observatory.aspect;

import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.UserGroup;
import eu.openaire.observatory.permissions.Groups;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.permissions.Permissions;
import eu.openaire.observatory.permissions.SurveyAnswerPermissions;
import eu.openaire.observatory.service.AdministratorService;
import eu.openaire.observatory.service.CoordinatorService;
import eu.openaire.observatory.service.StakeholderService;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Aspect
@Component
public class PermissionsUpdateAspect {

    private static final Logger logger = LoggerFactory.getLogger(PermissionsUpdateAspect.class);

    private final PermissionService permissionService;
    private final StakeholderService stakeholderService;
    private final CoordinatorService coordinatorService;
    private final AdministratorService administratorService;
    private final ModelService modelService;

    @Autowired
    public PermissionsUpdateAspect(PermissionService permissionService,
                                   StakeholderService stakeholderService,
                                   CoordinatorService coordinatorService,
                                   AdministratorService administratorService,
                                   ModelService modelService) {
        this.permissionService = permissionService;
        this.stakeholderService = stakeholderService;
        this.coordinatorService = coordinatorService;
        this.administratorService = administratorService;
        this.modelService = modelService;
    }

    @AfterReturning(value = "execution(* eu.openaire.observatory.service.SurveyAnswerCrudService.add(..))", returning = "surveyAnswer")
    @Retryable(maxAttempts = 5, backoff = @Backoff(delay = 5000))
    public void onAddSurveyAnswer(JoinPoint joinPoint, SurveyAnswer surveyAnswer) {
        logger.info("Adding permissions for SurveyAnswer with [id: {}]", surveyAnswer.getId());

        // adds Stakeholder permissions
        Stakeholder stakeholder = stakeholderService.get(surveyAnswer.getStakeholderId());
        boolean open = isSurveyOpen(surveyAnswer.getSurveyId());
        List<String> managerPermissions = SurveyAnswerPermissions.forManager(open, surveyAnswer.isValidated());
        List<String> contributorPermissions = SurveyAnswerPermissions.forContributor(open, surveyAnswer.isValidated());

        List<String> resourceIds = new ArrayList<>();
        resourceIds.add(surveyAnswer.getId());
        permissionService.addPermissions(stakeholder.getAdmins(), managerPermissions, resourceIds, Groups.STAKEHOLDER_MANAGER.getKey());
        permissionService.addPermissions(stakeholder.getMembers(), contributorPermissions, resourceIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());

        // adds permissions to associated Coordinators and Administrators
        coordinatorService.getWithFilter("type", surveyAnswer.getType()).forEach(group -> addReadPermission(group, resourceIds));
        administratorService.getWithFilter("type", surveyAnswer.getType()).forEach(group -> addReadPermission(group, resourceIds));
    }

    @AfterReturning(value = "execution(* eu.openaire.observatory.service.SurveyAnswerCrudService.delete(..))", returning = "surveyAnswer")
    public void onDeleteSurveyAnswer(JoinPoint joinPoint, SurveyAnswer surveyAnswer) {
        logger.info("Deleting permissions for SurveyAnswer with [id: {}]", surveyAnswer.getId());

        permissionService.removeResource(surveyAnswer.getId());
    }

    private void addReadPermission(UserGroup group, List<String> resourceIds) {
        permissionService.addPermissions(group.getUsers(), List.of(Permissions.READ.getKey()), resourceIds, group.getId());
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
}
