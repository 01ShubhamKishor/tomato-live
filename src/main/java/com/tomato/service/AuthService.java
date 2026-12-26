package com.tomato.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato.Config.JwtUtil;
import com.tomato.DTO.LoginRequest;
import com.tomato.DTO.RegisterRequest;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.Role;
import com.tomato.model.User;

@Service
public class AuthService {

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private JwtUtil jwtUtil;

	@Autowired
	private PasswordEncoder encoder;

	@Autowired
	private RiderProfileRepository riderRepo;

	@Autowired
	private RestaurantRepository restaurantRepo;

	@Autowired
	private CustomerProfileRepository customerRepo;

	@Transactional
	public Map<String, Object> register(RegisterRequest req) {

		if (req.getEmail() != null) {
			req.setEmail(req.getEmail().trim().toLowerCase());
		}

		if (req.getEmail() == null || req.getEmail().isBlank() || req.getPassword() == null || req.getRole() == null) {
			throw new ApiException("Email, password, and role are required", HttpStatus.BAD_REQUEST);
		}
		if (req.getPassword().length() < 6) {
			throw new ApiException("Password must be at least 6 characters long", HttpStatus.BAD_REQUEST);
		}
		if (req.getRole() == Role.ADMIN) {
			throw new ApiException("ADMIN cannot be registered publicly", HttpStatus.FORBIDDEN);
		}

		Optional<User> existingUser = userRepo.findByEmail(req.getEmail());
		if (existingUser.isPresent()) {
			throw new ApiException("User already exists with this email", HttpStatus.CONFLICT);
		}

		validateFieldsByRole(req);

		// Save the user first
		User user = new User();
		user.setEmail(req.getEmail());
		user.setPassword(encoder.encode(req.getPassword()));
		user.setRole(req.getRole());
		User savedUser = userRepo.save(user);

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("id", savedUser.getId());
		response.put("email", savedUser.getEmail());
		response.put("role", savedUser.getRole().name());

		// This will hold the id of the profile created below
		Long profileId = null;

		if (req.getRole() == Role.RIDER) {
			RiderProfile riderProfile = new RiderProfile();
			riderProfile.setUserId(savedUser.getId());
			riderProfile.setLat(null);
			riderProfile.setLng(null);
			riderProfile.setLastPing(null);
			riderRepo.save(riderProfile);

			profileId = riderProfile.getId();
			response.put("capacity", riderProfile.getCapacity());
			response.put("riderProfileId", riderProfile.getId());

		} else if (req.getRole() == Role.RESTAURANT) {
			Restaurant restaurant = new Restaurant();
			restaurant.setUserId(savedUser.getId());
			if (req.getName() != null) {
				restaurant.setName(req.getName());
			} else {
				restaurant.setName("Restaurant-" + savedUser.getId());
			}
			restaurant.setAddress(req.getAddress());
			restaurant.setLat(req.getLat());
			restaurant.setLng(req.getLng());
			restaurantRepo.save(restaurant);

			profileId = restaurant.getId();
			response.put("restaurantId", restaurant.getId());

		} else if (req.getRole() == Role.CUSTOMER) {
			CustomerProfile customerProfile = new CustomerProfile();
			customerProfile.setUserId(savedUser.getId());
			customerProfile.setName(req.getName());
			customerProfile.setAddress(req.getAddress());
			customerProfile.setLat(req.getLat());
			customerProfile.setLng(req.getLng());
			customerRepo.save(customerProfile);

			profileId = customerProfile.getId();
			response.put("customerProfileId", customerProfile.getId());
		}

		// Put the profile id inside the token
		String token = jwtUtil.generate(savedUser.getEmail(), savedUser.getRole().name(), profileId);
		response.put("token", token);

		return response;
	}

	private void validateFieldsByRole(RegisterRequest req) {
		Role role = req.getRole();

		if (role == Role.CUSTOMER || role == Role.RESTAURANT) {
			if (req.getLat() == null || req.getLng() == null) {
				throw new ApiException("Latitude (lat) and Longitude (lng) are required for " + role.name(),
						HttpStatus.BAD_REQUEST);
			}
			if (req.getLat() == 0.0 || req.getLng() == 0.0) {
				throw new ApiException("Invalid coordinates: 'lat' and 'lng' cannot be 0", HttpStatus.BAD_REQUEST);
			}
			if (req.getLat() < -90 || req.getLat() > 90 || req.getLng() < -180 || req.getLng() > 180) {
				throw new ApiException("Invalid coordinates: lat must be -90 to 90 and lng -180 to 180",
						HttpStatus.BAD_REQUEST);
			}
		}

		if (role == Role.RIDER) {
			if (req.getAddress() != null || req.getLat() != null || req.getLng() != null) {
				throw new ApiException(
						"Fields 'address', 'lat', and 'lng' are not applicable during RIDER registration",
						HttpStatus.BAD_REQUEST);
			}
		}
	}

	public Map<String, Object> login(LoginRequest req) {

		if (req.getEmail() != null) {
			req.setEmail(req.getEmail().trim().toLowerCase());
		}

		if (req.getEmail() == null || req.getPassword() == null) {
			throw new ApiException("Email and password are required", HttpStatus.BAD_REQUEST);
		}

		Optional<User> foundUser = userRepo.findByEmail(req.getEmail());
		if (foundUser.isPresent() == false) {
			throw new ApiException("Invalid credentials", HttpStatus.UNAUTHORIZED);
		}
		User dbUser = foundUser.get();

		boolean passwordMatches = encoder.matches(req.getPassword(), dbUser.getPassword());
		if (passwordMatches == false) {
			throw new ApiException("Invalid credentials", HttpStatus.UNAUTHORIZED);
		}

		// Find the profile id of this user based on his role
		Long profileId = null;

		if (dbUser.getRole() == Role.RIDER) {
			Optional<RiderProfile> foundProfile = riderRepo.findByUserId(dbUser.getId());
			if (foundProfile.isPresent()) {
				profileId = foundProfile.get().getId();
			}
		} else if (dbUser.getRole() == Role.RESTAURANT) {
			Optional<Restaurant> foundProfile = restaurantRepo.findByUserId(dbUser.getId());
			if (foundProfile.isPresent()) {
				profileId = foundProfile.get().getId();
			}
		} else if (dbUser.getRole() == Role.CUSTOMER) {
			Optional<CustomerProfile> foundProfile = customerRepo.findByUserId(dbUser.getId());
			if (foundProfile.isPresent()) {
				profileId = foundProfile.get().getId();
			}
		}

		// Put the profile id inside the token
		String token = jwtUtil.generate(dbUser.getEmail(), dbUser.getRole().name(), profileId);

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("id", dbUser.getId());
		response.put("token", token);
		response.put("role", dbUser.getRole().name());
		response.put("email", dbUser.getEmail());
		return response;
	}
}