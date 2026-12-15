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

import eu.openaire.observatory.domain.Coordinator;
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

import java.util.*;
import java.util.stream.Collectors;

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
        boolean active = isSurveyActive(surveyAnswer.getSurveyId());
        List<String> managerPermissions = SurveyAnswerPermissions.forManager(active, surveyAnswer.isValidated());
        List<String> contributorPermissions = SurveyAnswerPermissions.forContributor(active, surveyAnswer.isValidated());

        List<String> resourceIds = new ArrayList<>();
        resourceIds.add(surveyAnswer.getId());
        permissionService.addPermissions(stakeholder.getAdmins(), managerPermissions, resourceIds, Groups.STAKEHOLDER_MANAGER.getKey());
        permissionService.addPermissions(stakeholder.getMembers(), contributorPermissions, resourceIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());

        // adds permissions to associated Coordinators
        Set<Coordinator> coordinators = coordinatorService.getWithFilter("type", surveyAnswer.getType());
        Set<String> coordinatorMembers = coordinators.stream()
                .map(UserGroup::getUsers)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());
        permissionService.addPermissions(coordinatorMembers, Collections.singletonList(Permissions.READ.getKey()), resourceIds, Groups.COORDINATOR.getKey());

        // adds permissions to associated Administrators
        permissionService.addPermissions(getAdministrators(surveyAnswer.getType()), Collections.singletonList(Permissions.READ.getKey()), resourceIds, Groups.ADMINISTRATOR.getKey());
    }

    @AfterReturning(value = "execution(* eu.openaire.observatory.service.SurveyAnswerCrudService.delete(..))", returning = "surveyAnswer")
    public void onDeleteSurveyAnswer(JoinPoint joinPoint, SurveyAnswer surveyAnswer) {
        logger.info("Deleting permissions for SurveyAnswer with [id: {}]", surveyAnswer.getId());

        // removes Stakeholder permissions
        Stakeholder stakeholder = stakeholderService.get(surveyAnswer.getStakeholderId());
        List<String> permissions = Arrays.asList(
                Permissions.READ.getKey(),
                Permissions.WRITE.getKey(),
                Permissions.MANAGE.getKey());

        List<String> resourceIds = new ArrayList<>();
        resourceIds.add(surveyAnswer.getId());

        permissionService.removePermissions(stakeholder.getAdmins(), permissions, resourceIds, Groups.STAKEHOLDER_MANAGER.getKey());
        permissionService.removePermissions(stakeholder.getMembers(), permissions, resourceIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());

        // removes permissions from associated Coordinators
        Set<Coordinator> coordinators = coordinatorService.getWithFilter("type", surveyAnswer.getType());
        Set<String> coordinatorMembers = coordinators.stream()
                .map(UserGroup::getUsers)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());
        permissionService.removePermissions(coordinatorMembers, permissions, resourceIds, Groups.COORDINATOR.getKey());

        // removes permissions from associated Administrators
        permissionService.removePermissions(getAdministrators(surveyAnswer.getType()), permissions, resourceIds, Groups.ADMINISTRATOR.getKey());
    }

    private Set<String> getAdministrators(String type) {
        return administratorService.getWithFilter("type", type).stream()
                .map(UserGroup::getUsers)
                .flatMap(Collection::stream)
                .collect(Collectors.toSet());
    }

    /**
     * @return whether the survey is active; false if it doesn't exist.
     */
    private boolean isSurveyActive(String surveyId) {
        try {
            return modelService.get(surveyId).isActive();
        } catch (ResourceNotFoundException e) {
            logger.warn("Survey not found, treating it as closed [surveyId={}]", surveyId);
            return false;
        }
    }
}
