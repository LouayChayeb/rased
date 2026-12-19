package com.rased;

import static com.rased.Roles.ADMIN;
import static com.rased.Roles.ANALYST;
import static com.rased.Roles.CHANNEL;
import static com.rased.Roles.SUPERVISOR;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/**
 * Who may call what (US-26, FR-SEC-01..03). Tokens come from Keycloak locally (Microsoft Entra ID
 * on the optional Azure demo); {@link TokenAuthorities} turns their roles and scopes into
 * permissions. Lives in the root package, next to {@link CorrelationIdFilter}, because it guards
 * every module's endpoints rather than belonging to one.
 *
 * <p>Every API call needs a valid access token; this table says which role or scope each endpoint
 * needs (AC-US-26.2, matching API_SPECIFICATION.md). Anything not listed is refused, so a new
 * endpoint is closed until someone adds its rule here.
 *
 * <p>The API keeps no session and sets no cookie: each request carries its token. That is also why
 * CSRF protection is off: CSRF abuses cookies the browser sends by itself, and there are none.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    SecurityFilterChain api(HttpSecurity http, JsonMapper json) throws Exception {
        var problems = new ProblemResponses(json);
        http.authorizeHttpRequests(rules -> rules
                        // Health for Docker and load balancers; info carries no data.
                        .requestMatchers("/actuator/health/**", "/actuator/info")
                        .permitAll()
                        // Payment channels (client-credentials token of the rased-channel client, FR-SEC-03).
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments")
                        .hasRole(CHANNEL)
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments/*/decision")
                        .hasRole(CHANNEL)
                        // Analyst screens (FR-CAS).
                        .requestMatchers(
                                HttpMethod.GET, "/api/v1/payments", "/api/v1/dashboard", "/api/v1/entities/graph")
                        .hasAnyRole(ANALYST, SUPERVISOR)
                        .requestMatchers(HttpMethod.GET, "/api/v1/cases/export/labels")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/v1/cases", "/api/v1/cases/*")
                        .hasAnyRole(ANALYST, SUPERVISOR)
                        .requestMatchers(HttpMethod.POST, "/api/v1/cases/*/actions")
                        .hasAnyRole(ANALYST, SUPERVISOR)
                        // The report draft (US-21): analysts write it; both may read it.
                        .requestMatchers(HttpMethod.GET, "/api/v1/cases/*/report-draft")
                        .hasAnyRole(ANALYST, SUPERVISOR)
                        .requestMatchers(HttpMethod.PUT, "/api/v1/cases/*/report-draft")
                        .hasRole(ANALYST)
                        // The assistant (FR-AST): explanations for both, report drafts for analysts.
                        .requestMatchers(HttpMethod.POST, "/api/v1/cases/*/assistant/explain")
                        .hasAnyRole(ANALYST, SUPERVISOR)
                        .requestMatchers(HttpMethod.POST, "/api/v1/cases/*/assistant/draft-report")
                        .hasRole(ANALYST)
                        // Four-eyes approvals: supervisors only (FR-CAS-04).
                        .requestMatchers(HttpMethod.GET, "/api/v1/approvals")
                        .hasRole(SUPERVISOR)
                        .requestMatchers(HttpMethod.POST, "/api/v1/approvals/*")
                        .hasRole(SUPERVISOR)
                        // Admin screens (separation of duties: admins don't see cases).
                        .requestMatchers(HttpMethod.GET, "/api/v1/lists/versions", "/api/v1/lists/versions/*/entries")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/v1/lists/refresh")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/v1/audit/verify")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit/entries", "/api/v1/audit/event-types")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/v1/decisions/*/replay")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/v1/system/health")
                        .hasRole(ADMIN)
                        // The error page Spring forwards to; the original call was already checked.
                        .requestMatchers("/error")
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(new TokenAuthorities()))
                        .authenticationEntryPoint(problems.unauthorized())
                        .accessDeniedHandler(problems.forbidden()))
                .exceptionHandling(e ->
                        e.authenticationEntryPoint(problems.unauthorized()).accessDeniedHandler(problems.forbidden()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable());
        return http.build();
    }
}
