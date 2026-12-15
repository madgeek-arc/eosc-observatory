# EOSC Observatory Backend — Deployment

The executable definitions are [`Dockerfile`](../Dockerfile) and [`Jenkinsfile`](../Jenkinsfile).
This guide summarises them. Production topology (orchestrator, networks) isn't defined in the
repository. The image can run with Docker Compose or on Kubernetes, and the jar can run as a system
service.

**Run exactly one instance**, including during deployments (no rolling update with two instances
alive). Schedulers, survey-answer locks and the purge lock are in-memory, and the user erasure
procedure assumes a single backend ([user-erasure.md](user-erasure.md)).

## Prerequisites

| Dependency | Notes |
|---|---|
| PostgreSQL | Databases `registry` (also hosts the `commenting`, `external_datasets` and `erasure` schemas by default) and `permissions`. The `tablefunc` extension is needed by the registry |
| Elasticsearch | Reachable at `registry.elasticsearch.uris` (7.x API, registry client 7.17) |
| Redis | Sessions and cache |
| OIDC provider | Client registration for the backend |
| Mailer and messaging services | Reachable at `mailer.client.host` and `messaging-system.client.endpoint`. Set their API keys here if the services require them |
| Statistics tool, Matomo, OpenAI, Google reCAPTCHA, Sentry | Outbound HTTPS |
| Websites referenced in surveys | Outbound HTTP(S) for document extraction |

## Build and package

```bash
./mvnw -B package -DskipTests            # target/observatory-<version>.jar
docker build -t observatory:<version> .  # needs the jar in target/
```

The Docker build has two stages. (`Dockerfile`):

1. `maven:3.9-eclipse-temurin-21-jammy` resolves dependencies and installs Playwright Chromium into
   `/ms-playwright`.
2. `eclipse-temurin:21-jre-jammy` installs Chromium's OS libraries and copies `target/*.jar` and
   `/ms-playwright`. It sets `PLAYWRIGHT_BROWSERS_PATH` and `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`, and
   runs as the non-root user `observatory` with `java -jar /app/observatory.jar`.

The image declares no `EXPOSE` or `HEALTHCHECK`. Configure the port (`8280`) and probes in the
orchestrator.

## CI/CD (Jenkins)

| Stage | When | What |
|---|---|---|
| Determine Docker Tag | always | Tag = Maven project version |
| Package | always | `./mvnw -B package -DskipTests` |
| Unit tests / Integration tests | non-tag builds | `surefire:test` and `failsafe:integration-test` with JaCoCo. Failures mark the build unstable |
| Dependency Check | always | OWASP with an NVD key from Jenkins credentials |
| MegaLinter | always | `oxsecurity/megalinter-java` (checkstyle `google_checks.xml`, PMD, cspell, jscpd, hadolint, trivy misconfig) |
| Build Image | tags, `main`, `develop` | `docker build` tagged `<registry>/observatory:<version>` |
| Upload Image | tags, `main`, `develop` | Push `<version>`. Tags also push `<major.minor>` and `latest`. SNAPSHOTs push `dev` |
| Handle Releases | `main` | `release-please github-release` and `release-pr` |

Before a release, check that `pom.xml` has no `SNAPSHOT` dependencies.

The target registry and credentials are defined in the `Jenkinsfile` environment and Jenkins
credentials. They aren't repeated here.

## Runtime

