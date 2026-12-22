package com.tomato.Controller;

import com.tomato.Config.JwtUtil;
import com.tomato.model.User;
import com.tomato.Repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
	@Autowired
	UserRepository userRepo;
	@Autowired
	JwtUtil jwtUtil;
	@Autowired
	PasswordEncoder encoder;

	@PostMapping("/register")
	public Map<String, Object> register(@RequestBody User u) {
		if (u.getEmail() == null || u.getPassword() == null)
			throw new RuntimeException("email and password required");
		u.setPassword(encoder.encode(u.getPassword()));
		if (u.getRole() == null)
			u.setRole("CUSTOMER");
		User s = userRepo.save(u);
		return Map.of("id", s.getId(), "token", jwtUtil.generate(s.getEmail(), s.getRole()), "role", s.getRole());
	}

	@PostMapping("/login")
	public Map<String, Object> login(@RequestBody User u) {
		User db = userRepo.findByEmail(u.getEmail()).orElseThrow(() -> new RuntimeException("User not found"));
		if (!encoder.matches(u.getPassword(), db.getPassword()))
			throw new RuntimeException("Wrong password");
		return Map.of("id", db.getId(), "token", jwtUtil.generate(db.getEmail(), db.getRole()), "role", db.getRole());
	}
}
