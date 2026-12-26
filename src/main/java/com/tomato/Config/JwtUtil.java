package com.tomato.Config;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.SecretKey;
import java.util.Date;

@Component
public class JwtUtil {
	@Value("${jwt.secret}")
	private String secret;

	@Value("${app.jwtExpirationMs:86400000}")
	private long expirationMs;

	private SecretKey key() {
		return Keys.hmacShaKeyFor(secret.getBytes());
	}

	public String generate(String email, String role) {
		return Jwts.builder().subject(email).claim("role", role).setIssuedAt(new Date())
				.setExpiration(new Date(System.currentTimeMillis() + expirationMs)).signWith(key()).compact();
	}
	
	public String generate(String email, String role, Long profileId) {
		return Jwts.builder().subject(email).claim("role", role).claim("profileId", profileId)
				.setIssuedAt(new Date())
				.setExpiration(new Date(System.currentTimeMillis() + expirationMs)).signWith(key()).compact();
	}

	public Claims parse(String t) {
		return Jwts.parser().verifyWith(key()).build().parseSignedClaims(t).getPayload();
	}

	public String getEmail(String t) {
		return parse(t).getSubject();
	}

	public String getRole(String t) {
		return parse(t).get("role", String.class);
	}

	public boolean valid(String t) {
		try {
			parse(t);
			return true;
		} catch (Exception e) {
			return false;
		}
	}
}