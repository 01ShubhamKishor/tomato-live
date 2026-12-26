package com.tomato.Controller;

import com.tomato.Config.JwtUtil;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.Role;
import com.tomato.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

	@Autowired
	UserRepository userRepo;

	@Autowired
	RiderProfileRepository riderRepo;

	@Autowired
	RestaurantRepository restaurantRepo;

	@Autowired
	CustomerProfileRepository customerRepo;

	@Autowired
	JwtUtil jwtUtil;

	@Autowired
	PasswordEncoder encoder;

	@Autowired
	StringRedisTemplate redis;

	@Value("${eval.enabled}")
	boolean enabled;

	@PostMapping("/actors")
	public Map<String, Object> actors(@RequestBody Map<String, Object> body) {

		Map<String, Object> response = new HashMap<String, Object>();

		if (enabled == false) {
			response.put("error", "eval disabled");
			return response;
		}

		// Read how many actors the test wants, default is 0
		int riders = 0;
		if (body.get("riders") != null) {
			Number ridersNumber = (Number) body.get("riders");
			riders = ridersNumber.intValue();
		}

		int restaurants = 0;
		if (body.get("restaurants") != null) {
			Number restaurantsNumber = (Number) body.get("restaurants");
			restaurants = restaurantsNumber.intValue();
		}

		int customers = 0;
		if (body.get("customers") != null) {
			Number customersNumber = (Number) body.get("customers");
			customers = customersNumber.intValue();
		}

		// Rider capacity, default is 2
		int capacity = 2;
		if (body.get("rider_capacity") != null) {
			Number capacityNumber = (Number) body.get("rider_capacity");
			capacity = capacityNumber.intValue();
		}

		// Location near which all actors are created, default is Bangalore side
		double lat = 13.0;
		double lng = 77.0;
		if (body.get("near") != null) {
			Map<String, Object> near = (Map<String, Object>) body.get("near");
			lat = Double.valueOf(near.get("lat").toString());
			lng = Double.valueOf(near.get("lng").toString());
		}

		List<Map<String, Object>> riderList = new ArrayList<Map<String, Object>>();
		List<Map<String, Object>> restaurantList = new ArrayList<Map<String, Object>>();
		List<Map<String, Object>> customerList = new ArrayList<Map<String, Object>>();

		// Create riders
		for (int i = 0; i < riders; i++) {
			User user = new User();
			user.setEmail("rider" + System.nanoTime() + i + "@t.com");
			user.setPassword(encoder.encode("pass"));
			user.setRole(Role.RIDER);
			User savedUser = userRepo.save(user);

			RiderProfile riderProfile = new RiderProfile();
			riderProfile.setUserId(savedUser.getId());
			riderProfile.setCapacity(capacity);
			riderProfile.setLat(lat + Math.random() * 0.01);
			riderProfile.setLng(lng + Math.random() * 0.01);
			riderProfile.setLastPing(Instant.now());
			riderRepo.save(riderProfile);

			// Put the rider in Redis so dispatch can find him nearby
			Point point = new Point(riderProfile.getLng(), riderProfile.getLat());
			redis.opsForGeo().add("riders:geo", point, String.valueOf(riderProfile.getId()));
			redis.opsForValue().set("rider:last_seen:" + riderProfile.getId(), Instant.now().toString());

			String token = jwtUtil.generate(savedUser.getEmail(), "RIDER", riderProfile.getId());

			Map<String, Object> riderMap = new HashMap<String, Object>();
			riderMap.put("id", riderProfile.getId());
			riderMap.put("userId", savedUser.getId());
			riderMap.put("token", token);
			riderMap.put("capacity", capacity);
			riderList.add(riderMap);
		}

		// Create restaurants
		for (int i = 0; i < restaurants; i++) {
			User user = new User();
			user.setEmail("rest" + System.nanoTime() + i + "@t.com");
			user.setPassword(encoder.encode("pass"));
			user.setRole(Role.RESTAURANT);
			User savedUser = userRepo.save(user);

			Restaurant restaurant = new Restaurant();
			restaurant.setUserId(savedUser.getId());
			restaurant.setName("Restaurant-" + savedUser.getId());
			restaurant.setLat(lat);
			restaurant.setLng(lng);
			restaurantRepo.save(restaurant);

			String token = jwtUtil.generate(savedUser.getEmail(), "RESTAURANT", restaurant.getId());

			Map<String, Object> restaurantMap = new HashMap<String, Object>();
			restaurantMap.put("id", restaurant.getId());
			restaurantMap.put("userId", savedUser.getId());
			restaurantMap.put("token", token);
			restaurantList.add(restaurantMap);
		}

		// Create customers
		for (int i = 0; i < customers; i++) {
			User user = new User();
			user.setEmail("cust" + System.nanoTime() + i + "@t.com");
			user.setPassword(encoder.encode("pass"));
			user.setRole(Role.CUSTOMER);
			User savedUser = userRepo.save(user);

			CustomerProfile customerProfile = new CustomerProfile();
			customerProfile.setUserId(savedUser.getId());
			customerProfile.setName("Customer-" + savedUser.getId());
			customerProfile.setLat(lat);
			customerProfile.setLng(lng);
			customerRepo.save(customerProfile);

			String token = jwtUtil.generate(savedUser.getEmail(), "CUSTOMER", customerProfile.getId());

			Map<String, Object> customerMap = new HashMap<String, Object>();
			customerMap.put("id", customerProfile.getId());
			customerMap.put("userId", savedUser.getId());
			customerMap.put("token", token);
			customerList.add(customerMap);
		}

		response.put("riders", riderList);
		response.put("restaurants", restaurantList);
		response.put("customers", customerList);
		return response;
	}
}