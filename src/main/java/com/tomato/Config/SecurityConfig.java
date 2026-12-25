package com.tomato.Config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {
	@Autowired
	JwtFilter jwtFilter;

	@Bean
	public PasswordEncoder encoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	public SecurityFilterChain filter(HttpSecurity http) throws Exception {
		http.csrf(c -> c.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))				.exceptionHandling(e -> e
				.authenticationEntryPoint((req, res, ex) -> {
					res.setStatus(401);
					res.setContentType("application/json");
					res.getWriter().write("{\"error\":\"Unauthorized\"}");
				})
				.accessDeniedHandler((req, res, ex) -> {
					res.setStatus(403);
					res.setContentType("application/json");
					res.getWriter().write("{\"error\":\"Forbidden\"}");
				}))
				.authorizeHttpRequests(a -> a.requestMatchers("/api/auth/**", "/api/eval/**", "/api/payments/webhook",
						"/api/support/ask", "/docs/**", "/v3/api-docs/**", "/swagger-ui/**", "/api/riders/*/offers",
						"/api/orders/*/track").permitAll().anyRequest().authenticated())
				.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}
}