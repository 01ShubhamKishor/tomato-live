package com.tomato.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.tomato.DTO.LocationRequest;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderOfferRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderOffer;
import com.tomato.model.RiderProfile;
import com.tomato.model.User;

import jakarta.transaction.Transactional;

@Service
public class RiderService {

	public static final String RIDER_GEO_KEY = "riders:geo";
	public static final String RIDER_LAST_SEEN_PREFIX = "rider:last_seen:";

	@Autowired
	private StringRedisTemplate redisTemplate;

	@Autowired
	private RiderProfileRepository riderProfileRepo;

	@Autowired
	private CustomerProfileRepository customerRepo;

	@Autowired
	private RestaurantRepository restaurantRepo;

	@Autowired
	private OrderRepository orderRepo;

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private RiderOfferRepository offerRepo;

	// Save rider location in Redis, no database write on every ping
	public Map<String, Object> updateLocation(Long riderId, LocationRequest req) {
		String role = getLoggedInUserRole();

		if (role.equals("RIDER") == false && role.equals("ADMIN") == false) {
			throw new ApiException("Access denied: Only RIDER can update location", HttpStatus.FORBIDDEN);
		}

		if (req.getLat() == null || req.getLng() == null) {
			throw new ApiException("Latitude (lat) and Longitude (lng) are required", HttpStatus.BAD_REQUEST);
		}
		if (req.getLat() == 0.0 || req.getLng() == 0.0) {
			throw new ApiException("Latitude and Longitude cannot be 0", HttpStatus.BAD_REQUEST);
		}
		if (req.getLat() < -90.0 || req.getLat() > 90.0 || req.getLng() < -180.0 || req.getLng() > 180.0) {
			throw new ApiException("Invalid coordinates: lat must be between -90 and 90, lng between -180 and 180",
					HttpStatus.BAD_REQUEST);
		}

		// For a rider, take his id from the token, do not trust the id in the URL
		Long finalRiderId = riderId;
		if (role.equals("RIDER")) {
			finalRiderId = myProfileId();
			if (riderId.equals(finalRiderId) == false) {
				throw new ApiException("Access denied: You can only update your own location", HttpStatus.FORBIDDEN);
			}
		}

		Instant now = Instant.now();
		String member = String.valueOf(finalRiderId);

		// Redis GEOADD takes longitude first, latitude second
		Point point = new Point(req.getLng(), req.getLat());
		redisTemplate.opsForGeo().add(RIDER_GEO_KEY, point, member);

		// Save last seen time for the 60 second offline rule
		redisTemplate.opsForValue().set(RIDER_LAST_SEEN_PREFIX + finalRiderId, now.toString());

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("id", finalRiderId);
		response.put("riderId", finalRiderId);
		response.put("lat", req.getLat());
		response.put("lng", req.getLng());
		response.put("status", "ONLINE");
		response.put("updatedAt", now.toString());
		return response;
	}

	// Read rider location from Redis after checking who is asking
	public Map<String, Object> getLocation(Long riderId) {
		validateLocationAccess(riderId);

		String member = String.valueOf(riderId);
		List<Point> positions = redisTemplate.opsForGeo().position(RIDER_GEO_KEY, member);

		if (positions == null || positions.isEmpty() || positions.get(0) == null) {
			throw new ApiException("Rider location not found", HttpStatus.NOT_FOUND);
		}

		Point point = positions.get(0);
		String lastSeenText = redisTemplate.opsForValue().get(RIDER_LAST_SEEN_PREFIX + riderId);

		long secondsAgo = 999;
		String updatedAt = "N/A";
		if (lastSeenText != null) {
			Instant lastSeen = Instant.parse(lastSeenText);
			secondsAgo = Duration.between(lastSeen, Instant.now()).getSeconds();
			updatedAt = lastSeenText;
		}

		String status = "ONLINE";
		if (secondsAgo > 60) {
			status = "OFFLINE";
		}

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("id", riderId);
		response.put("riderId", riderId);
		response.put("lat", point.getY());
		response.put("lng", point.getX());
		response.put("status", status);
		response.put("lastSeenSecondsAgo", secondsAgo);
		response.put("updatedAt", updatedAt);
		return response;
	}

