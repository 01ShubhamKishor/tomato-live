package com.tomato.service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.tomato.DTO.SupportRequest;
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
public class SupportService {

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

	public Map<String, Object> ask(SupportRequest req) {
		Map<String, Object> response = new HashMap<String, Object>();

		if (req.getOrderId() == null) {
			response.put("answer", "Please share your orderId so I can check the real status.");
			return response;
		}

		// Tool 1: get real order from database
		Order order = getOrderTool(req.getOrderId());
		if (order == null) {
			response.put("orderId", req.getOrderId());
			response.put("order_id", req.getOrderId());
			response.put("answer",
					"I could not find order #" + req.getOrderId() + " in our system. Please check the orderId.");
			return response;
		}

		checkAccess(order);

		// Tool 2: get real rider location from Redis
		Map<String, Object> riderInfo = getRiderLocationTool(order);

		// Tool 3: classify delay reason from real timestamps
		String delayReason = classifyDelayTool(order);

		String question = "";
		if (req.getQuestion() != null) {
			question = req.getQuestion().toLowerCase();
		}

		String answer;
		if (isDelayQuestion(question)) {
			answer = makeDelayAnswer(order, delayReason, riderInfo);
		} else {
			answer = makeStatusAnswer(order, riderInfo);
		}

		response.put("orderId", order.getId());
		response.put("order_id", order.getId());
		response.put("status", order.getStatus().name());
		response.put("orderStatus", order.getStatus().name());
		response.put("paymentStatus", order.getPaymentStatus());
		response.put("riderId", order.getRiderId());
		response.put("rider_id", order.getRiderId());
		response.put("delayReason", delayReason);
		response.put("delay_reason", delayReason);
		response.put("delayReasonCode", delayReason);
		response.putAll(riderInfo);
		response.put("answer", answer);
		return response;
	}

	private boolean isDelayQuestion(String question) {
		if (question.contains("late")) {
			return true;
		}
		if (question.contains("why")) {
			return true;
		}
		if (question.contains("delay")) {
			return true;
		}
		if (question.contains("der")) {
			return true;
		}
		if (question.contains("kyu")) {
			return true;
		}
		if (question.contains("kyon")) {
			return true;
		}
		return false;
	}

	private String makeDelayAnswer(Order order, String delayReason, Map<String, Object> riderInfo) {
		String answer = "Your order #" + order.getId() + " is " + order.getStatus().name() + ". Delay reason: "
				+ delayReason + ".";
		if (riderInfo.containsKey("etaMinutes")) {
			answer = answer + " ETA is " + riderInfo.get("etaMinutes") + " minutes.";
		}
		return answer;
	}

	// Answer only from real order data, never invent a status
	private String makeStatusAnswer(Order order, Map<String, Object> riderInfo) {
		OrderStatus status = order.getStatus();

		if (status == OrderStatus.PLACED) {
			return "Your order #" + order.getId() + " is PLACED. Payment status is " + order.getPaymentStatus() + ".";
		}
		if (status == OrderStatus.ACCEPTED) {
			return "Your order #" + order.getId() + " is ACCEPTED and being prepared at the restaurant.";
		}
		if (status == OrderStatus.READY) {
			if (order.getRiderId() == null) {
				return "Your order #" + order.getId() + " is READY. A rider is not assigned yet.";
			}
			return "Your order #" + order.getId() + " is READY and assigned to rider #" + order.getRiderId() + ".";
		}
		if (status == OrderStatus.PICKED_UP) {
			String answer = "Your order #" + order.getId() + " is PICKED_UP by rider #" + order.getRiderId();
			if (riderInfo.containsKey("etaMinutes")) {
				answer = answer + ". ETA is " + riderInfo.get("etaMinutes") + " minutes.";
			} else {
				answer = answer + ".";
			}
			return answer;
		}
		if (status == OrderStatus.DELIVERED) {
			return "Your order #" + order.getId() + " is DELIVERED.";
		}
		return "Your order #" + order.getId() + " is CANCELLED. Payment status is " + order.getPaymentStatus() + ".";
	}

