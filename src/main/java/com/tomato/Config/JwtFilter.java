package com.tomato.Config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;

@Component
public class JwtFilter extends OncePerRequestFilter {
	@Autowired
	JwtUtil jwtUtil;

	protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
			throws ServletException, IOException {
		String h = req.getHeader("Authorization");
		if (h != null && h.startsWith("Bearer ")) {
			String t = h.substring(7);
			try {
				var claims = jwtUtil.parse(t);
				String role = claims.get("role", String.class);
				if (role != null) {
					var auth = new UsernamePasswordAuthenticationToken(claims.getSubject(), null,
							List.of(new SimpleGrantedAuthority("ROLE_" + role)));
					SecurityContextHolder.getContext().setAuthentication(auth);
				}
			} catch (Exception ignored) {
			}
		}
		chain.doFilter(req, res);
	}
}