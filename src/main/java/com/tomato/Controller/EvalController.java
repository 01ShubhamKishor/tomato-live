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
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

	@Autowired UserRepository userRepo;
	@Autowired RiderProfileRepository riderRepo;
	@Autowired RestaurantRepository restaurantRepo;
	@Autowired CustomerProfileRepository customerRepo;
	@Autowired JwtUtil jwtUtil;
	@Autowired PasswordEncoder encoder;
	@Autowired StringRedisTemplate redis;

	@Value("${eval.enabled}")
	boolean enabled;

	@PostMapping("/actors")
	public Map<String, Object> actors(@RequestBody Map<String, Object> body) {
		if (!enabled)
			return Map.of("error", "eval disabled");

		int riders = ((Number) body.getOrDefault("riders", 0)).intValue();
		int rests = ((Number) body.getOrDefault("restaurants", 0)).intValue();
		int custs = ((Number) body.getOrDefault("customers", 0)).intValue();
		int cap = body.get("rider_capacity") != null ? ((Number) body.get("rider_capacity")).intValue() : 2;
		@SuppressWarnings("unchecked")
		Map<String, Object> near = (Map<String, Object>) body.getOrDefault("near", Map.of("lat", 13.0, "lng", 77.0));
		double lat = Double.valueOf(near.get("lat").toString());
		double lng = Double.valueOf(near.get("lng").toString());

		List<Map<String, Object>> rList = new ArrayList<>(), resList = new ArrayList<>(), cList = new ArrayList<>();

		for (int i = 0; i < riders; i++) {
			User u = new User();
			u.setEmail("rider" + System.nanoTime() + i + "@t.com");
			u.setPassword(encoder.encode("pass"));
			u.setRole(Role.RIDER);
			User s = userRepo.save(u);

			RiderProfile rp = new RiderProfile();
			rp.setUserId(s.getId());
			rp.setCapacity(cap);
			rp.setLat(lat + Math.random() * 0.01);
			rp.setLng(lng + Math.random() * 0.01);
			rp.setLastPing(Instant.now());
			riderRepo.save(rp);

			redis.opsForGeo().add("riders:geo", new Point(rp.getLng(), rp.getLat()), String.valueOf(rp.getId()));
			redis.opsForValue().set("rider:last_seen:" + rp.getId(), Instant.now().toString());

			rList.add(Map.of("id", rp.getId(), "userId", s.getId(),
					"token", jwtUtil.generate(s.getEmail(), "RIDER"), "capacity", cap));
		}

		for (int i = 0; i < rests; i++) {
			User u = new User();
			u.setEmail("rest" + System.nanoTime() + i + "@t.com");
			u.setPassword(encoder.encode("pass"));
			u.setRole(Role.RESTAURANT);
			User s = userRepo.save(u);

			Restaurant rest = new Restaurant();
			rest.setUserId(s.getId());
			rest.setName("Restaurant-" + s.getId());
			rest.setLat(lat);
			rest.setLng(lng);
			restaurantRepo.save(rest);

			resList.add(Map.of("id", rest.getId(), "userId", s.getId(),
					"token", jwtUtil.generate(s.getEmail(), "RESTAURANT")));
		}

		for (int i = 0; i < custs; i++) {
			User u = new User();
			u.setEmail("cust" + System.nanoTime() + i + "@t.com");
			u.setPassword(encoder.encode("pass"));
			u.setRole(Role.CUSTOMER);
			User s = userRepo.save(u);

			CustomerProfile cp = new CustomerProfile();
			cp.setUserId(s.getId());
			cp.setName("Customer-" + s.getId());
			cp.setLat(lat);
			cp.setLng(lng);
			customerRepo.save(cp);

			cList.add(Map.of("id", cp.getId(), "userId", s.getId(),
					"token", jwtUtil.generate(s.getEmail(), "CUSTOMER")));
		}

		return Map.of("riders", rList, "restaurants", resList, "customers", cList);
	}
}