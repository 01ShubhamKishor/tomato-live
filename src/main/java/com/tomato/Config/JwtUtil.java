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

	private SecretKey key() {
		return Keys.hmacShaKeyFor(secret.getBytes());
	}

	public String generate(String email, String role) {
		return Jwts.builder().subject(email).claim("role", role).setIssuedAt(new Date())
				.setExpiration(new Date(System.currentTimeMillis() + 86400000)).signWith(key()).compact();
	}

	public String getEmail(String t) {
		return Jwts.parser().verifyWith(key()).build().parseSignedClaims(t).getPayload().getSubject();
	}

	public String getRole(String t) {
		return (String) Jwts.parser().verifyWith(key()).build().parseSignedClaims(t).getPayload().get("role");
	}

	public boolean valid(String t) {
		try {
			Jwts.parser().verifyWith(key()).build().parseSignedClaims(t);
			return true;
		} catch (Exception e) {
			return false;
		}
	}
}