package com.tomato.Config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
public class JwtFilter extends OncePerRequestFilter {

	@Autowired
	JwtUtil jwtUtil;

	protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
			throws ServletException, IOException {

		// Read the Authorization header sent by the client
		String header = req.getHeader("Authorization");

		if (header != null && header.startsWith("Bearer ")) {

			// Remove the "Bearer " prefix to get the actual token
			String token = header.substring(7);

			try {
				// Verify the token signature and read its claims
				Claims claims = jwtUtil.parse(token);

				String email = claims.getSubject();
				String role = claims.get("role", String.class);
				Long profileId = claims.get("profileId", Long.class);

				if (role != null) {
					// Spring Security expects authorities in the form ROLE_CUSTOMER, ROLE_RIDER, etc.
					List<SimpleGrantedAuthority> authorities = new ArrayList<SimpleGrantedAuthority>();
					authorities.add(new SimpleGrantedAuthority("ROLE_" + role));

					UsernamePasswordAuthenticationToken auth =
							new UsernamePasswordAuthenticationToken(email, null, authorities);

					// Keep the profile id from the token so services do not need a database lookup
					auth.setDetails(profileId);

					SecurityContextHolder.getContext().setAuthentication(auth);
				}
			} catch (Exception e) {
				// Invalid or expired token, the request continues as unauthenticated
			}
		}

		chain.doFilter(req, res);
	}
}