package com.tomato.Config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.ExceptionHandlingConfigurer;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfig {

	@Autowired
	JwtFilter jwtFilter;

	@Bean
	public PasswordEncoder encoder() {
		PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
		return passwordEncoder;
	}

	@Bean
	public SecurityFilterChain filter(HttpSecurity http) throws Exception {

		// No CSRF and no session, every request carries its own JWT token
		http.csrf(AbstractHttpConfigurer::disable);

		http.sessionManagement(new Customizer<SessionManagementConfigurer<HttpSecurity>>() {
			public void customize(SessionManagementConfigurer<HttpSecurity> session) {
				session.sessionCreationPolicy(SessionCreationPolicy.STATELESS);
			}
		});

		// Same error format everywhere: {"error": "message"}
		http.exceptionHandling(new Customizer<ExceptionHandlingConfigurer<HttpSecurity>>() {
			public void customize(ExceptionHandlingConfigurer<HttpSecurity> exception) {

				exception.authenticationEntryPoint(new AuthenticationEntryPoint() {
					public void commence(HttpServletRequest req, HttpServletResponse res,
							AuthenticationException authException) throws IOException, ServletException {
						res.setStatus(401);
						res.setContentType("application/json");
						res.getWriter().write("{\"error\":\"Unauthorized\"}");
					}
				});

				exception.accessDeniedHandler(new AccessDeniedHandler() {
					public void handle(HttpServletRequest req, HttpServletResponse res,
							org.springframework.security.access.AccessDeniedException accessDeniedException)
							throws IOException, ServletException {
						res.setStatus(403);
						res.setContentType("application/json");
						res.getWriter().write("{\"error\":\"Forbidden\"}");
					}
				});
			}
		});

		// These URLs are open, everything else needs a token
		http.authorizeHttpRequests(
				new Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>() {
					public void customize(
							AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
						auth.requestMatchers("/api/auth/**", "/api/eval/**", "/api/payments/webhook", "/docs/**",
								"/v3/api-docs/**", "/swagger-ui/**", "/api/orders/*/track").permitAll();
						auth.anyRequest().authenticated();
					}
				});

		http.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

		SecurityFilterChain chain = http.build();
		return chain;
	}
}