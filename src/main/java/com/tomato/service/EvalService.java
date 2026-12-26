package com.tomato.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.tomato.Config.JwtUtil;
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
public class EvalService {

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private RiderProfileRepository riderRepo;

	@Autowired
	private RestaurantRepository restaurantRepo;

	@Autowired
	private CustomerProfileRepository customerRepo;

	@Autowired
	private JwtUtil jwtUtil;

	@Autowired
	private PasswordEncoder encoder;

	@Autowired
	private StringRedisTemplate redis;

	@Value("${eval.enabled}")
	private boolean enabled;

	// Test hook: create riders, restaurants, customers with tokens in one call
	public Map<String, Object> createActors(Map<String, Object> body) {

		if (enabled == false) {
			throw new ApiException("eval disabled", HttpStatus.FORBIDDEN);
		}

		int riders = getIntValue(body, "riders", 0);
		int restaurants = getIntValue(body, "restaurants", 0);
		int customers = getIntValue(body, "customers", 0);
		int capacity = getIntValue(body, "rider_capacity", 2);

		double lat = 13.0;
		double lng = 77.0;
		if (body.get("near") != null) {
			Map<String, Object> near = (Map<String, Object>) body.get("near");
			lat = Double.valueOf(near.get("lat").toString());
			lng = Double.valueOf(near.get("lng").toString());
		}

		List<Map<String, Object>> riderList = new ArrayList<Map<String, Object>>();
		for (int i = 0; i < riders; i++) {
			Map<String, Object> riderMap = createRider(capacity, lat, lng, i);
			riderList.add(riderMap);
		}

		List<Map<String, Object>> restaurantList = new ArrayList<Map<String, Object>>();
		for (int i = 0; i < restaurants; i++) {
			Map<String, Object> restaurantMap = createRestaurant(lat, lng, i);
			restaurantList.add(restaurantMap);
		}

		List<Map<String, Object>> customerList = new ArrayList<Map<String, Object>>();
		for (int i = 0; i < customers; i++) {
			Map<String, Object> customerMap = createCustomer(lat, lng, i);
			customerList.add(customerMap);
		}

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("riders", riderList);
		response.put("restaurants", restaurantList);
		response.put("customers", customerList);
		return response;
	}

	private Map<String, Object> createRider(int capacity, double lat, double lng, int index) {
		User user = new User();
		user.setEmail("rider" + System.nanoTime() + index + "@t.com");
		user.setPassword(encoder.encode("pass123"));
		user.setRole(Role.RIDER);
		User savedUser = userRepo.save(user);

		RiderProfile riderProfile = new RiderProfile();
		riderProfile.setUserId(savedUser.getId());
		riderProfile.setCapacity(capacity);
		riderProfile.setLat(lat + Math.random() * 0.01);
		riderProfile.setLng(lng + Math.random() * 0.01);
		riderProfile.setLastPing(Instant.now());
		riderRepo.save(riderProfile);

		// Put rider in Redis so dispatch can find him nearby
		Point point = new Point(riderProfile.getLng(), riderProfile.getLat());
		redis.opsForGeo().add("riders:geo", point, String.valueOf(riderProfile.getId()));
		redis.opsForValue().set("rider:last_seen:" + riderProfile.getId(), Instant.now().toString());

		String token = jwtUtil.generate(savedUser.getEmail(), "RIDER", riderProfile.getId());

		Map<String, Object> riderMap = new HashMap<String, Object>();
		riderMap.put("id", riderProfile.getId());
		riderMap.put("userId", savedUser.getId());
		riderMap.put("token", token);
		riderMap.put("capacity", capacity);
		return riderMap;
	}

	private Map<String, Object> createRestaurant(double lat, double lng, int index) {
		User user = new User();
		user.setEmail("rest" + System.nanoTime() + index + "@t.com");
		user.setPassword(encoder.encode("pass123"));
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
		return restaurantMap;
	}

	private Map<String, Object> createCustomer(double lat, double lng, int index) {
		User user = new User();
		user.setEmail("cust" + System.nanoTime() + index + "@t.com");
		user.setPassword(encoder.encode("pass123"));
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
		return customerMap;
	}

	private int getIntValue(Map<String, Object> body, String key, int defaultValue) {
		if (body.get(key) == null) {
			return defaultValue;
		}
		Number number = (Number) body.get(key);
		return number.intValue();
	}
}