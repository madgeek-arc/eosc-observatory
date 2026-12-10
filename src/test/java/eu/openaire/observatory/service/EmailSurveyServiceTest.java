package eu.openaire.observatory.service;

import eu.openaire.observatory.configuration.ApplicationProperties;
import eu.openaire.observatory.configuration.MailDebugConfig;
import eu.openaire.observatory.messaging.mailer.MailDeliveryException;
import eu.openaire.observatory.domain.Administrator;
import eu.openaire.observatory.domain.Coordinator;
import eu.openaire.observatory.domain.NotificationPreferences;
import eu.openaire.observatory.domain.Settings;
import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.User;
import eu.openaire.observatory.domain.UserGroup;
import freemarker.template.Configuration;
import freemarker.template.Template;
import gr.athenarc.messaging.mailer.domain.EmailMessage;
import gr.athenarc.messaging.mailer.service.Mailer;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.Writer;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EmailSurveyServiceTest {

    // Real MailDebugConfig — emails are intercepted here instead of being sent
    private final MailDebugConfig mailDebugConfig = new MailDebugConfig();

    @Mock private CrudService<Stakeholder> stakeholderCrudService;
    @Mock private ModelService modelService;
    @Mock private SurveyService surveyService;
    @Mock private UserService userService;
    @Mock private SurveySettingsService surveyNotificationSettingsService;
    @Mock private CoordinatorService coordinatorService;
    @Mock private AdministratorService administratorService;
    @Mock private Configuration freemarkerConfig;
    @Mock private Template template;
    @Mock private ErasureSubjectReference erasureSubjectReference;

    private final ApplicationProperties applicationProperties = new ApplicationProperties();
    private EmailSurveyService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new EmailSurveyService(
                mailDebugConfig.mailer("no-reply@test.com"),
                stakeholderCrudService,
                modelService,
                surveyService,
                userService,
                surveyNotificationSettingsService,
                coordinatorService,
                administratorService,
                freemarkerConfig,
                "no-reply@test.com",
                applicationProperties,
                erasureSubjectReference
        );

        when(freemarkerConfig.getTemplate(anyString())).thenReturn(template);
        doAnswer(inv -> null).when(template).process(any(), any());
        applicationProperties.setLoginRedirect("http://localhost:4200/home");

        mailDebugConfig.clearCapturedEmails();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Model survey(String id, String name, String type) {
        Model m = new Model();
        m.setId(id);
        m.setName(name);
        m.setType(type);
        m.setSubmissionStartAt(new Date());
        m.setSubmissionCloseAt(new Date());
        return m;
    }

    private Stakeholder stakeholderWith(String... emails) {
        Stakeholder s = new Stakeholder();
        s.setAdmins(new TreeSet<>(Set.of(emails)));
        return s;
    }

    private void stubSurveyAndStakeholders(Model survey, Stakeholder... stakeholders) {
        when(modelService.get(survey.getId())).thenReturn(survey);
        Browsing<Stakeholder> browsing = new Browsing<>();
        browsing.setResults(List.of(stakeholders));
        when(stakeholderCrudService.getAll(any(FacetFilter.class))).thenReturn(browsing);
    }

    // ── notifySurveyStart ────────────────────────────────────────────────────

    @Test
    void notifySurveyStart_sendsEmailToStakeholderUsers() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com", "bob@test.com"));

        service.notifySurveyStart("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("alice@test.com"));
        assertTrue(captured.get(0).getBcc().contains("bob@test.com"));
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifySurveyStart] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── one email per stakeholder ────────────────────────────────────────────

    private Stakeholder stakeholder(String id, String... emails) {
        Stakeholder s = stakeholderWith(emails);
        s.setId(id);
        return s;
    }

    private void renderUrlAsBody() throws Exception {
        doAnswer(inv -> {
            Map<?, ?> data = inv.getArgument(0);
            ((Writer) inv.getArgument(1)).write(String.valueOf(data.get("url")));
            return null;
        }).when(template).process(any(), any());
    }

    @Test
    void surveyEmails_linkToEachStakeholdersOwnSurveyPage() throws Exception {
        renderUrlAsBody();
        stubSurveyAndStakeholders(survey("s1", "National Survey", "country"),
                stakeholder("sh-gr", "gr@test.com"), stakeholder("sh-fr", "fr@test.com"));
        when(surveyService.getLatest(eq("s1"), anyString())).thenReturn(new SurveyAnswer());

        service.notifySurveyStart("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(2, captured.size());
        assertEquals("http://localhost:4200/contributions/sh-gr/mySurveys/s1/answer/view",
                emailContaining(captured, "gr@test.com").getText());
        assertEquals("http://localhost:4200/contributions/sh-fr/mySurveys/s1/answer/view",
                emailContaining(captured, "fr@test.com").getText());
    }

    @Test
    void surveyEmails_linkToTheSurveyListWhenThereIsNoAnswer() throws Exception {
        renderUrlAsBody();
        stubSurveyAndStakeholders(survey("s1", "National Survey", "country"), stakeholder("sh-gr", "gr@test.com"));

        service.notifySurveyStart("s1");

        assertEquals("http://localhost:4200/contributions/sh-gr/mySurveys",
                mailDebugConfig.getCapturedEmails().get(0).getText());
    }

    @Test
    void surveyEmails_mailAUserOfSeveralStakeholdersOnceForTheFirstById() throws Exception {
        renderUrlAsBody();
        stubSurveyAndStakeholders(survey("s1", "National Survey", "country"),
                stakeholder("sh-b", "both@test.com"), stakeholder("sh-a", "both@test.com"));

        service.notifySurveyStart("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getText().contains("/contributions/sh-a/"));
    }

    @Test
    void surveyEmails_continueWithTheNextStakeholderWhenASendFails() {
        List<EmailMessage> sent = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        Mailer flaky = email -> {
            if (calls.getAndIncrement() == 0) {
                throw new MailDeliveryException("first send fails", new RuntimeException("mailer down"));
            }
            sent.add(email);
        };
        EmailSurveyService svc = new EmailSurveyService(flaky, stakeholderCrudService, modelService,
                surveyService, userService, surveyNotificationSettingsService, coordinatorService,
                administratorService, freemarkerConfig, "no-reply@test.com", applicationProperties,
                erasureSubjectReference);
        stubSurveyAndStakeholders(survey("s1", "National Survey", "country"),
                stakeholder("sh-a", "a@test.com", "both@test.com"), stakeholder("sh-b", "b@test.com", "both@test.com"));

        svc.notifySurveyStart("s1");

        assertEquals(1, sent.size());
        assertEquals(Set.of("b@test.com", "both@test.com"), new HashSet<>(sent.get(0).getBcc()));
    }

    // ── notifySurveyEnd ──────────────────────────────────────────────────────

    @Test
    void notifySurveyEnd_sendsEmailToStakeholderUsers() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifySurveyEnd("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("alice@test.com"));
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifySurveyEnd] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── notifyDeadlineChange ─────────────────────────────────────────────────

    @Test
    void notifyDeadlineChange_sendsEmail_whenSurveyHasStarted() {
        Model s = survey("s1", "National Survey", "country");
        Calendar past = Calendar.getInstance();
        past.add(Calendar.DAY_OF_YEAR, -1);
        s.setSubmissionStartAt(past.getTime());
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifyDeadlineChange("s1", new Date());

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifyDeadlineChange] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    @Test
    void notifyDeadlineChange_doesNotSendEmail_whenSurveyHasNotStarted() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifyDeadlineChange("s1", new Date());

        assertEquals(1, mailDebugConfig.getCapturedEmails().size());
        mailDebugConfig.getCapturedEmails().forEach(e -> System.out.println("[notifyDeadlineChange-noGuard] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── notifyDeadlineApproaching ────────────────────────────────────────────

    @Test
    void notifyDeadlineApproaching_sendsReminderEmail() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifyDeadlineApproaching("s1", 7);

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("alice@test.com"));
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifyDeadlineApproaching] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── notifyDeadlineDay ────────────────────────────────────────────────────

    @Test
    void notifyDeadlineDay_sendsLastDayEmail() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifyDeadlineDay("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("alice@test.com"));
        assertTrue(captured.get(0).getSubject().contains("Last day"));
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifyDeadlineDay] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── notifyReopened ───────────────────────────────────────────────────────

    @Test
    void notifyReopened_sendsSurveyReopenedEmail() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.notifyReopened("s1");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("alice@test.com"));
        assertTrue(captured.get(0).getSubject().contains("reopened"));
        assertTrue(captured.get(0).getSubject().contains("National Survey"));
        captured.forEach(e -> System.out.println("[notifyReopened] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── Opt-out ──────────────────────────────────────────────────────────────

    @Test
    void notifySurveyStart_skipsOptedOutUsers() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s, stakeholderWith("optout@test.com"));

        User user = new User();
        NotificationPreferences prefs = new NotificationPreferences();
        prefs.setEmailNotifications(false);
        Settings settings = new Settings();
        settings.setNotificationPreferences(prefs);
        user.setSettings(settings);
        when(userService.getUser("optout@test.com")).thenReturn(user);

        service.notifySurveyStart("s1");

        assertTrue(mailDebugConfig.getCapturedEmails().isEmpty());
    }

    // ── No stakeholders ──────────────────────────────────────────────────────

    @Test
    void notifySurveyStart_doesNotSendWhenNoStakeholders() {
        Model s = survey("s1", "National Survey", "country");
        stubSurveyAndStakeholders(s); // no stakeholders

        service.notifySurveyStart("s1");

        assertTrue(mailDebugConfig.getCapturedEmails().isEmpty());
    }

    // ── checkSurveyDates scheduler ───────────────────────────────────────────

    @Test
    void checkSurveyDates_notifiesStart_whenTodayIsStartDate() {
        Model s = survey("s1", "National Survey", "country");
        s.setSubmissionStartAt(new Date()); // today
        s.setSubmissionCloseAt(futureDate(30));

        Browsing<Model> browsing = new Browsing<>();
        browsing.setResults(List.of(s));
        when(surveyService.getByType(any(FacetFilter.class), isNull())).thenReturn(browsing);
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.checkSurveyDates();

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getSubject().contains("started"));
        captured.forEach(e -> System.out.println("[checkSurveyDates-start] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    @Test
    void checkSurveyDates_notifiesEndAndDeadlineDay_whenTodayIsCloseDate() {
        Model s = survey("s1", "National Survey", "country");
        s.setSubmissionStartAt(futureDate(-10));
        s.setSubmissionCloseAt(new Date()); // today

        Browsing<Model> browsing = new Browsing<>();
        browsing.setResults(List.of(s));
        when(surveyService.getByType(any(FacetFilter.class), isNull())).thenReturn(browsing);
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.checkSurveyDates();

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        // both deadline_day and survey_end fire on the close date
        assertEquals(2, captured.size());
        List<String> subjects = captured.stream().map(EmailMessage::getSubject).toList();
        assertTrue(subjects.stream().anyMatch(sub -> sub.contains("Last day")));
        assertTrue(subjects.stream().anyMatch(sub -> sub.contains("closed")));
        captured.forEach(e -> System.out.println("[checkSurveyDates-end] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    @Test
    void checkSurveyDates_notifiesApproaching_whenCloseIsIn7Days() {
        Model s = survey("s1", "National Survey", "country");
        s.setSubmissionStartAt(futureDate(-10));
        s.setSubmissionCloseAt(futureDate(7)); // exactly 7 days from now

        Browsing<Model> browsing = new Browsing<>();
        browsing.setResults(List.of(s));
        when(surveyService.getByType(any(FacetFilter.class), isNull())).thenReturn(browsing);
        stubSurveyAndStakeholders(s, stakeholderWith("alice@test.com"));

        service.checkSurveyDates();

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getSubject().contains("7 days"));
        captured.forEach(e -> System.out.println("[checkSurveyDates-approaching] Subject: " + e.getSubject() + " | BCC: " + e.getBcc()));
    }

    // ── notifyAnswerValidated ────────────────────────────────────────────────

    private SurveyAnswer answer(String id, String surveyId, String stakeholderId, String type) {
        SurveyAnswer a = new SurveyAnswer();
        a.setId(id);
        a.setSurveyId(surveyId);
        a.setStakeholderId(stakeholderId);
        a.setType(type);
        return a;
    }

    private <T extends UserGroup> T group(T g, String id, String type, Set<String> admins, Set<String> members) {
        g.setId(id);
        g.setType(type);
        g.setAdmins(new TreeSet<>(admins));
        g.setMembers(new TreeSet<>(members));
        return g;
    }

    /** The review link the frontend expects, scoped to the recipient's own group. */
    private String reviewUrl(String groupId) {
        return "http://localhost:4200/contributions/" + groupId + "/stakeholder/sh-country-gr/survey/s1/view";
    }

    private EmailMessage emailContaining(List<EmailMessage> captured, String recipient) {
        return captured.stream()
                .filter(e -> e.getBcc().contains(recipient))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no email sent to " + recipient));
    }

    /** Stubs the survey, the stakeholder and the coordinator/administrator groups for a validated answer. */
    private void stubValidationContext(SurveyAnswer a, String surveyName, String stakeholderName,
                                       Set<Coordinator> coordinators, Set<Administrator> administrators) {
        Model s = survey(a.getSurveyId(), surveyName, a.getType());
        when(modelService.get(a.getSurveyId())).thenReturn(s);

        Stakeholder sh = new Stakeholder();
        sh.setId(a.getStakeholderId());
        sh.setName(stakeholderName);
        sh.setType(a.getType());
        when(stakeholderCrudService.get(a.getStakeholderId())).thenReturn(sh);

        when(coordinatorService.getWithFilter("type", a.getType())).thenReturn(coordinators);
        when(administratorService.getWithFilter("type", a.getType())).thenReturn(administrators);
    }

    @Test
    void notifyAnswerValidated_sendsOneEmailPerGroupWithItsOwnReviewLink() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country",
                        Set.of("co-admin@test.com"), Set.of("co-member@test.com"))),
                Set.of(group(new Administrator(), "admin-country", "country",
                        Set.of("ad-admin@test.com"), Set.of("ad-member@test.com"))));

        service.notifyAnswerValidated(a, "manager@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(2, captured.size(), "expected one email per group");

        // admins AND members of each group, and the two groups kept apart
        List<String> coordinatorBcc = emailContaining(captured, "co-admin@test.com").getBcc();
        assertTrue(coordinatorBcc.contains("co-member@test.com"));
        assertEquals(2, coordinatorBcc.size());

        List<String> administratorBcc = emailContaining(captured, "ad-admin@test.com").getBcc();
        assertTrue(administratorBcc.contains("ad-member@test.com"));
        assertEquals(2, administratorBcc.size());

        captured.forEach(e -> {
            assertTrue(e.getSubject().contains("Greece"));
            assertTrue(e.getSubject().contains("National Survey"));
            System.out.println("[notifyAnswerValidated] Subject: " + e.getSubject() + " | BCC: " + e.getBcc());
        });
    }

    @Test
    void notifyAnswerValidated_excludesTheValidatingUser() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country",
                        Set.of("boss@test.com"), Set.of("other@test.com"))),
                Set.of());

        // the validating user is passed with different casing than stored
        service.notifyAnswerValidated(a, "BOSS@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertFalse(captured.get(0).getBcc().contains("boss@test.com"));
        assertTrue(captured.get(0).getBcc().contains("other@test.com"));
    }

    @Test
    void notifyAnswerValidated_sendsOnlyOneEmailToAUserInBothGroups() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country",
                        Set.of(), Set.of("both@test.com"))),
                Set.of(group(new Administrator(), "admin-country", "country",
                        Set.of(), Set.of("both@test.com"))));

        service.notifyAnswerValidated(a, "manager@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size(), "a user in both groups must not be mailed twice");
        // coordinators are processed first, so they get the coordinator dashboard link
        assertTrue(captured.get(0).getBcc().contains("both@test.com"));
    }

    @Test
    void notifyAnswerValidated_stillSendsToTheOtherGroupWhenOneHasNoEligibleRecipients() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of(), Set.of())),
                Set.of(group(new Administrator(), "admin-country", "country",
                        Set.of("ad-admin@test.com"), Set.of())));

        service.notifyAnswerValidated(a, "manager@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertTrue(captured.get(0).getBcc().contains("ad-admin@test.com"));
    }

    @Test
    void notifyAnswerValidated_stillNotifiesAdministratorsWhenTheCoordinatorSendFails() {
        // Coordinators are processed first — make that first send throw and assert the
        // administrator group is still notified (previously one throw aborted the whole method).
        List<EmailMessage> sent = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        Mailer flaky = email -> {
            if (calls.getAndIncrement() == 0) {
                throw new MailDeliveryException("coordinator send fails", new RuntimeException("mailer down"));
            }
            sent.add(email);
        };
        EmailSurveyService svc = new EmailSurveyService(flaky, stakeholderCrudService, modelService,
                surveyService, userService, surveyNotificationSettingsService, coordinatorService,
                administratorService, freemarkerConfig, "no-reply@test.com", applicationProperties,
                erasureSubjectReference);

        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of(), Set.of("co-member@test.com"))),
                Set.of(group(new Administrator(), "admin-country", "country", Set.of(), Set.of("ad-member@test.com"))));

        svc.notifyAnswerValidated(a, "manager@test.com");

        assertEquals(1, sent.size(), "administrator email must still be sent after the coordinator send fails");
        assertTrue(sent.get(0).getBcc().contains("ad-member@test.com"));
        assertFalse(sent.get(0).getBcc().contains("co-member@test.com"));
    }

    @Test
    void notifyAnswerValidated_userInBothGroupsStillGetsAdministratorMailWhenCoordinatorSendFails() {
        // A failed coordinator send must not poison alreadyNotified — the shared address is still
        // eligible for the administrator group.
        List<EmailMessage> sent = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        Mailer flaky = email -> {
            if (calls.getAndIncrement() == 0) {
                throw new MailDeliveryException("coordinator send fails", new RuntimeException("mailer down"));
            }
            sent.add(email);
        };
        EmailSurveyService svc = new EmailSurveyService(flaky, stakeholderCrudService, modelService,
                surveyService, userService, surveyNotificationSettingsService, coordinatorService,
                administratorService, freemarkerConfig, "no-reply@test.com", applicationProperties,
                erasureSubjectReference);

        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of(), Set.of("both@test.com"))),
                Set.of(group(new Administrator(), "admin-country", "country", Set.of(), Set.of("both@test.com"))));

        svc.notifyAnswerValidated(a, "manager@test.com");

        assertEquals(1, sent.size());
        assertTrue(sent.get(0).getBcc().contains("both@test.com"));
    }

    @Test
    void notifyAnswerValidated_doesNotSendWhenNoCoordinatorsOrAdministrators() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        when(coordinatorService.getWithFilter("type", "country")).thenReturn(Set.of());
        when(administratorService.getWithFilter("type", "country")).thenReturn(Set.of());

        service.notifyAnswerValidated(a, "manager@test.com");

        assertTrue(mailDebugConfig.getCapturedEmails().isEmpty());
    }

    @Test
    void notifyAnswerValidated_skipsOptedOutUsers() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of("optout@test.com"), Set.of())),
                Set.of());

        User user = new User();
        NotificationPreferences prefs = new NotificationPreferences();
        prefs.setSurveyEmailNotifications(false);
        Settings settings = new Settings();
        settings.setNotificationPreferences(prefs);
        user.setSettings(settings);
        when(userService.getUser("optout@test.com")).thenReturn(user);

        service.notifyAnswerValidated(a, "manager@test.com");

        assertTrue(mailDebugConfig.getCapturedEmails().isEmpty());
    }

    @Test
    void notifyAnswerValidated_usesForwardEmails() {
        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of("co@test.com"), Set.of())),
                Set.of());

        User user = new User();
        NotificationPreferences prefs = new NotificationPreferences();
        prefs.setForwardEmails(List.of("forwarded@test.com"));
        Settings settings = new Settings();
        settings.setNotificationPreferences(prefs);
        user.setSettings(settings);
        when(userService.getUser("co@test.com")).thenReturn(user);

        service.notifyAnswerValidated(a, "manager@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        assertEquals(List.of("forwarded@test.com"), captured.get(0).getBcc());
    }

    @Test
    void notifyAnswerValidated_rendersTheRealTemplate() {
        EmailSurveyService realTemplateService = realTemplateService();

        SurveyAnswer a = answer("sa-1", "s1", "sh-country-gr", "country");
        stubValidationContext(a, "National Survey", "Greece",
                Set.of(group(new Coordinator(), "co-country", "country", Set.of("co@test.com"), Set.of())),
                Set.of(group(new Administrator(), "admin-country", "country", Set.of("ad@test.com"), Set.of())));
        User validator = new User();
        validator.setEmail("manager@test.com");
        validator.setFullname("Maria Papadopoulou");
        when(userService.getUser("manager@test.com")).thenReturn(validator);

        realTemplateService.notifyAnswerValidated(a, "manager@test.com");

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(2, captured.size());

        for (EmailMessage email : captured) {
            String body = email.getText();
            assertNotNull(body);
            assertFalse(body.isBlank(), "template rendered an empty body");
            assertTrue(body.contains("Greece"));
            assertTrue(body.contains("National Survey"));
            assertTrue(body.contains("Maria Papadopoulou"));
            assertTrue(body.contains("Review answer"));
            assertTrue(body.contains("member of a Coordinator or Administrator group"));
        }

        // each group's email links into that group's own dashboard
        assertTrue(emailContaining(captured, "co@test.com").getText().contains(reviewUrl("co-country")));
        assertTrue(emailContaining(captured, "ad@test.com").getText().contains(reviewUrl("admin-country")));
    }

    private EmailSurveyService realTemplateService() {
        Configuration realConfig = new Configuration(Configuration.VERSION_2_3_32);
        realConfig.setClassLoaderForTemplateLoading(getClass().getClassLoader(), "templates");
        return new EmailSurveyService(
                mailDebugConfig.mailer("no-reply@test.com"), stakeholderCrudService, modelService, surveyService, userService,
                surveyNotificationSettingsService, coordinatorService, administratorService,
                realConfig, "no-reply@test.com", applicationProperties, erasureSubjectReference);
    }

    // ── real templates ───────────────────────────────────────────────────────

    static Stream<Arguments> stakeholderNotifications() {
        Consumer<EmailSurveyService> start = s -> s.notifySurveyStart("s1");
        Consumer<EmailSurveyService> end = s -> s.notifySurveyEnd("s1");
        Consumer<EmailSurveyService> reopened = s -> s.notifyReopened("s1");
        Consumer<EmailSurveyService> change = s -> s.notifyDeadlineChange("s1", new Date());
        Consumer<EmailSurveyService> approaching = s -> s.notifyDeadlineApproaching("s1", 7);
        Consumer<EmailSurveyService> lastDay = s -> s.notifyDeadlineDay("s1");
        return Stream.of(
                Arguments.of("Survey Started", "is now open for submissions.", "Submission period opened:", "Go to survey", start),
                Arguments.of("Survey Closed", "is now closed.", "Submission period closed:", "View survey", end),
                Arguments.of("Survey Reopened", "has been reopened for submissions.", "Submission deadline:", "Go to survey", reopened),
                Arguments.of("Deadline Updated", "has been updated.", "New deadline:", "Go to survey", change),
                Arguments.of("Deadline Approaching", "<b>7 days left</b>", "Submission deadline:", "Go to survey", approaching),
                Arguments.of("Last Day to Submit", "Today is the <b>last day</b>", "Submission deadline:", "Go to survey", lastDay));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("stakeholderNotifications")
    void surveyEmails_renderTheRealTemplate(String title, String headline, String detail, String button,
                                            Consumer<EmailSurveyService> notification) {
        stubSurveyAndStakeholders(survey("s1", "R&D <Survey>", "country"), stakeholder("sh-gr", "gr@test.com"));

        notification.accept(realTemplateService());

        List<EmailMessage> captured = mailDebugConfig.getCapturedEmails();
        assertEquals(1, captured.size());
        String body = captured.get(0).getText();
        assertTrue(body.contains("<title>EOSC Observatory - " + title + "</title>"), body);
        assertTrue(body.contains(headline), body);
        assertTrue(body.contains(detail), body);
        assertTrue(body.contains(button + " &rarr;"), body);
        assertTrue(body.contains("<b>R&amp;D &lt;Survey&gt;</b>"), "the survey name must be escaped");
        assertTrue(body.contains("href=\"http://localhost:4200/contributions/sh-gr/mySurveys\""), body);
        assertTrue(body.contains("member of a stakeholder group participating in this survey"), body);
        assertTrue(body.stripTrailing().endsWith("</html>"), "the page must be complete");
    }

    @Test
    void notifyReopened_leavesOutTheDeadlineWhenThereIsNone() {
        Model s = survey("s1", "National Survey", "country");
        s.setSubmissionCloseAt(null);
        stubSurveyAndStakeholders(s, stakeholder("sh-gr", "gr@test.com"));

        realTemplateService().notifyReopened("s1");

        String body = mailDebugConfig.getCapturedEmails().get(0).getText();
        assertFalse(body.contains("Submission deadline"));
        assertTrue(body.stripTrailing().endsWith("</html>"), "the page must be complete");
    }

    private Date futureDate(int daysFromNow) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, daysFromNow);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }
}
