package com.tomato.Config;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.tomato.Repository.UserRepository;
import com.tomato.model.Role;
import com.tomato.model.User;

@Component
public class AdminSeeder implements CommandLineRunner {

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private PasswordEncoder encoder;

	@Value("${admin.email:admin@tomato.com}")
	private String adminEmail;

	@Value("${admin.password:admin123}")
	private String adminPassword;

	// Runs once when app starts, creates admin user if not present
	public void run(String... args) throws Exception {
		Optional<User> foundAdmin = userRepo.findByEmail(adminEmail);
		if (foundAdmin.isPresent()) {
			return;
		}

		User admin = new User();
		admin.setEmail(adminEmail);
		admin.setPassword(encoder.encode(adminPassword));
		admin.setRole(Role.ADMIN);
		userRepo.save(admin);

		System.out.println("Admin user created: " + adminEmail);
	}
}