	// Only admin, the rider himself, or the customer and restaurant of his active order can see location
	private void validateLocationAccess(Long targetRiderId) {
		String role = getLoggedInUserRole();

		if (role.equals("ADMIN")) {
			return;
		}

		if (role.equals("RIDER")) {
			Long myId = myProfileId();
			if (targetRiderId.equals(myId) == false) {
				throw new ApiException("Access denied: You can only access your own rider location",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		List<OrderStatus> activeStatuses = new ArrayList<OrderStatus>();
		activeStatuses.add(OrderStatus.READY);
		activeStatuses.add(OrderStatus.PICKED_UP);

		if (role.equals("CUSTOMER")) {
			Long customerId = myProfileId();
			boolean hasActiveOrder = orderRepo.existsByCustomerIdAndRiderIdAndStatusIn(customerId, targetRiderId,
					activeStatuses);
			if (hasActiveOrder == false) {
				throw new ApiException(
						"Access denied: You can only track a rider assigned to your active order (READY or PICKED_UP)",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		if (role.equals("RESTAURANT")) {
			Long restaurantId = myProfileId();
			boolean hasActiveOrder = orderRepo.existsByRestaurantIdAndRiderIdAndStatusIn(restaurantId, targetRiderId,
					activeStatuses);
			if (hasActiveOrder == false) {
				throw new ApiException(
						"Access denied: You can only track a rider assigned to your restaurant's active order",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		throw new ApiException("Access denied", HttpStatus.FORBIDDEN);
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

		// Old token without profile id, find it from database
		User user = getLoggedInUser();
		String role = getLoggedInUserRole();

		if (role.equals("RIDER")) {
			Optional<RiderProfile> found = riderProfileRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		} else if (role.equals("RESTAURANT")) {
			Optional<Restaurant> found = restaurantRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		} else if (role.equals("CUSTOMER")) {
			Optional<CustomerProfile> found = customerRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		}

		throw new ApiException("Profile not found", HttpStatus.NOT_FOUND);
	}

	private User getLoggedInUser() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || auth.isAuthenticated() == false || "anonymousUser".equals(auth.getPrincipal())) {
			throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
		}

		Optional<User> found = userRepo.findByEmail(auth.getName());
		if (found.isPresent() == false) {
			throw new ApiException("User not found from token", HttpStatus.UNAUTHORIZED);
		}
		return found.get();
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

	// List pending offers of this rider which are not expired
	public Map<String, Object> getOffers(Long riderId) {
		String role = getLoggedInUserRole();

		if (role.equals("RIDER") == false && role.equals("ADMIN") == false) {
			throw new ApiException("Access denied", HttpStatus.FORBIDDEN);
		}

		if (role.equals("RIDER")) {
			Long myId = myProfileId();
			if (riderId.equals(myId) == false) {
				throw new ApiException("Access denied", HttpStatus.FORBIDDEN);
			}
		}

		List<RiderOffer> allOffers = offerRepo.findByRiderIdAndStatus(riderId, "PENDING");
		List<Map<String, Object>> offerList = new ArrayList<Map<String, Object>>();

		for (RiderOffer offer : allOffers) {
			if (Instant.now().isBefore(offer.getExpiresAt())) {
				Map<String, Object> offerMap = new HashMap<String, Object>();
				offerMap.put("id", offer.getId());
				offerMap.put("offerId", offer.getId());
				offerMap.put("offer_id", offer.getId());
				offerMap.put("orderId", offer.getOrderId());
				offerMap.put("order_id", offer.getOrderId());
				offerMap.put("expiresAt", offer.getExpiresAt().toString());
				offerMap.put("expires_at", offer.getExpiresAt().toString());
				offerList.add(offerMap);
			}
		}

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("offers", offerList);
		return response;
	}

	@Transactional
	public Map<String, Object> acceptOffer(Long riderId, Long offerId) {
		Long myRiderId = myProfileId();

		if (riderId.equals(myRiderId) == false) {
			throw new ApiException("Access denied", HttpStatus.FORBIDDEN);
		}

		Optional<RiderOffer> foundOffer = offerRepo.findById(offerId);
		if (foundOffer.isPresent() == false) {
			throw new ApiException("Offer not found", HttpStatus.NOT_FOUND);
		}
		RiderOffer offer = foundOffer.get();

		if (offer.getRiderId().equals(myRiderId) == false) {
			throw new ApiException("Access denied: This offer is not for you", HttpStatus.FORBIDDEN);
		}
		if (offer.getStatus().equals("PENDING") == false || Instant.now().isAfter(offer.getExpiresAt())) {
			throw new ApiException("Offer expired", HttpStatus.CONFLICT);
		}

		// Lock rider row so two parallel accepts cannot cross capacity
		Optional<RiderProfile> foundRider = riderProfileRepo.findByIdForUpdate(myRiderId);
		if (foundRider.isPresent() == false) {
			throw new ApiException("Rider profile not found", HttpStatus.NOT_FOUND);
		}
		RiderProfile riderProfile = foundRider.get();

		int capacity = 2;
		if (riderProfile.getCapacity() != null) {
			capacity = riderProfile.getCapacity();
		}

		List<OrderStatus> activeStatuses = new ArrayList<OrderStatus>();
		activeStatuses.add(OrderStatus.READY);
		activeStatuses.add(OrderStatus.PICKED_UP);

		List<Order> activeOrders = orderRepo.findByRiderIdAndStatusIn(myRiderId, activeStatuses);
		if (activeOrders.size() >= capacity) {
			throw new ApiException("Capacity full", HttpStatus.CONFLICT);
		}

		// Atomic assign, only the first parallel request will update 1 row
		int updated = orderRepo.assignRiderIfFree(offer.getOrderId(), myRiderId);
		if (updated == 0) {
			throw new ApiException("Already assigned to another rider", HttpStatus.CONFLICT);
		}

		offer.setStatus("ACCEPTED");
		offerRepo.save(offer);

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("orderId", offer.getOrderId());
		response.put("order_id", offer.getOrderId());
		response.put("riderId", myRiderId);
		response.put("rider_id", myRiderId);
		response.put("status", "READY");
		return response;
	}

	@Transactional
	public Map<String, Object> rejectOffer(Long offerId) {
		Long myRiderId = myProfileId();

		Optional<RiderOffer> foundOffer = offerRepo.findById(offerId);
		if (foundOffer.isPresent() == false) {
			throw new ApiException("Offer not found", HttpStatus.NOT_FOUND);
		}
		RiderOffer offer = foundOffer.get();

		if (offer.getRiderId().equals(myRiderId) == false) {
			throw new ApiException("Access denied: This offer is not for you", HttpStatus.FORBIDDEN);
		}
		if (offer.getStatus().equals("PENDING") == false) {
			throw new ApiException("Offer is not pending", HttpStatus.CONFLICT);
		}

		offer.setStatus("REJECTED");
		offerRepo.saveAndFlush(offer);

		// Send the order to the next nearest rider
		dispatchToNextRider(offer.getOrderId());

		Map<String, Object> response = new HashMap<String, Object>();
		response.put("offerId", offerId);
		response.put("offer_id", offerId);
		response.put("status", "REJECTED");
		return response;
	}

	
	// Send offer to next nearest online rider who has not tried this order yet
	@Transactional
	public void dispatchToNextRider(Long orderId) {
		Optional<Order> foundOrder = orderRepo.findById(orderId);
		if (foundOrder.isPresent() == false) {
			return;
		}
		Order order = foundOrder.get();

		if (order.getRiderId() != null) {
			return;
		}
		if (order.getStatus() != OrderStatus.READY) {
			return;
		}

		Optional<RiderOffer> pendingOffer = offerRepo.findByOrderIdAndStatus(orderId, "PENDING");
		if (pendingOffer.isPresent()) {
			return;
		}

		Optional<Restaurant> foundRestaurant = restaurantRepo.findById(order.getRestaurantId());
		if (foundRestaurant.isPresent() == false) {
			return;
		}
		Restaurant restaurant = foundRestaurant.get();

		if (restaurant.getLat() == null || restaurant.getLng() == null) {
			return;
		}

		// Riders who already got this order once
		List<RiderOffer> oldOffers = offerRepo.findByOrderId(orderId);
		List<Long> triedRiderIds = new ArrayList<Long>();
		for (RiderOffer oldOffer : oldOffers) {
			triedRiderIds.add(oldOffer.getRiderId());
		}

		// Find riders within 10 km of the restaurant, nearest first
		Point restaurantPoint = new Point(restaurant.getLng(), restaurant.getLat());
		Distance distance = new Distance(10, Metrics.KILOMETERS);
		Circle area = new Circle(restaurantPoint, distance);

		RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs();
		args.includeDistance();
		args.sortAscending();

		GeoResults<RedisGeoCommands.GeoLocation<String>> nearby = redisTemplate.opsForGeo().radius(RIDER_GEO_KEY,
				area, args);
		if (nearby == null) {
			return;
		}

		// Collect rider ids, nearest first, skipping riders who tried this order
		List<Long> candidateIds = new ArrayList<Long>();
		for (GeoResult<RedisGeoCommands.GeoLocation<String>> result : nearby) {
			Long riderId = Long.parseLong(result.getContent().getName());
			if (triedRiderIds.contains(riderId) == false) {
				candidateIds.add(riderId);
			}
		}
		if (candidateIds.isEmpty()) {
			return;
		}

		// One Redis call for every rider's last ping
		List<String> lastSeenKeys = new ArrayList<String>();
		for (Long riderId : candidateIds) {
			lastSeenKeys.add(RIDER_LAST_SEEN_PREFIX + riderId);
		}
		List<String> lastSeenValues = redisTemplate.opsForValue().multiGet(lastSeenKeys);

		// One query for pending offers, one for active orders
		java.util.Map<Long, Long> pendingByRider = new java.util.HashMap<Long, Long>();
		for (Object[] row : offerRepo.countPendingForRiders(candidateIds, Instant.now())) {
			pendingByRider.put((Long) row[0], (Long) row[1]);
		}

		List<OrderStatus> activeStatuses = new ArrayList<OrderStatus>();
		activeStatuses.add(OrderStatus.READY);
		activeStatuses.add(OrderStatus.PICKED_UP);

		java.util.Map<Long, Long> activeByRider = new java.util.HashMap<Long, Long>();
		for (Object[] row : orderRepo.countActiveForRiders(candidateIds, activeStatuses)) {
			activeByRider.put((Long) row[0], (Long) row[1]);
		}

		// Now pick the nearest online rider with free capacity, all in memory
		for (int i = 0; i < candidateIds.size(); i++) {
			Long riderId = candidateIds.get(i);

			String lastSeenText = lastSeenValues.get(i);
			if (lastSeenText == null) {
				continue;
			}
			long secondsAgo = Duration.between(Instant.parse(lastSeenText), Instant.now()).getSeconds();
			if (secondsAgo > 60) {
				continue;
			}

			long pendingCount = pendingByRider.getOrDefault(riderId, 0L);
			long activeCount = activeByRider.getOrDefault(riderId, 0L);
			if (pendingCount + activeCount >= 2) {
				continue;
			}

			RiderOffer offer = new RiderOffer();
			offer.setOrderId(orderId);
			offer.setRiderId(riderId);
			offer.setStatus("PENDING");
			offer.setCreatedAt(Instant.now());
			offer.setExpiresAt(Instant.now().plusSeconds(30));
			offerRepo.save(offer);
			break;
		}
	}
	
}