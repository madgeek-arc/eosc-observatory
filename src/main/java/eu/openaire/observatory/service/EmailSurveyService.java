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

import eu.openaire.observatory.configuration.ApplicationProperties;
import eu.openaire.observatory.domain.NotificationPreferences;
import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.SurveySettings;
import eu.openaire.observatory.domain.User;
import eu.openaire.observatory.domain.UserGroup;
import freemarker.template.Configuration;
import gr.athenarc.messaging.mailer.domain.EmailMessage;
import gr.athenarc.messaging.mailer.service.Mailer;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import org.springframework.context.annotation.Lazy;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.StringWriter;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class EmailSurveyService {

    private static final Logger logger = LoggerFactory.getLogger(EmailSurveyService.class);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy").withZone(ZoneId.systemDefault());

    private final Mailer mailClient;
    private final CrudService<Stakeholder> stakeholderCrudService;
    private final ModelService modelService;
    private final SurveyService surveyService;
    private final UserService userService;
    private final SurveySettingsService surveyNotificationSettingsService;
    private final CoordinatorService coordinatorService;
    private final AdministratorService administratorService;
    private final Configuration freemarkerConfig;
    private final String emailFrom;
    private final ApplicationProperties applicationProperties;
    private final ErasureSubjectReference erasureSubjectReference;

    public EmailSurveyService(Mailer mailClient,
                              CrudService<Stakeholder> stakeholderCrudService,
                              ModelService modelService,
                              @Lazy SurveyService surveyService,
                              UserService userService,
                              SurveySettingsService surveyNotificationSettingsService,
                              CoordinatorService coordinatorService,
                              AdministratorService administratorService,
                              Configuration freemarkerConfig,
                              @Value("${mailer.from}") String emailFrom,
                              ApplicationProperties applicationProperties,
                              ErasureSubjectReference erasureSubjectReference) {
        this.mailClient = mailClient;
        this.stakeholderCrudService = stakeholderCrudService;
        this.modelService = modelService;
        this.surveyService = surveyService;
        this.userService = userService;
        this.surveyNotificationSettingsService = surveyNotificationSettingsService;
        this.coordinatorService = coordinatorService;
        this.administratorService = administratorService;
        this.freemarkerConfig = freemarkerConfig;
        this.emailFrom = emailFrom;
        this.applicationProperties = applicationProperties;
        this.erasureSubjectReference = erasureSubjectReference;
    }

    public void notifySurveyStart(String surveyId) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("startDate", survey.getSubmissionStartAt() != null ? DATE_FORMAT.format(survey.getSubmissionStartAt().toInstant()) : "N/A");

            notifyStakeholders(survey, "Survey started: " + survey.getName(), "emails/inlined-css/survey_start.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send survey start notification [surveyId={}]", surveyId, e);
        }
    }

    public void notifySurveyEnd(String surveyId) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("endDate", survey.getSubmissionCloseAt() != null ? DATE_FORMAT.format(survey.getSubmissionCloseAt().toInstant()) : "N/A");

            notifyStakeholders(survey, "Survey closed: " + survey.getName(), "emails/inlined-css/survey_end.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send survey end notification [surveyId={}]", surveyId, e);
        }
    }

    @Async
    public void notifyDeadlineChange(String surveyId, Date newDeadline) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("newDeadline", newDeadline != null ? DATE_FORMAT.format(newDeadline.toInstant()) : "N/A");

            notifyStakeholders(survey, "Deadline updated: " + survey.getName(), "emails/inlined-css/deadline_change.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send deadline change notification [surveyId={}]", surveyId, e);
        }
    }

    public void notifyDeadlineApproaching(String surveyId, int daysLeft) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("deadline", survey.getSubmissionCloseAt() != null ? DATE_FORMAT.format(survey.getSubmissionCloseAt().toInstant()) : "N/A");
            data.put("daysLeft", daysLeft);

            notifyStakeholders(survey, "Reminder: " + daysLeft + " days left — " + survey.getName(), "emails/inlined-css/deadline_approaching.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send deadline approaching notification [surveyId={}]", surveyId, e);
        }
    }

    public void notifyDeadlineDay(String surveyId) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("deadline", survey.getSubmissionCloseAt() != null ? DATE_FORMAT.format(survey.getSubmissionCloseAt().toInstant()) : "N/A");

            notifyStakeholders(survey, "Last day to submit: " + survey.getName(), "emails/inlined-css/deadline_day.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send deadline day notification [surveyId={}]", surveyId, e);
        }
    }

    @Async
    public void notifyReopened(String surveyId) {
        try {
            Model survey = modelService.get(surveyId);
            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("deadline", survey.getSubmissionCloseAt() != null ? DATE_FORMAT.format(survey.getSubmissionCloseAt().toInstant()) : null);

            notifyStakeholders(survey, "Survey reopened: " + survey.getName(), "emails/inlined-css/survey_reopened.ftlh", data);
        } catch (Exception e) {
            logger.error("Failed to send survey reopened notification [surveyId={}]", surveyId, e);
        }
    }

    /**
     * <p>Notifies the users of every {@link eu.openaire.observatory.domain.Coordinator Coordinator} and
     * {@link eu.openaire.observatory.domain.Administrator Administrator} group matching the answer's type
     * that a {@link SurveyAnswer} has been validated and is ready for review.</p>
     *
     * @param answer      the validated survey answer
     * @param validatedBy the id (email) of the user who validated the answer; excluded from the recipients
     */
    public void notifyAnswerValidated(SurveyAnswer answer, String validatedBy) {
        try {
            if (answer.getType() == null) {
                logger.warn("Cannot resolve Coordinators/Administrators for an answer without a type [answerId={}]", answer.getId());
                return;
            }

            Model survey = modelService.get(answer.getSurveyId());
            Stakeholder stakeholder = stakeholderCrudService.get(answer.getStakeholderId());
            String subject = stakeholder.getName() + " validated their answer: " + survey.getName();

            Set<String> alreadyNotified = new HashSet<>();
            if (validatedBy != null) {
                alreadyNotified.add(validatedBy.toLowerCase());
            }

            // Coordinators first, so a user belonging to both groups gets the Coordinator email only.
            notifyGroups(coordinatorService.getWithFilter("type", answer.getType()),
                    answer, survey, stakeholder, subject, validatedBy, alreadyNotified);
            notifyGroups(administratorService.getWithFilter("type", answer.getType()),
                    answer, survey, stakeholder, subject, validatedBy, alreadyNotified);
        } catch (Exception e) {
            logger.error("Failed to send answer validated notification [answerId={}]", answer.getId(), e);
        }
    }

    /**
     * <p>Sends one BCC email per group, each carrying a review link scoped to that group's dashboard.</p>
     * <p>The frontend review route is keyed to the recipient's own group id, so a single mail to both
     * audiences could not carry a link that works for both.</p>
     * <p>Users already mailed by an earlier group are skipped, so nobody receives two emails.</p>
     */
    private void notifyGroups(Set<? extends UserGroup> groups, SurveyAnswer answer, Model survey,
                              Stakeholder stakeholder, String subject, String validatedBy,
                              Set<String> alreadyNotified) {
        for (UserGroup group : groups) {
            Set<String> groupUsers = new HashSet<>(group.getUsers());
            groupUsers.removeAll(alreadyNotified);
            if (groupUsers.isEmpty()) continue;

            Set<String> recipients = filterByEmailPreference(groupUsers);
            if (recipients.isEmpty()) continue;

            Map<String, Object> data = new HashMap<>();
            data.put("surveyName", survey.getName());
            data.put("stakeholderName", stakeholder.getName());
            data.put("validatedBy", resolveDisplayName(validatedBy));
            data.put("date", DATE_FORMAT.format(Instant.now()));
            data.put("url", buildReviewUrl(group.getId(), answer));

            String body = renderTemplate("emails/inlined-css/survey_answer_validated.ftlh", data);
            try {
                sendBcc(subject, body, recipients);
                // Only mark these users notified on a successful send. A group whose send exhausted
                // its retries leaves its members eligible for a later group they also belong to.
                alreadyNotified.addAll(groupUsers);
            } catch (Exception e) {
                logger.error("Failed to notify group [groupId={}] that an answer was validated [answerId={}]; "
                        + "continuing with the remaining groups", group.getId(), answer.getId(), e);
            }
        }
    }

    @Scheduled(cron = "${observatory.surveySchedulerCron}")
    public void checkSurveyDates() {
        logger.info("Running daily survey date check");
        LocalDate today = LocalDate.now();
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(10_000);
        try {
            List<Model> surveys = surveyService.getByType(filter, null).getResults();
            for (Model model : surveys) {
                try {
                    SurveySettings settings = surveyNotificationSettingsService.getByType(model.getType());

                    if (model.getSubmissionStartAt() != null) {
                        LocalDate startDate = toLocalDate(model.getSubmissionStartAt());
                        if (today.equals(startDate) && (settings == null || settings.isNotifyOnStart())) {
                            notifySurveyStart(model.getId());
                        }
                    }

                    if (model.getSubmissionCloseAt() != null) {
                        LocalDate closeDate = toLocalDate(model.getSubmissionCloseAt());
                        if (today.equals(closeDate)) {
                            if (settings == null || settings.isNotifyOnDeadlineDay()) {
                                notifyDeadlineDay(model.getId());
                            }
                            if (settings == null || settings.isNotifyOnEnd()) {
                                notifySurveyEnd(model.getId());
                            }
                        } else {
                            int daysAhead = settings != null ? settings.getDeadlineApproachingDays() : 7;
                            LocalDate approachingDate = today.plusDays(daysAhead);
                            boolean surveyHasStarted = model.getSubmissionStartAt() != null
                                    && !today.isBefore(toLocalDate(model.getSubmissionStartAt()));
                            if (approachingDate.equals(closeDate)
                                    && surveyHasStarted
                                    && (settings == null || settings.isNotifyOnDeadlineApproaching())) {
                                notifyDeadlineApproaching(model.getId(), daysAhead);
                            }
                        }
                    }
                } catch (Exception e) {
                    logger.error("Error processing survey date notifications [surveyId={}]", model.getId(), e);
                }
            }
        } catch (Exception e) {
            logger.error("Error during daily survey date check", e);
        }
    }

    private LocalDate toLocalDate(Date date) {
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * <p>Sends one BCC email per stakeholder of the survey's type, each linking to that stakeholder's own
     * survey page.</p>
     * <p>A user belonging to several stakeholders is mailed once, for the first one by id. Users count as
     * mailed only after a successful send, so a failure leaves them eligible for a later stakeholder.</p>
     */
    private void notifyStakeholders(Model survey, String subject, String template, Map<String, Object> data) {
        Set<String> alreadyNotified = new HashSet<>();
        for (Stakeholder stakeholder : getStakeholdersForSurvey(survey)) {
            try {
                Set<String> users = new HashSet<>(stakeholder.getUsers());
                users.removeAll(alreadyNotified);
                Set<String> recipients = filterByEmailPreference(users);
                if (recipients.isEmpty()) continue;

                Map<String, Object> stakeholderData = new HashMap<>(data);
                stakeholderData.put("url", buildSurveyUrl(stakeholder.getId(), survey.getId()));

                sendBcc(subject, renderTemplate(template, stakeholderData), recipients);
                alreadyNotified.addAll(users);
            } catch (Exception e) {
                logger.error("Failed to notify stakeholder [stakeholderId={}] about survey [surveyId={}]; "
                        + "continuing with the remaining stakeholders", stakeholder.getId(), survey.getId(), e);
            }
        }
    }

    private List<Stakeholder> getStakeholdersForSurvey(Model survey) {
        FacetFilter filter = new FacetFilter();
        filter.setQuantity(10_000);
        filter.addFilter("type", survey.getType());
        return stakeholderCrudService.getAll(filter).getResults().stream()
                .sorted(Comparator.comparing(Stakeholder::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private String resolveDisplayName(String userId) {
        if (userId == null) return "";
        try {
            User user = userService.getUser(userId);
            if (user != null && user.getFullname() != null && !user.getFullname().isBlank()) {
                return user.getFullname();
            }
        } catch (Exception e) {
            logger.warn("Could not resolve display name for [{}]: {}", erasureSubjectReference.forLogging(userId), e.getMessage());
        }
        return userId;
    }

    private Set<String> filterByEmailPreference(Set<String> emailAddresses) {
        Set<String> preferred = new HashSet<>();
        for (String email : emailAddresses) {
            User user = null;
            try {
                user = userService.getUser(email);
            } catch (Exception e) {
                logger.warn("Could not load user preferences for [{}]: {}", erasureSubjectReference.forLogging(email), e.getMessage());
            }
            if (user != null && user.getSettings() != null && user.getSettings().getNotificationPreferences() != null) {
                NotificationPreferences prefs = user.getSettings().getNotificationPreferences();
                if (!prefs.isEmailNotifications()) continue;
                if (!prefs.isSurveyEmailNotifications()) continue;
                if (prefs.getForwardEmails() != null && !prefs.getForwardEmails().isEmpty()) {
                    preferred.addAll(prefs.getForwardEmails());
                } else {
                    preferred.add(email);
                }
            } else {
                preferred.add(email);
            }
        }
        return preferred;
    }

    private String renderTemplate(String templatePath, Map<String, Object> data) {
        StringWriter writer = new StringWriter();
        try {
            freemarkerConfig.getTemplate(templatePath).process(data, writer);
        } catch (Exception e) {
            logger.error("Failed to render template [{}]", templatePath, e);
        }
        return writer.toString();
    }

    private void sendBcc(String subject, String body, Set<String> recipients) {
        if (recipients.isEmpty()) return;
        EmailMessage email = new EmailMessage.EmailBuilder()
                .setFrom(emailFrom)
                .setBcc(new ArrayList<>(recipients))
                .setSubject(subject)
                .setText(body)
                .setHtml(true)
                .build();
        mailClient.sendMail(email);
    }

    /**
     * <p>Builds the link to a stakeholder's survey page.</p>
     * <p>The page cannot load without an answer, so the stakeholder's survey list is linked when there is none.</p>
     */
    private String buildSurveyUrl(String stakeholderId, String surveyId) {
        String surveys = "/contributions/" + stakeholderId + "/mySurveys";
        boolean hasAnswer = surveyService.getLatest(surveyId, stakeholderId) != null;
        return applicationProperties.frontendUrl(hasAnswer ? surveys + "/" + surveyId + "/answer/view" : surveys);
    }

    /**
     * <p>Builds the frontend review link for a Coordinator/Administrator.</p>
     * <p>The route is scoped to the recipient's own group, matching how the coordinator dashboard
     * links to a stakeholder's answer: {@code contributions/:id/stakeholder/:stakeholderId/survey/:surveyId/view}.</p>
     */
    private String buildReviewUrl(String groupId, SurveyAnswer answer) {
        return applicationProperties.frontendUrl("/contributions/" + groupId
                + "/stakeholder/" + answer.getStakeholderId()
                + "/survey/" + answer.getSurveyId()
                + "/view");
    }
}
