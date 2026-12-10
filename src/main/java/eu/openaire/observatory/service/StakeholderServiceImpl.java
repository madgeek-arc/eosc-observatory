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

import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.UserGroup;
import eu.openaire.observatory.dto.PermissionChanges;
import eu.openaire.observatory.dto.UserDTO;
import eu.openaire.observatory.permissions.Groups;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.permissions.Permissions;
import eu.openaire.observatory.permissions.SurveyAnswerPermissions;
import gr.uoa.di.madgik.catalogue.service.ModelResponseValidator;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.registry.service.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;

import static eu.openaire.observatory.utils.SurveyAnswerUtils.getSurveyAnswerIds;

@Service
public class StakeholderServiceImpl extends AbstractUserGroupService<Stakeholder> implements StakeholderService {

    private static final Logger logger = LoggerFactory.getLogger(StakeholderServiceImpl.class);

    private static final String RESOURCE_TYPE = "stakeholder";

    private final SurveyService surveyService;
    private final PermissionService permissionService;
    private final ModelService modelService;

    public StakeholderServiceImpl(ResourceTypeService resourceTypeService,
                                  ResourceService resourceService,
                                  SearchService searchService,
                                  VersionService versionService,
                                  ParserService parserService,
                                  UserService userService,
                                  @Lazy SurveyService surveyService,
                                  PermissionService permissionService,
                                  @Lazy ModelService modelService,
                                  ModelResponseValidator validator) {
        super(userService, resourceTypeService, resourceService, searchService, versionService, parserService, validator);
        this.permissionService = permissionService;
        this.surveyService = surveyService;
        this.modelService = modelService;
    }

    @Override
    public String getResourceType() {
        return RESOURCE_TYPE;
    }

    @Override
    // Do not remove - used by aspect
    public Stakeholder add(Stakeholder resource) {
        return super.add(resource);
    }

    @Override
    // Do not remove - used by aspect
    public Stakeholder delete(String id) throws ResourceNotFoundException {
        return super.delete(id);
    }

    @Override
    public Stakeholder updateStakeholderAndUserPermissions(String id, Stakeholder resource) throws ResourceNotFoundException {
        updateManagers(id, resource.getAdmins());
        updateContributors(id, resource.getMembers());
        return update(id, resource);
    }

    @Override
    public String createId(Stakeholder stakeholder) {
        if (stakeholder.getId() != null) {
            return stakeholder.getId();
        }
        String idSuffix;
        if (UserGroup.GroupType.fromString(stakeholder.getType()) == UserGroup.GroupType.COUNTRY
                || UserGroup.GroupType.fromString(stakeholder.getType()) == UserGroup.GroupType.EOSC_SB) {
            idSuffix = stakeholder.getCountry();
        } else {
            idSuffix = stakeholder.getName().toLowerCase();
        }
        idSuffix = idSuffix
                .replaceAll("[^a-zA-Z0-9]", " ")
                .trim()
                .replace(' ', '.');
        return String.format("sh-%s-%s", stakeholder.getType(), idSuffix);
    }


    @Override
    public Stakeholder updateContributors(String stakeholderId, Set<String> userIds) {
        Stakeholder stakeholder = get(stakeholderId);
        Set<String> previousContributors = new HashSet<>(stakeholder.getMembers() != null ? stakeholder.getMembers() : Set.of());

        if (userIds != null) {
            previousContributors.removeAll(userIds);
        }

        List<SurveyAnswer> allAnswers = surveyService.getAllByStakeholder(stakeholderId);
        List<String> allResourceIds = getSurveyAnswerIds(allAnswers);
        permissionService.removePermissions(previousContributors,
                List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey()),
                allResourceIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());
        stakeholder.setMembers(userIds);

        addContributorPermissions(userIds, allAnswers);

