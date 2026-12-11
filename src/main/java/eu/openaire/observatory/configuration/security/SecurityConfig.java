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

package eu.openaire.observatory.configuration.security;

import eu.openaire.observatory.configuration.ApplicationProperties;
import eu.openaire.observatory.domain.User;
import eu.openaire.observatory.service.SecurityService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.socket.EnableWebSocketSecurity;
import org.springframework.security.messaging.access.intercept.MessageAuthorizationContext;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Configuration
@EnableWebSocketSecurity
public class SecurityConfig {

    private static final Logger logger = LoggerFactory.getLogger(SecurityConfig.class);

    private final AuthenticationSuccessHandler authSuccessHandler;
    private final ClientRegistrationRepository clientRegistrationRepository;
    private final ApplicationProperties applicationProperties;

    public SecurityConfig(AuthenticationSuccessHandler authSuccessHandler,
                          ClientRegistrationRepository clientRegistrationRepository,
                          ApplicationProperties applicationProperties) {
        this.authSuccessHandler = authSuccessHandler;
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.applicationProperties = applicationProperties;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http

                .authorizeHttpRequests((authorize) -> authorize
                        .requestMatchers(HttpMethod.GET, "/forms/**").permitAll()
                        .requestMatchers(
                                "/logs/**",
                                "/forms/**",
                                "/dump/",
                                "/restore/",
                                "/resources/**",
                                "/resourceType/**",
                                "/search/**",
                                "/items/**",
                                "/version/**",
                                "/schemaService/**",
                                "/resourcesync/**").hasAuthority("ADMIN")
                        .requestMatchers("/websocket", "/websocket/**", "/request/**").authenticated()
                        .anyRequest().permitAll()
                )
                .exceptionHandling(exceptions -> exceptions
                        // The first entry point is also the fallback for requests that no matcher covers.
                        .defaultAuthenticationEntryPointFor(new LoginUrlAuthenticationEntryPoint("/login"), request -> false)
                        // SockJS reads a redirect to the login page as a usable endpoint and tries every transport.
                        .defaultAuthenticationEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                PathPatternRequestMatcher.withDefaults().matcher("/websocket/**"))
                )
                .oauth2Login(oauth2login -> oauth2login
                        .successHandler(authSuccessHandler)
                )
                .logout(logout -> logout
                        .logoutRequestMatcher(new OrRequestMatcher(
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/logout"),
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/logout")
                        ))
                        .logoutSuccessHandler(oidcLogoutSuccessHandler())
                        .deleteCookies()
                        .clearAuthentication(true)
                        .invalidateHttpSession(true)
                )
                .cors(AbstractHttpConfigurer::disable)
                .csrf(csrf -> {
                            HttpSessionCsrfTokenRepository repository = new HttpSessionCsrfTokenRepository();
                            repository.setHeaderName("X-XSRF-TOKEN"); // Use X-XSRF-TOKEN instead of X-CSRF-TOKEN
                            csrf
                                    .csrfTokenRepository(repository)
                                    .csrfTokenRequestHandler(new XorCsrfTokenRequestAttributeHandler());
                        }
                )
                .addFilterAfter(csrfCookieFilter(), org.springframework.security.web.csrf.CsrfFilter.class);