| Aspect | Value |
|---|---|
| Port | `8280`, context path `/api` |
| Volumes | `/app/logs` (recommended, see [Logging](#logging)). Without it, log files are lost when the container is recreated |
| User | `observatory`, UID/GID `10001` |
| Start order | PostgreSQL, Elasticsearch, Redis → mailer, messaging-system → backend → frontend |
| Configuration | Environment variables or a mounted properties file (see [configuration.md](configuration.md)) |

## Logging

The application writes every log line to stdout and to `/app/logs/observatory.log` (log4j2
configuration in `src/main/resources/log4j2.xml`). Neither output removes the identifiers of erased
users (see [user-erasure.md](user-erasure.md#logs)). The catalogue `/logs/**` endpoint (ADMIN) lists and downloads the files under `/app/logs` and changes log
levels at runtime.

### Log directory

Mount `/app/logs` as a host directory or a named volume. The container runs as UID/GID `10001`.

Host directory: create it owned by `10001` before the first start. Docker doesn't change the owner of
bind-mounted directories. On SELinux hosts, append `:Z` to the mount.

```bash
sudo mkdir -p /srv/observatory/logs && sudo chown 10001:10001 /srv/observatory/logs
```

```yaml
services:
  observatory:
    volumes:
      - /srv/observatory/logs:/app/logs
```

Named volume: Docker initialises an empty volume with the image's ownership. A non-empty volume
created by an image with a different UID needs a one-time
`chown -R 10001:10001` on its contents.

### Retention

| Log | Rotation | Retention |
|---|---|---|
| `observatory.log` | At startup, monthly, or at 20 MB, into `yyyy-MM/observatory-*.log.gz` | Archives older than 180 days or beyond 2 GB in total are deleted (oldest first) |
| Tomcat access log (optional) | Daily | `max-days` (30 below) |
| stdout | Docker logging driver | Unbounded with the default `json-file` driver. Set a limit (below) |

```yaml
services:
  observatory:
    logging:
      driver: json-file
      options:
        max-size: 50m
        max-file: "5"
```

The same options can be set host-wide in `/etc/docker/daemon.json` (`log-driver`, `log-opts`).

### Access log (optional)

Disabled by default. To enable it on an instance, set:

```yaml
services:
  observatory:
    environment:
      SERVER_TOMCAT_ACCESSLOG_ENABLED: "true"
      SERVER_TOMCAT_ACCESSLOG_DIRECTORY: /app/logs/access
      SERVER_TOMCAT_ACCESSLOG_PREFIX: access
      SERVER_TOMCAT_ACCESSLOG_PATTERN: "%{yyyy-MM-dd'T'HH:mm:ss.SSSZ}t %a %{X-Forwarded-For}i \"%m %U %H\" %s %b %{ms}T"
      SERVER_TOMCAT_ACCESSLOG_MAX_DAYS: "30"
```

One line per request: time, peer address (`%a`, the reverse proxy), the `X-Forwarded-For` header
(client chain, client-supplied), method, path without query string, protocol, status, bytes and
duration in ms. It contains full client IPs (see [user-erasure.md](user-erasure.md#logs)).

Read it with `docker exec <container> tail -f /app/logs/access/access.$(date +%F).log`, from the host
directory, or through `/logs/**`. `docker logs` shows stdout only.

### External collection

To centralise logs, ship the container's stdout with the host's collector (for example Grafana
Alloy/Loki, Filebeat/Elasticsearch or Graylog). stdout carries the same lines as the file and
no ANSI colour codes. Stack traces span several lines: configure a multiline rule that starts a new
entry on the leading ISO-8601 timestamp. If the access log is enabled, the collector can tail
`logs/access/*` from the host directory. The files under `/app/logs` remain for the `/logs`
endpoint and as a local fallback.

## Database migrations

- Registry: Flyway migrations from `registry-starter-service` run at startup. Registry entity
  tables are **validated** (`hbm2ddl.auto=validate`), so they must already exist, for example from a
  restored database. The registry's Flyway migrations only create the Spring Batch tables and the
  `tablefunc` extension and adjust existing sequences; they don't create the entity tables. On an empty
  database, start once with `registry.jpa.properties.hibernate.hbm2ddl.auto=update` (as a command-line
  argument or in `SPRING_APPLICATION_JSON`), then return to `validate`.
- Permissions, commenting, datasets and erasure: Hibernate `update` creates and alters their tables
  and schemas.

## Post-deployment verification

```bash
curl -s http://<host>:8280/api/actuator/health          # status (details only for ADMIN sessions)
curl -s http://<host>:8280/api/v3/api-docs | head -c 200
```

Then log in through the frontend and check that the WebSocket connects (`/api/websocket`).

## Rollback and recovery

Redeploy the previous image tag (`<major.minor>` tags make this easier). Hibernate `update`
changes on the permissions, commenting, datasets and erasure schemas aren't reversible. Restore database
backups if needed. Elasticsearch is rebuilt from PostgreSQL at startup by the registry.