        return update(stakeholderId, stakeholder);
    }

    @Override
    public SortedSet<String> addMember(String stakeholderId, String userId) {
        Stakeholder stakeholder = get(stakeholderId);
        // Assign through the setter rather than mutating getMembers(): when the underlying field is
        // unset the getter hands back a fresh empty set, so the addition would land on a throwaway
        // collection and be silently lost. The setter also normalizes every id it stores.
        SortedSet<String> members = new TreeSet<>(stakeholder.getMembers());
        members.add(userId);
        stakeholder.setMembers(members);
        stakeholder = update(stakeholderId, stakeholder);

        addContributorPermissions(Collections.singleton(userId), surveyService.getAllByStakeholder(stakeholderId));

        return stakeholder.getMembers();
    }

    @Override
    public SortedSet<String> removeMember(String stakeholderId, String memberId) {
        List<String> resourceIds = getSurveyAnswerIds(surveyService.getAllByStakeholder(stakeholderId));
        permissionService.removePermissions(Collections.singleton(memberId),
                List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey()),
                resourceIds, Groups.STAKEHOLDER_CONTRIBUTOR.getKey());
        return super.removeMember(stakeholderId, memberId);
    }

    @Override
    public Stakeholder updateManagers(String stakeholderId, Set<String> userIds) {
        Stakeholder stakeholder = get(stakeholderId);
        Set<String> previousManagers = new HashSet<>(stakeholder.getAdmins() != null ? stakeholder.getAdmins() : Set.of());

        if (userIds != null) {
            previousManagers.removeAll(userIds);
        }

        List<SurveyAnswer> answers = surveyService.getAllByStakeholder(stakeholderId);
        List<String> allResourceIds = getSurveyAnswerIds(answers);
        permissionService.removePermissions(previousManagers,
                List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey(), Permissions.MANAGE.getKey()),
                allResourceIds, Groups.STAKEHOLDER_MANAGER.getKey());
        stakeholder.setAdmins(userIds);

        addManagerPermissions(userIds, answers);

        return update(stakeholderId, stakeholder);
    }

    @Override
    public List<UserDTO> getManagers(String stakeholderId) {
        return this.get(stakeholderId)
                .getAdmins()
                .stream()
                .map(userService::getUser)
                .filter(u -> u.getName() != null && u.getSurname() != null)
                .map(UserDTO::new)
                .toList();
    }

    @Override
    public SortedSet<String> addAdmin(String stakeholderId, String userId) {
        Stakeholder stakeholder = get(stakeholderId);
        // See addMember: mutating getAdmins() directly loses the addition when the field is unset.
        SortedSet<String> admins = new TreeSet<>(stakeholder.getAdmins());
        admins.add(userId);
        stakeholder.setAdmins(admins);
        stakeholder = update(stakeholderId, stakeholder);

        addManagerPermissions(Collections.singleton(userId), surveyService.getAllByStakeholder(stakeholderId));

        return stakeholder.getAdmins();
    }

    @Override
    public SortedSet<String> removeAdmin(String stakeholderId, String adminId) {
        List<String> resourceIds = getSurveyAnswerIds(surveyService.getAllByStakeholder(stakeholderId));
        permissionService.removePermissions(Collections.singleton(adminId),
                List.of(Permissions.READ.getKey(), Permissions.WRITE.getKey(), Permissions.MANAGE.getKey()),
                resourceIds, Groups.STAKEHOLDER_MANAGER.getKey());
        return super.removeAdmin(stakeholderId, adminId);
    }

    @Override
    public PermissionChanges updateAllPermissions() {
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(10000);
        Map<String, Optional<Boolean>> surveyStates = new HashMap<>();
        PermissionChanges changes = new PermissionChanges(0, 0);
        for (Stakeholder stakeholder : getAll(filter).getResults()) {
            List<SurveyAnswer> answers = new ArrayList<>();
            for (SurveyAnswer answer : surveyService.getAllByStakeholder(stakeholder.getId())) {
                if (isSurveyActive(answer, surveyStates).isPresent()) {
                    answers.add(answer);
                } else {
                    logger.warn("Skipping permissions of answer without survey [answerId={}, surveyId={}]", answer.getId(), answer.getSurveyId());
                }
            }
            changes = changes.plus(updatePermissions(stakeholder, groupByState(answers, surveyStates)));
        }
        return changes;
    }

    /**
     * Removes the permissions not allowed by the users' roles, then adds the missing ones. A user with both roles
     * is treated as a manager when removing. All removals come first, because a permission is only added when the
     * user doesn't already hold it through another group.
     */
    private PermissionChanges updatePermissions(Stakeholder stakeholder, Map<AnswerState, List<String>> answerIds) {
        Set<String> managers = stakeholder.getAdmins();
        Set<String> contributors = stakeholder.getMembers();
        Set<String> contributorsOnly = new TreeSet<>(contributors);
        contributorsOnly.removeAll(managers);

        int removed = 0;
        int added = 0;
        for (Map.Entry<AnswerState, List<String>> entry : answerIds.entrySet()) {
            List<String> managerActions = entry.getKey().managerActions();
            List<String> contributorActions = entry.getKey().contributorActions();
            List<String> ids = entry.getValue();
            removed += permissionService.removePermissions(managers, allActionsExcept(managerActions), ids);
            removed += permissionService.removePermissions(contributorsOnly, allActionsExcept(contributorActions), ids);
            added += permissionService.addPermissions(managers, managerActions, ids, Groups.STAKEHOLDER_MANAGER.getKey()).size();
            added += permissionService.addPermissions(contributors, contributorActions, ids, Groups.STAKEHOLDER_CONTRIBUTOR.getKey()).size();
        }
        return new PermissionChanges(added, removed);
    }

    private static List<String> allActionsExcept(List<String> actions) {
        return Arrays.stream(Permissions.values()).map(Permissions::getKey).filter(a -> !actions.contains(a)).toList();
    }

    private void addManagerPermissions(Set<String> users, List<SurveyAnswer> answers) {
        groupByState(answers, new HashMap<>()).forEach((state, ids) ->
                permissionService.addPermissions(users, state.managerActions(), ids, Groups.STAKEHOLDER_MANAGER.getKey()));
    }

    private void addContributorPermissions(Set<String> users, List<SurveyAnswer> answers) {
        groupByState(answers, new HashMap<>()).forEach((state, ids) ->
                permissionService.addPermissions(users, state.contributorActions(), ids, Groups.STAKEHOLDER_CONTRIBUTOR.getKey()));
    }

    /**
     * Groups the ids of the answers by state. The survey of an answer counts as closed when it doesn't exist.
     */
    private Map<AnswerState, List<String>> groupByState(List<SurveyAnswer> answers, Map<String, Optional<Boolean>> surveyStates) {
        Map<AnswerState, List<String>> answerIds = new LinkedHashMap<>();
        for (SurveyAnswer answer : answers) {
            AnswerState state = new AnswerState(isSurveyActive(answer, surveyStates).orElse(false), answer.isValidated());
            answerIds.computeIfAbsent(state, k -> new ArrayList<>()).add(answer.getId());
        }
        return answerIds;
    }

    /**
     * @param surveyStates the states already looked up, by survey id.
     * @return whether the survey of the answer is active, or empty if the survey doesn't exist.
     */
    private Optional<Boolean> isSurveyActive(SurveyAnswer answer, Map<String, Optional<Boolean>> surveyStates) {
        return surveyStates.computeIfAbsent(answer.getSurveyId(), surveyId -> {
            try {
                return Optional.of(modelService.get(surveyId).isActive());
            } catch (ResourceNotFoundException e) {
                return Optional.empty();
            }
        });
    }

    private record AnswerState(boolean active, boolean validated) {

        List<String> managerActions() {
            return SurveyAnswerPermissions.forManager(active, validated);
        }

        List<String> contributorActions() {
            return SurveyAnswerPermissions.forContributor(active, validated);
        }
    }

    @Override
    public SortedSet<String> updateMembers(String groupId, Set<String> memberIds) {
        return updateContributors(groupId, memberIds).getMembers();
    }

    @Override
    public SortedSet<String> updateAdmins(String groupId, Set<String> adminIds) {
        return updateManagers(groupId, adminIds).getAdmins();
    }
}
