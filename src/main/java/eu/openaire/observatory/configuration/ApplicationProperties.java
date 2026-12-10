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

package eu.openaire.observatory.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

@ConfigurationProperties(prefix = "observatory")
public class ApplicationProperties {

    private Set<Object> admins = new HashSet<>();

    /**
     * Public root URL of the frontend, used to build links in outgoing emails. When blank, the
     * origin of {@link #loginRedirect} is used.
     */
    private String baseUrl;

    /**
     * Frontend page users land on after login. May carry a path, so it is not a base for links.
     */
    private String loginRedirect;

    private String logoutRedirect;

    /**
     * Origins allowed to make credentialed cross-origin requests. Requests from other origins get
     * no CORS headers.
     */
    private Set<String> corsAllowedOrigins = new HashSet<>();

    /**
     * How long an invitation stays valid after creation.
     */
    private Duration invitationTtl = Duration.ofDays(7);

    /**
     * Base64-encoded 256-bit key that encrypts invitation tokens. Generate with
     * {@code openssl rand -base64 32}. Changing it invalidates every outstanding invitation.
     */
    private String invitationKey;

    /**
     * HMAC key for pseudonymizing user identifiers: the subject reference written to the purge
     * report line, and any user email pseudonymized in general application logs.
     *
     * <p>Losing or changing this key makes every past erasure reference and logged pseudonym
     * unmatchable, so it must be backed up with the same care as the records and log lines it
     * indexes.
     */
    private String hmacSecret;

    /**
     * Cron expression for the daily survey lifecycle email notification scheduler
     * (survey start, end, deadline approaching). Set to '-' to disable.
     * Example: 0 0 10 * * * (daily at 10:00)
     */
    private String surveySchedulerCron;

    public Set<Object> getAdmins() {
        return admins;
    }

    public void setAdmins(Set<Object> admins) {
        this.admins = admins;
    }

    /**
     * Returns the frontend root URL without a trailing slash, or {@code null} when neither
     * {@code base-url} nor an absolute {@code login-redirect} is configured.
     */
    public String getBaseUrl() {
        if (StringUtils.hasText(baseUrl)) {
            return StringUtils.trimTrailingCharacter(baseUrl.trim(), '/');
        }
        return originOf(loginRedirect);
    }

    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }

    /**
     * Builds an absolute link to a frontend page.
     *
     * @param path the page path, starting with {@code /}
     * @throws IllegalStateException when no frontend root URL is configured
     */
    public String frontendUrl(String path) {
        String base = getBaseUrl();
        if (base == null) {
            throw new IllegalStateException("Cannot build a frontend link: set observatory.base-url");
        }
        return base + path;
    }

    private static String originOf(String url) {
        if (!StringUtils.hasText(url)) return null;
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || uri.getAuthority() == null) return null;
            return uri.getScheme() + "://" + uri.getAuthority();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public String getLoginRedirect() { return loginRedirect; }

    public void setLoginRedirect(String loginRedirect) {
        this.loginRedirect = loginRedirect;
    }

    public String getLogoutRedirect() {
        return logoutRedirect;
    }

    public void setLogoutRedirect(String logoutRedirect) {
        this.logoutRedirect = logoutRedirect;
    }

    public Set<String> getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(Set<String> corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public Duration getInvitationTtl() {
        return invitationTtl;
    }

    public void setInvitationTtl(Duration invitationTtl) {
        this.invitationTtl = invitationTtl;
    }

    public String getInvitationKey() {
        return invitationKey;
    }

    public void setInvitationKey(String invitationKey) {
        this.invitationKey = invitationKey;
    }

    public String getHmacSecret() {
        return hmacSecret;
    }

    public void setHmacSecret(String hmacSecret) {
        this.hmacSecret = hmacSecret;
    }

    public String getSurveySchedulerCron() {
        return surveySchedulerCron;
    }

    public void setSurveySchedulerCron(String surveySchedulerCron) {
        this.surveySchedulerCron = surveySchedulerCron;
    }
}