        return http.build();
    }

    private OncePerRequestFilter csrfCookieFilter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {

                CsrfToken token = (CsrfToken) request.getAttribute("_csrf");
                if (token != null) {
                    Cookie cookie = new Cookie("XSRF-TOKEN", token.getToken());
                    cookie.setPath("/");
                    cookie.setHttpOnly(false);
                    cookie.setSecure(request.isSecure());
                    response.addCookie(cookie);
                }
                chain.doFilter(request, response);
            }
        };
    }

    private LogoutSuccessHandler oidcLogoutSuccessHandler() {
        OidcClientInitiatedLogoutSuccessHandler oidcLogoutSuccessHandler =
                new OidcClientInitiatedLogoutSuccessHandler(
                        this.clientRegistrationRepository);

        oidcLogoutSuccessHandler.setPostLogoutRedirectUri(applicationProperties.getLogoutRedirect());

        return oidcLogoutSuccessHandler;
    }

    /**
     * Authorizes STOMP frames. Every frame needs an authenticated session, a subscription to a user's inbox topics
     * is limited to that user, a subscription to a survey answer's topics needs read access to the answer, and any
     * other destination is denied. Frames sent to {@code /app/**} are authorized per resource by their handlers.
     */
    @Bean
    AuthorizationManager<Message<?>> messageAuthorizationManager(MessageMatcherDelegatingAuthorizationManager.Builder messages,
                                                                 @Lazy SecurityService securityService) {
        messages
                // These frames carry no destination, so they must be matched before nullDestMatcher.
                .simpTypeMatchers(SimpMessageType.DISCONNECT, SimpMessageType.UNSUBSCRIBE, SimpMessageType.HEARTBEAT).permitAll()
                .nullDestMatcher().authenticated()
                .simpSubscribeDestMatchers("/topic/messages/inbox/**/{email}").access(ownInbox())
                .simpSubscribeDestMatchers(
                        "/topic/edit/{type}/{id}",
                        "/topic/active-users/{type}/{id}",
                        "/topic/comments/survey_answer/{id}",
                        "/topic/comments/survey_answer/{id}/**",
                        // Error replies sent only to the session that caused them.
                        "/user/topic/edit/{type}/{id}",
                        "/user/topic/comments/survey_answer/{id}/delete").access(canReadSurveyAnswer(securityService))
                .simpDestMatchers("/app/**").authenticated()
                .anyMessage().denyAll();
        return messages.build();
    }

    private static AuthorizationManager<MessageAuthorizationContext<?>> ownInbox() {
        return (authentication, context) -> {
            Authentication auth = authentication.get();
            if (!isLoggedIn(auth)) {
                return new AuthorizationDecision(false);
            }
            String email = context.getVariables().get("email");
            return new AuthorizationDecision(email != null && User.getId(auth).equalsIgnoreCase(email));
        };
    }

    private static AuthorizationManager<MessageAuthorizationContext<?>> canReadSurveyAnswer(SecurityService securityService) {
        return (authentication, context) -> {
            Authentication auth = authentication.get();
            String id = context.getVariables().get("id");
            return new AuthorizationDecision(isLoggedIn(auth) && id != null && securityService.canRead(auth, id));
        };
    }

    private static boolean isLoggedIn(Authentication auth) {
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }

    @Bean
    public GrantedAuthoritiesMapper userAuthoritiesMapper() {
        return (authorities) -> {
            Set<GrantedAuthority> mappedAuthorities = new HashSet<>();

            authorities.forEach(authority -> {
                if (OidcUserAuthority.class.isInstance(authority)) {
                    OidcUserAuthority oidcUserAuthority = (OidcUserAuthority) authority;

                    OidcIdToken idToken = oidcUserAuthority.getIdToken();
                    OidcUserInfo userInfo = oidcUserAuthority.getUserInfo();

                    if (idToken != null && applicationProperties.getAdmins().contains(idToken.getClaims().get("email"))) {
                        mappedAuthorities.add(new SimpleGrantedAuthority("ADMIN"));
                    } else if (userInfo != null && applicationProperties.getAdmins().contains(userInfo.getEmail())) {
                        mappedAuthorities.add(new SimpleGrantedAuthority("ADMIN"));
                    } else {
                        if (((OidcUserAuthority) authority).getAttributes() != null
                                && ((OidcUserAuthority) authority).getAttributes().containsKey("email")
                                && (applicationProperties.getAdmins().contains(((OidcUserAuthority) authority).getAttributes().get("email")))) {
                            mappedAuthorities.add(new SimpleGrantedAuthority("ADMIN"));
                        }
                    }

                    // Map the claims found in idToken and/or userInfo
                    // to one or more GrantedAuthority's and add it to mappedAuthorities

                } else if (OAuth2UserAuthority.class.isInstance(authority)) {
                    OAuth2UserAuthority oauth2UserAuthority = (OAuth2UserAuthority) authority;

                    Map<String, Object> userAttributes = oauth2UserAuthority.getAttributes();

                    if (userAttributes != null && applicationProperties.getAdmins().contains(userAttributes.get("email"))) {
                        mappedAuthorities.add(new SimpleGrantedAuthority("ADMIN"));
                    }
                    // Map the attributes found in userAttributes
                    // to one or more GrantedAuthority's and add it to mappedAuthorities

                }
            });

            return mappedAuthorities;
        };
    }
}
