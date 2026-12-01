# EOSC Observatory Backend — API

The generated OpenAPI document is the canonical endpoint reference. This page gives only an
overview.

| Item | Value |
|---|---|
| Base URL | `http(s)://<host>:8280/api` |
| Swagger UI | `/api/swagger-ui/index.html` (springdoc 2.8.9) with groups *1. EOSC Observatory* (`eu.openaire.observatory`), *2. Dynamic Catalogue* (`gr.uoa.di.madgik.catalogue`), *3. Registry Core* (`gr.uoa.di.madgik.registry`) |
| OpenAPI JSON | `/api/v3/api-docs` (or `/api/v3/api-docs/<group>`). Generated at runtime, not version-controlled. The version comes from `@project.version@` |
| Authentication | Session cookie from the OIDC login flow (`/api/oauth2/authorization/<registration>`, Spring Security defaults). Logout at `GET`/`POST /api/logout` |
| CSRF | `X-XSRF-TOKEN` header on state-changing requests. Token from the `XSRF-TOKEN` cookie or `GET /api/csrf`. Swagger UI sends it automatically |
| Authorisation | `@PreAuthorize` per endpoint, plus the URL rules in [security-model.md](security-model.md#url-rules) |
| Errors | JSON from `ExceptionControllerAdvice` (extends catalogue's `GenericExceptionController`) |
| Versioning | None in paths. The API version equals the application version |

## Major groups (application controllers)

| Area | Controllers (`src/main/java/eu/openaire/observatory/...`) |
|---|---|
| Organisation | `controller/AdministratorController`, `CoordinatorController`, `StakeholderController`, `GroupsController`, `InvitationController` (`POST /invitation` creates and emails an invitation, `POST /invitation/accept` accepts one) |
| Surveys | `controller/SurveyController`, `SurveySettingsController`, `SurveyAnswerCommentController`, `CsvController` (`GET /csv/export/external/{id}?year=&validatedOnly=`, `ADMIN`: only the external questions, filled by `datasets/DatasetExternalValueProvider` from the `external_datasets` entries of each question's dataset, as uploaded; questions without a dataset stay empty; `validatedOnly=true` keeps only the stakeholders whose latest answer is validated, as in the answer exports) |
| Users and policy | `controller/UserController` (including `DELETE /users/{id}`, the `ADMIN` user purge), `PrivacyPolicyController`, `PermissionController`, `CsrfController` |
| Content | `controller/DashboardController` (`/dashboards/{code}/types/...`: widget defaults per stakeholder type and per-stakeholder overrides), `NewsItemController`, `datasets/DatasetController` (`GET /datasets` takes optional `year`, `country`, `name`, `authority`, `value`, `comment` filters: whole values, any case, blank ones ignored), `resources/ResourcesController`, `resources/analyzer/DocumentAnalyzerController` |
| Integrations | `messaging/MessagingSystemController` (threads, inbox/outbox, `POST /threads/public` with reCAPTCHA), `statistics/StatsToolWrapperController`, `controller/AnalyticsController` |
| Realtime | STOMP destinations in [integration.md](integration.md#frontend-websocket) |

Embedded registry and catalogue controllers also appear under `/api` (see [security-model.md](security-model.md)
for their access rules).
