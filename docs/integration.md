# EOSC Observatory Backend — Integrations

This document describes which components the EOSC Observatory Backend communicates with, and why.
The keys and their defaults are in [configuration.md](configuration.md).

## Overview

| Component | Direction | Purpose | Protocol | Configuration |
|---|---|---|---|---|
| Observatory frontend | Inbound | All user-facing operations | REST (JSON), STOMP over SockJS | `ws.allowedOriginPattern`, `observatory.*` |
| OIDC identity provider | Outbound | User login and logout | OpenID Connect | `spring.security.oauth2.client.*` |
| PostgreSQL | Outbound | Registry, permissions, comments, datasets, erasure register | JDBC | `registry.datasource.*`, `authorization.datasource.*`, `commenting.datasource.*`, `datasets.datasource.*`, `erasure.datasource.*` |
| Elasticsearch | Outbound | Search index for registry resources | HTTP | `registry.elasticsearch.*` |
| Redis | Outbound | Sessions, survey-answer cache | Redis | `spring.data.redis.*` |
| Mailer | Outbound | Email delivery | REST (`POST {host}/mails` through `ResilientMailer`) | `mailer.client.*`, `mailer.retry.*`, `mailer.from` |
| Messaging system | Outbound | Threads and messages between users and groups, user erasure | REST (`messaging-client`) | `messaging-system.client.*` |
| Statistics tool | Outbound | Indicator data for charts | HTTP GET | `stats-tool.endpoint`, `stats-tool.query-access[*]` |
| Matomo | Outbound | Page-view analytics | HTTP | `analytics.url`, `analytics.token` |
| OpenAI | Outbound | Document generation | HTTPS (Spring AI through `document-analyzer`) | `spring.ai.openai.*` |
| Websites referenced in survey answers | Outbound | Fetch documents for generation | HTTP(S), headless Chromium (`document-analyzer`) | — |
| Google reCAPTCHA | Outbound | Bot protection on the public messaging-thread endpoint | HTTPS (`recaptcha`) | `google.recaptcha.*` |
| Sentry | Outbound | Error and performance reporting | HTTPS | `sentry.*` |

The `registry`, `catalogue` and `authorization` projects are linked into the application as libraries.
Calls to them are in-process; their only network connections are the PostgreSQL and Elasticsearch
connections above.

## Inbound

### Frontend (REST)

- Base path: `http://<host>:8280/api` (`server.servlet.context-path=/api`).
- Authentication: session cookie obtained through the OIDC login flow. The frontend initiates login via
  the standard Spring Security OAuth2 endpoints and is redirected to `observatory.login-redirect`.
- CSRF token, CORS and access rules: see [security-model.md](security-model.md).
- Reference: see [api.md](api.md).

### Frontend (WebSocket)

- Endpoint: `/api/websocket` (SockJS, STOMP). Allowed origins: `ws.allowedOriginPattern`. Returns `401`
  without a login session.
