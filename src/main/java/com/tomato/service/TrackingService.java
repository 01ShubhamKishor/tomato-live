package com.tomato.service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.User;

@Service
public class TrackingService {

	@Autowired
	private OrderRepository orders;

	@Autowired
	private StringRedisTemplate redis;

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private CustomerProfileRepository customerRepo;

	@Autowired
	private RestaurantRepository restaurantRepo;

	@Autowired
	private RiderProfileRepository riderRepo;

	private final ExecutorService executor = Executors.newCachedThreadPool();

	// Start live tracking stream for one order
	public SseEmitter trackOrder(Long orderId) {

		Optional<Order> foundOrder = orders.findById(orderId);
		if (foundOrder.isPresent() == false) {
			throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
		}
		Order order = foundOrder.get();
		checkAccess(order);

		SseEmitter emitter = new SseEmitter(0L);
		startSending(orderId, emitter);
		return emitter;
	}

	// Sends rider location and ETA every 5 seconds until the order ends
	private void startSending(final Long orderId, final SseEmitter emitter) {
		executor.execute(new Runnable() {
			public void run() {
				try {
					while (true) {
						Optional<Order> found = orders.findById(orderId);
						if (found.isPresent() == false) {
							break;
						}
						Order currentOrder = found.get();

						Map<String, Object> data = buildTrackingData(currentOrder);
						emitter.send(SseEmitter.event().name("location").data(data));

						if (currentOrder.getStatus() == OrderStatus.DELIVERED) {
							break;
						}
						if (currentOrder.getStatus() == OrderStatus.CANCELLED) {
							break;
						}

						Thread.sleep(5000);
					}
					emitter.complete();
				} catch (Exception e) {
					// Client closed the stream or order finished, nothing to send now
					emitter.complete();
				}
			}
		});
	}

	private Map<String, Object> buildTrackingData(Order order) {
		Map<String, Object> data = new HashMap<String, Object>();
		data.put("orderId", order.getId());
		data.put("order_id", order.getId());
		data.put("status", order.getStatus().name());
		data.put("riderId", order.getRiderId());
		data.put("rider_id", order.getRiderId());

		// Fields are always present, null until a rider is assigned
		data.put("lat", null);
		data.put("lng", null);
		data.put("riderLat", null);
		data.put("riderLng", null);
		data.put("distanceKm", null);
		data.put("distance_km", null);
		data.put("etaMinutes", null);
		data.put("eta_minutes", null);
		data.put("eta", null);

		if (order.getRiderId() == null) {
			data.put("riderStatus", "NOT_ASSIGNED");
			return data;
		}

		List<Point> positions = redis.opsForGeo().position("riders:geo", String.valueOf(order.getRiderId()));
		if (positions == null || positions.isEmpty() || positions.get(0) == null) {
			data.put("riderStatus", "OFFLINE");
			return data;
		}

		double riderLat = positions.get(0).getY();
		double riderLng = positions.get(0).getX();

		String lastSeenText = redis.opsForValue().get("rider:last_seen:" + order.getRiderId());
		long secondsAgo = 999;
		if (lastSeenText != null) {
			Instant lastSeen = Instant.parse(lastSeenText);
			secondsAgo = Duration.between(lastSeen, Instant.now()).getSeconds();
		}

		String riderStatus = "ONLINE";
		if (secondsAgo > 60) {
			riderStatus = "OFFLINE";
		}

		// Before pickup the rider is going to the restaurant, after pickup to the customer
		double targetLat = order.getDeliveryLat() != null ? order.getDeliveryLat() : 0;
		double targetLng = order.getDeliveryLng() != null ? order.getDeliveryLng() : 0;

		if (order.getStatus() == OrderStatus.READY) {
			Optional<Restaurant> foundRestaurant = restaurantRepo.findById(order.getRestaurantId());
			if (foundRestaurant.isPresent()) {
				Restaurant restaurant = foundRestaurant.get();
				if (restaurant.getLat() != null && restaurant.getLng() != null) {
					targetLat = restaurant.getLat();
					targetLng = restaurant.getLng();
				}
			}
		}

		double distanceKm = distanceInKm(riderLat, riderLng, targetLat, targetLng);

		// Assume average rider speed of 30 km per hour
		double etaMinutes = distanceKm / 30.0 * 60.0;
		double roundedDistance = Math.round(distanceKm * 100) / 100.0;
		double roundedEta = Math.round(etaMinutes * 10) / 10.0;

		data.put("lat", riderLat);
		data.put("lng", riderLng);
		data.put("riderLat", riderLat);
		data.put("riderLng", riderLng);
		data.put("riderStatus", riderStatus);
		data.put("distanceKm", roundedDistance);
		data.put("distance_km", roundedDistance);
		data.put("etaMinutes", roundedEta);
		data.put("eta_minutes", roundedEta);
		data.put("eta", roundedEta);
		return data;
	}

	private void checkAccess(Order order) {
		String role = getLoggedInUserRole();

		if (role.equals("ADMIN")) {
			return;
		}

		Long myId = myProfileId();
		boolean allowed = false;

		if (role.equals("CUSTOMER")) {
			if (myId.equals(order.getCustomerId())) {
				allowed = true;
			}
		} else if (role.equals("RESTAURANT")) {
			if (myId.equals(order.getRestaurantId())) {
				allowed = true;
			}
		} else if (role.equals("RIDER")) {
			if (order.getRiderId() != null && myId.equals(order.getRiderId())) {
				allowed = true;
			}
		}

		if (allowed == false) {
			throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
		}
	}

	// Profile id comes from the token, database is used only for old tokens
	private Long myProfileId() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || auth.isAuthenticated() == false || "anonymousUser".equals(auth.getPrincipal())) {
			throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
		}

		if (auth.getDetails() != null) {
			Long profileId = (Long) auth.getDetails();
			return profileId;
		}

		Optional<User> foundUser = userRepo.findByEmail(auth.getName());
		if (foundUser.isPresent() == false) {
			throw new ApiException("User not found", HttpStatus.UNAUTHORIZED);
		}
		User user = foundUser.get();
		String role = getLoggedInUserRole();

		if (role.equals("CUSTOMER")) {
			Optional<CustomerProfile> found = customerRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		} else if (role.equals("RESTAURANT")) {
			Optional<Restaurant> found = restaurantRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		} else if (role.equals("RIDER")) {
			Optional<RiderProfile> found = riderRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		}

		throw new ApiException("Profile not found", HttpStatus.NOT_FOUND);
	}

	private String getLoggedInUserRole() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || auth.isAuthenticated() == false || "anonymousUser".equals(auth.getPrincipal())) {
			throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
		}

		for (GrantedAuthority authority : auth.getAuthorities()) {
			String role = authority.getAuthority().replace("ROLE_", "");
			return role;
		}
		return "";
	}

	// Haversine formula, straight line distance between two points on earth
	private double distanceInKm(double lat1, double lng1, double lat2, double lng2) {
		double earthRadiusKm = 6371;
		double latDifference = Math.toRadians(lat2 - lat1);
		double lngDifference = Math.toRadians(lng2 - lng1);

		double a = Math.sin(latDifference / 2) * Math.sin(latDifference / 2)
				+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
						* Math.sin(lngDifference / 2) * Math.sin(lngDifference / 2);

		double distance = earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
		return distance;
	}
}