# EOSC Observatory Backend — Security model

## Authentication

- OIDC login (`oauth2Login`) with session cookies stored in Redis (Spring Session). Cookie
  `http-only`, timeout `server.servlet.session.timeout`. (`SecurityConfig`)
- RP-initiated OIDC logout (`oidcLogoutSuccessHandler`), with session invalidation.
- Invitations are encrypted tokens (JWE `dir`/`A256GCM`, key `observatory.invitationKey`) that expire
  after `observatory.invitationTtl`. Only the invited email can accept one, and the inviter's
  right to invite is checked again on acceptance. (`InvitationServiceImpl`)

## Roles and authorisation

- `ADMIN`: users whose email (ID token, userinfo or OAuth2 attribute) is in `observatory.admins`.
  Nobody is `ADMIN` when the property is unset. (`SecurityConfig#userAuthoritiesMapper`)
- Group roles: administrator, coordinator, stakeholder manager and contributor. Checked by custom
  expressions in `MethodSecurityExpressionsService` and by `hasPermission(...)` against the
  authorization library's store.
- Answer permissions are granted and revoked by `PermissionsUpdateAspect` when answers are created
  or deleted. Each coordinator and administrator group grants read access under its own id, so leaving
  one group keeps the access given by another. A locked survey counts as closed: its answers are
  read-only for stakeholder users until it is unlocked (`SurveyAnswerPermissions#isOpen`). Live
  edits over WebSocket are re-authorised per message against current permissions.

- Survey definitions: a coordinator can update a survey only when they coordinate both its stored type
  and the submitted one. (`SurveyController#updateSurvey`)
- News: stakeholder members create, edit and delete their stakeholder's items, and managers change
  their status. An item of another stakeholder answers 404. (`NewsItemController`)
- Survey answer comments: reading and writing need read access to the answer, resolving a thread needs
  write access, and only the author can edit or delete. (`SurveyAnswerCommentService`)

- Messaging: the messaging service doesn't authorise users, so `MessagingSystemController` checks
  every operation and takes the user's identity from the session.

  | Operation | Check |
  |---|---|
  | Get a thread, search inbox/outbox, unread counts | Member of the requested group(s) |
  | Create a thread | Sender email is the user's own, and the user is a member of the sender group |
  | Add a message | Sender email is the user's own, the user is a member of the sender group, and the user or that group takes part in the thread |
  | Mark a message read/unread | The user, or one of their groups, takes part in the thread |
  | Update or delete a thread | `ADMIN` |
  | `POST /threads/public` | Anonymous, reCAPTCHA v3 |

## URL rules

`SecurityConfig#filterChain`. The registry and catalogue controllers are component-scanned into this
application, so their endpoints are served under `/api` too.

| Rule | Paths |
|---|---|
| `permitAll` | `GET /forms/**` |
| `ADMIN` | `/logs/**`, `/forms/**`, `/dump/`, `/restore/`, `/resources/**`, `/resourceType/**`, `/search/**`, `/items/**`, `/version/**`, `/schemaService/**`, `/resourcesync/**` |
| `authenticated` | `/websocket`, `/websocket/**`, `/request/**` (catalogue data proxy) |
| `permitAll` | everything else, relying on method security |

Public paths that remain include
`GET /ui/vocabularies/map` (catalogue vocabularies) and the application endpoints without
`@PreAuthorize`.

## WebSocket rules

`SecurityConfig#messageAuthorizationManager` authorises every STOMP frame. Connecting needs login.

| Destination | Check |
|---|---|
| Subscribe to `/topic/messages/inbox/**/{email}` | The user's own email |
| Subscribe to `/topic/edit/{type}/{id}`, `/topic/active-users/{type}/{id}`, `/topic/comments/survey_answer/{id}` and its subtopics | Read access to the survey answer |
| Subscribe to `/user/topic/edit/{type}/{id}`, `/user/topic/comments/survey_answer/{id}/delete` (error replies to the sender) | Read access to the survey answer |
| Send to `/app/**` | Login. The handlers check access to the survey answer, except `leave`, or that the inbox is the user's own |
| Anything else | Denied |

## Actuator

`GET /api/actuator/health` returns the status to everyone and the component details only to users
with the `ADMIN` authority (`show-details=when-authorized`, `roles=ADMIN`).

## CSRF and CORS

- CSRF: session-backed token, header `X-XSRF-TOKEN`, mirrored to a non-`httpOnly` `XSRF-TOKEN`
  cookie (`secure` when the request is HTTPS). `GET /csrf` returns it too. The token is also required on the WebSocket handshake.

- CORS: Spring's CORS support is disabled. `SimpleCORSFilter` sends credentialed CORS headers only
  to the origins listed in `observatory.corsAllowedOrigins`, which is empty by default. Requests from
  other origins get no CORS headers. The allowed methods and headers don't include `PUT`, `PATCH` or
  `X-XSRF-TOKEN`, so serve the frontend from the same origin (for example behind one reverse proxy).
- WebSocket origins: `ws.allowedOriginPattern`.

## Input validation and CAPTCHA

- Survey answers are validated against their catalogue models.
- `POST /threads/public` (anonymous thread creation) requires reCAPTCHA (`google.recaptcha.*`).

- Document generation fetches URLs server-side with headless Chromium: those typed into survey answers,
  and any URL a logged-in user sends to `POST /resources-registry?url=`. `document-analyzer` accepts only
  `http(s)` URLs and refuses private and local addresses unless
  `document-analyzer.allow-private-addresses` is set. Restrict egress at the network level as well.
- The catalogue data proxy (`POST /request/default`) fetches caller-supplied URLs. It needs login.

## Secrets

See [configuration.md](configuration.md#secrets-management). The shipped properties contain only
empty values or placeholders.

## Personal data

- Users, stakeholders, answers and messages hold personal data in PostgreSQL, Elasticsearch,
  registry version history, Redis and the messaging service.
- `DataPrivacyAdvice` redacts message emails and document metadata in responses (`privacy.*`).

- User purge (`DELETE /api/users/{id}`, `ADMIN`) removes the user from groups, survey answers and
  their version history, news items, survey definitions, documents, comments and the messaging
  service, and records each attempt in the erasure register (schema `erasure`). Operators must
  follow [user-erasure.md](user-erasure.md): the application doesn't revoke the user's sessions.

- Logs: the application pseudonymises the user ids it writes in log messages with
  `observatory.hmacSecret`. Without the secret it masks them partly, and purges fail. The `user` log
  field is empty, or a keyed hash when `log.user.base64-secret` is set. Nothing removes an erased user's
  pseudonyms from the logs ([user-erasure.md](user-erasure.md#logs)).
- The `mail-debug` stub logs masked addresses.
- When `sentry.dsn` is set, Sentry receives errors and traces.
  Configure data scrubbing.