- Application prefix `/app`; broker topics under `/topic`.
- The handshake validates the CSRF token. Access to each destination is described in
  [security-model.md](security-model.md#websocket-rules).

| Purpose | Client sends to | Client subscribes to |
|---|---|---|
| Presence | `/app/join/{type}/{id}`, `/app/leave/{type}/{id}`, `/app/focus/{type}/{id}/{field}` | `/topic/active-users/{type}/{id}` |
| Concurrent edit | `/app/edit/{type}/{id}` | `/topic/edit/{type}/{id}` |
| Survey-answer comments | `/app/comments/survey_answer/{targetId}[/{threadId}[/messages[/{messageId}]]]` (plus `/resolve` and `/delete` variants) | `/topic/comments/survey_answer/{targetId}` (deletions on `.../delete`) |
| Inbox | `/app/messages/inbox/unread/{userId}` | `/topic/messages/inbox/unread/{email}`, `/topic/messages/inbox/notification/{email}` |

## Outbound

### OIDC identity provider

Authenticates users (authorization-code flow through `spring-boot-starter-oauth2-client`). The email
claim identifies the user throughout the application and decides `ADMIN` status via
`observatory.admins`. Logout is RP-initiated and returns to `observatory.logout-redirect`. The client
registration is not defined in the shipped properties and must be supplied per environment.

### Mailer

Emails (survey notifications, answer validation, invitations, message and comment notifications) are
built from FreeMarker templates and posted to `{mailer.client.host}/mails` by `ResilientMailer`, using
`mailer.from` as the sender. Recipients are placed in BCC, and each user's notification preferences
(opt-out, forwarding addresses) are applied first.

- Message, deadline-change and survey-reopened emails are sent in the background, the others on the
  calling thread. Connect and read timeouts apply to each send.
- Connection failures and `5xx` responses other than `502` are retried. Read timeouts, `4xx` and `502`
  (SMTP delivery failed) are not, since the mail may already have reached some recipients.
- After the last attempt it throws `MailDeliveryException`. Callers catch it and log.
- With the `mail-debug` profile, a stub logs the emails instead of sending them.

### Messaging system

`MessagingSystemController` extends the `messaging-client` controller and delegates thread and message
storage to the remote service at `messaging-system.client.endpoint`. The client is built on the
application's `WebClient.Builder` and sends `messaging-system.client.api-key` as `X-API-Key` when set.
The backend:

- Authorises every operation, because the messaging service doesn't authorise users (see
  [security-model.md](security-model.md#roles-and-authorisation)).
- Resolves group recipients to users, sends email notifications, and pushes unread counts and
  incoming-message notifications to connected WebSocket users.
- Erases a purged user from the messaging service (`anonymizeUser`, waiting up to a bounded timeout).

### Statistics tool

`GET /api/statistics/raw?json=<query>` forwards the query to `stats-tool.endpoint` (`raw` path). Before
forwarding, `StatsQuerySecurity` matches the query against `stats-tool.query-access[*]`: queries marked
`open` are allowed for everyone, and `restricted` queries require membership of the listed groups. Errors
returned by the tool are logged and surfaced as a runtime error.

### Matomo analytics

`GET /api/analytics/pageviews` and `/api/analytics/pageviews/{path}` call the Matomo reporting API at
`analytics.url`, authenticated with `analytics.token`, once or twice per requested month, and aggregate
page views per month (optionally for one country). Months are requested in parallel and cached in memory,
the current month for a shorter time than past ones. The application doesn't start without both properties.

### OpenAI

`POST /api/resources-registry/generate` (admin) starts asynchronous document generation. For each answer
the backend extracts document URLs, sends them with a template to the model configured in
`spring.ai.openai.chat.options.model` through the `document-analyzer` library, and stores the result as
a `document` resource. A document is regenerated when its recorded model differs from the configured
one. The API key is `spring.ai.openai.api-key`; the shipped value is a placeholder.

### reCAPTCHA

Enabled with `@EnableReCaptcha` and applied with `@ReCaptcha` to the public thread creation endpoint of
`MessagingSystemController`. The token is read from the `g-recaptcha-response` header and verified
against `google.recaptcha.url` with a score threshold of `google.recaptcha.threshold` (v3).

### PostgreSQL, Elasticsearch and Redis

Connection settings are described in [architecture.md](architecture.md#persistence). If Elasticsearch
or Redis is unavailable the dependent features (search, sessions, answer caching) fail; the backend
does not provide fallbacks for them.

## Flow: editing a survey answer

Source: [diagrams/data-flow.mmd](diagrams/data-flow.mmd)

```mermaid
sequenceDiagram
    participant FE as Frontend
    participant BE as Backend
    participant R as Redis
    participant REG as Registry (PostgreSQL + ES)
    participant A as Authorization

    FE->>BE: GET /api/answers/{id}
    BE->>A: can user read?
    A-->>BE: permissions
    BE-->>FE: survey answer
    FE->>BE: STOMP join /app/join/{type}/{id}
    BE-->>FE: /topic/active-users/{type}/{id}
    FE->>BE: PUT /api/answers/{id}/answer
    BE->>A: can user write?
    BE->>R: cache revision (sa-*)
    loop every 120 s
        BE->>R: fetch sa-* entries older than 10 min
        BE->>REG: update survey answer
    end
```

## Error, retry and timeout behaviour

- Permission assignment after survey-answer creation is retried (`PermissionsUpdateAspect`).
- Failures flushing a cached survey answer are logged and skipped. The next scheduler run tries again.
- Mail: see [Mailer](#mailer).
- Messaging system and Matomo: timeouts, no retries.
- No explicit timeouts or retries are configured for the statistics tool or OpenAI clients.
  The defaults of the underlying HTTP clients apply.
