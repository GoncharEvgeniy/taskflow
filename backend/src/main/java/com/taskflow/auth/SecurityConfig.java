package com.taskflow.auth;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Every call needs a valid access token from the login server, except the few addresses listed here. */
@Configuration
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@OpenAPIDefinition(security = @SecurityRequirement(name = "bearerAuth"))
public class SecurityConfig {

    @Bean
    SecurityFilterChain api(
            HttpSecurity http, @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionHandlers) {
        AuthenticationEntryPoint refuse = refuseWithProblem(exceptionHandlers);
        return http.authorizeHttpRequests(requests -> requests
                        // Otherwise a request that Spring rejects, such as "//projects", gets 401 instead of 400.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(refuse)
                        .withObjectPostProcessor(sendFailuresTo(refuse)))
                // The API uses no cookies, so there is no session to keep and nothing for CSRF to abuse.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(CsrfConfigurer::disable)
                .build();
    }

    /**
     * Refuses a token that names no user, such as those of Keycloak's own client "admin-cli". Otherwise, everyone with
     * such a token would count as the same user. Spring Boot adds this to its checks of issuer, audience and expiry.
     */
    @Bean
    OAuth2TokenValidator<Jwt> tokenNamesUser() {
        return new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText);
    }

    /** Lets ApiExceptionHandler write the body, so that these errors look like all others. */
    private static AuthenticationEntryPoint refuseWithProblem(HandlerExceptionResolver exceptionHandlers) {
        return (request, response, ex) -> {
            // A token that could not be checked is a server error, so the caller is not asked for another one.
            if (!(ex instanceof AuthenticationServiceException)) {
                response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge(ex));
            }
            exceptionHandlers.resolveException(request, response, null, ex);
        };
    }

    /** Written here, because Spring's own version adds the backend's internal address. */
    private static String challenge(AuthenticationException ex) {
        return ex instanceof OAuth2AuthenticationException invalidToken
                ? "Bearer error=\"" + invalidToken.getError().getErrorCode() + "\""
                : "Bearer";
    }

    /** By default, the filter throws the error for a token that could not be checked past ApiExceptionHandler. */
    private static ObjectPostProcessor<BearerTokenAuthenticationFilter> sendFailuresTo(
            AuthenticationEntryPoint entryPoint) {
        return new ObjectPostProcessor<>() {
            @Override
            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                filter.setAuthenticationFailureHandler(entryPoint::commence);
                return filter;
            }
        };
    }
}
