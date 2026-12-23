package com.tomato.Controller;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.Config.JwtUtil;
import com.tomato.DTO.LoginRequest;
import com.tomato.DTO.RegisterRequest;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.Role;
import com.tomato.model.User;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
	@Autowired UserRepository userRepo;
	@Autowired JwtUtil jwtUtil;
	@Autowired PasswordEncoder encoder;
	@Autowired RiderProfileRepository riderRepo;
	@Autowired RestaurantRepository restaurantRepo;
	@Autowired CustomerProfileRepository customerRepo;

	@PostMapping("/register")
	public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
		
		if (req.getEmail() == null || req.getPassword() == null || req.getRole() == null) {
			return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
		}
		if (req.getPassword().length() < 6) {
			return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
		}
		
		if (userRepo.findByEmail(req.getEmail()).isPresent()) {
			return ResponseEntity.status(409).body(Map.of("error", "User already exists"));
		}

		User u = new User();
		u.setEmail(req.getEmail());
		u.setPassword(encoder.encode(req.getPassword())); 
		u.setRole(req.getRole()); 
		User s = userRepo.save(u);

		Map<String,Object> res = new HashMap<>();
		res.put("id", s.getId());
		res.put("email", s.getEmail());
		res.put("role", s.getRole().name());

		
		if (req.getRole() == Role.RIDER) {
			RiderProfile rp = new RiderProfile();
			rp.setUserId(s.getId());
			rp.setCapacity(req.getCapacity() != null ? req.getCapacity() : 2);
			rp.setLat(null); // Register wali location ignore
			rp.setLng(null);
			rp.setLastPing(null); // Jab tak location API nahi aayegi, OFFLINE
			riderRepo.save(rp);
			res.put("capacity", rp.getCapacity());
			res.put("riderProfileId", rp.getId());
		} else if (req.getRole() == Role.RESTAURANT) {
			Restaurant rest = new Restaurant();
			rest.setUserId(s.getId());
			rest.setName(req.getName() != null ? req.getName() : "Restaurant-"+s.getId());
			rest.setAddress(req.getAddress());
			rest.setLat(req.getLat());
			rest.setLng(req.getLng());
			restaurantRepo.save(rest);
			res.put("restaurantId", rest.getId());
		} else if (req.getRole() == Role.CUSTOMER) {
			CustomerProfile cp = new CustomerProfile();
			cp.setUserId(s.getId());
			cp.setName(req.getName());
			cp.setAddress(req.getAddress());
			cp.setLat(req.getLat());
			cp.setLng(req.getLng());
			customerRepo.save(cp);
			res.put("customerProfileId", cp.getId());
		}
		

		res.put("token", jwtUtil.generate(s.getEmail(), s.getRole().name()));
		return ResponseEntity.status(201).body(res);
	}

	@PostMapping("/login")
	public ResponseEntity<?> login(@RequestBody LoginRequest req) {
	    if (req.getEmail() == null || req.getPassword() == null) {
	        return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
	    }
	    var opt = userRepo.findByEmail(req.getEmail());
	    if (opt.isEmpty() || !encoder.matches(req.getPassword(), opt.get().getPassword())) {
	        return ResponseEntity.status(401).body(Map.of("error", "Invalid credentials"));
	    }
	    User db = opt.get();
	    return ResponseEntity.ok(Map.of("id", db.getId(), "token", jwtUtil.generate(db.getEmail(), db.getRole().name()), "role", db.getRole().name(), "email", db.getEmail()));
	}
}