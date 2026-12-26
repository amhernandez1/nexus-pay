package com.nexuspay.user.security;

import com.nexuspay.common.dto.ApiError;
import com.nexuspay.common.http.InternalErrorLogger;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

import static org.springframework.security.config.Customizer.withDefaults;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    private static final String LOGIN = "/api/auth/login";

    private final ObjectMapper json;

    public SecurityConfiguration(ObjectMapper json) {
        this.json = json;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/demo", "/api/demo/info", "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/users", LOGIN).permitAll()
                        .anyRequest().authenticated())
                .csrf(withDefaults())
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
                .addFilterBefore(new LoginRequestFilter(LOGIN, json), UsernamePasswordAuthenticationFilter.class)
                .formLogin(login -> login
                        .loginPage(LOGIN)
                        .loginProcessingUrl(LOGIN)
                        .usernameParameter("email")
                        .successHandler((request, response, auth) -> response.setStatus(HttpStatus.OK.value()))
                        .failureHandler((request, response, failure) -> authenticationFailed(response, failure)))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, auth) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value())))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) -> writeError(response,
                                HttpStatus.UNAUTHORIZED, ApiError.AUTHENTICATION_REQUIRED))
                        .accessDeniedHandler((request, response, failure) -> {
                            ApiError error = failure instanceof CsrfException
                                    ? new ApiError("INVALID_CSRF", "Se requiere un token CSRF válido.")
                                    : new ApiError("ACCESS_DENIED", "Acceso denegado.");
                            writeError(response, HttpStatus.FORBIDDEN, error);
                        }));
        return http.build();
    }

    private void authenticationFailed(HttpServletResponse response, AuthenticationException failure) throws IOException {
        if (failure instanceof InternalAuthenticationServiceException) {
            InternalErrorLogger.logIncident(response, "login", failure);
            writeError(response, HttpStatus.INTERNAL_SERVER_ERROR, ApiError.INTERNAL_ERROR);
            return;
        }
        writeError(response, HttpStatus.UNAUTHORIZED, new ApiError("INVALID_CREDENTIALS", "Credenciales incorrectas."));
    }

    private void writeError(HttpServletResponse response, HttpStatus status, ApiError error) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), error);
    }
}