	// Tool 1: real order data from DB
	public Order getOrderTool(Long orderId) {
		Optional<Order> foundOrder = orders.findById(orderId);
		if (foundOrder.isPresent()) {
			return foundOrder.get();
		}
		return null;
	}

	// Tool 2: real rider location and ETA from Redis
	public Map<String, Object> getRiderLocationTool(Order order) {
		Map<String, Object> riderInfo = new HashMap<String, Object>();

		if (order.getRiderId() == null) {
			riderInfo.put("riderStatus", "NOT_ASSIGNED");
			return riderInfo;
		}

		List<Point> positions = redis.opsForGeo().position("riders:geo", String.valueOf(order.getRiderId()));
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
		riderInfo.put("riderStatus", riderStatus);

		if (positions == null || positions.isEmpty() || positions.get(0) == null) {
			return riderInfo;
		}

		double riderLat = positions.get(0).getY();
		double riderLng = positions.get(0).getX();

		// Before pickup rider goes to restaurant, after pickup to customer
		double targetLat = order.getDeliveryLat();
		double targetLng = order.getDeliveryLng();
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
		double etaMinutes = distanceKm / 30.0 * 60.0;

		riderInfo.put("riderLat", riderLat);
		riderInfo.put("riderLng", riderLng);
		riderInfo.put("lat", riderLat);
		riderInfo.put("lng", riderLng);
		riderInfo.put("distanceKm", Math.round(distanceKm * 100) / 100.0);
		riderInfo.put("etaMinutes", Math.round(etaMinutes * 10) / 10.0);
		riderInfo.put("eta_minutes", Math.round(etaMinutes * 10) / 10.0);
		return riderInfo;
	}

	// Tool 3: classify delay reason for ops from real timestamps
	public String classifyDelayTool(Order order) {
		Instant now = Instant.now();
		OrderStatus status = order.getStatus();

		if (status == OrderStatus.PLACED) {
			String paymentStatus = order.getPaymentStatus();
			if (paymentStatus != null && paymentStatus.equalsIgnoreCase("succeeded") == false) {
				return "PAYMENT_PENDING";
			}
			return "RESTAURANT_NOT_ACCEPTED";
		}

		if (status == OrderStatus.ACCEPTED) {
			if (order.getAcceptedAt() != null) {
				long minutes = Duration.between(order.getAcceptedAt(), now).toMinutes();
				if (minutes > 15) {
					return "RESTAURANT_DELAY";
				}
			}
			return "ON_TIME";
		}

		if (status == OrderStatus.READY) {
			if (order.getRiderId() == null) {
				if (order.getReadyAt() != null) {
					long minutes = Duration.between(order.getReadyAt(), now).toMinutes();
					if (minutes > 5) {
						return "NO_RIDER_AVAILABLE";
					}
				}
				return "WAITING_FOR_RIDER";
			}
			return "WAITING_FOR_PICKUP";
		}

		if (status == OrderStatus.PICKED_UP) {
			if (order.getPickedUpAt() != null) {
				long minutes = Duration.between(order.getPickedUpAt(), now).toMinutes();
				if (minutes > 20) {
					return "RIDER_DELAY";
				}
			}
			return "ON_TIME";
		}

		if (status == OrderStatus.DELIVERED) {
			return "DELIVERED";
		}
		return "CANCELLED";
	}

	private void checkAccess(Order order) {
		String role = getLoggedInUserRole();
		if (role.equals("ADMIN")) {
			return;
		}

		Long myId = myProfileId();
		boolean allowed = false;

		if (role.equals("CUSTOMER") && myId.equals(order.getCustomerId())) {
			allowed = true;
		}
		if (role.equals("RESTAURANT") && myId.equals(order.getRestaurantId())) {
			allowed = true;
		}
		if (role.equals("RIDER") && order.getRiderId() != null && myId.equals(order.getRiderId())) {
			allowed = true;
		}

		if (allowed == false) {
			throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
		}
	}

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