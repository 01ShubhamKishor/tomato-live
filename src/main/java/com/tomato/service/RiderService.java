package com.tomato.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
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

	// 1. High-Frequency Ping -> Redis GEOADD
	public Map<String, Object> updateLocation(Long riderId, LocationRequest req) {
		String role = getLoggedInUserRole();

		if (!role.equals("RIDER") && !role.equals("ADMIN")) {
			throw new ApiException("Access denied: Only RIDER can update location", HttpStatus.FORBIDDEN);
		}

		if (role.equals("RIDER")) {
			validateRiderOwnership(riderId);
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

		// Canonical riderId resolve karein taaki Order aur Redis me hamesha same ID
		// rahe
		Long canonicalRiderId = resolveCanonicalRiderId(riderId);

		Instant now = Instant.now();
		String member = String.valueOf(canonicalRiderId);

		// Redis GEOADD: Longitude (x) pehle, Latitude (y) baad mein
		redisTemplate.opsForGeo().add(RIDER_GEO_KEY, new Point(req.getLng(), req.getLat()), member);

		// Last seen timestamp store karein (60 sec rule ke liye)
		redisTemplate.opsForValue().set(RIDER_LAST_SEEN_PREFIX + canonicalRiderId, now.toString());

		return Map.of("riderId", canonicalRiderId, "lat", req.getLat(), "lng", req.getLng(), "status", "ONLINE",
				"updatedAt", now.toString());
	}

	// 2. Get Location -> Privacy Check + Redis GEOPOS
	public Map<String, Object> getLocation(Long riderId) {
		Long canonicalRiderId = resolveCanonicalRiderId(riderId);

		// Privacy check: sirf authorized user hi dekh sake
		validateLocationAccess(canonicalRiderId);

		String member = String.valueOf(canonicalRiderId);
		List<Point> positions = redisTemplate.opsForGeo().position(RIDER_GEO_KEY, member);

		if (positions == null || positions.isEmpty() || positions.get(0) == null) {
			throw new ApiException("Rider location not found", HttpStatus.NOT_FOUND);
		}

		Point point = positions.get(0);
		String lastSeenStr = redisTemplate.opsForValue().get(RIDER_LAST_SEEN_PREFIX + canonicalRiderId);

		long secondsAgo = 999;
		if (lastSeenStr != null) {
			secondsAgo = Duration.between(Instant.parse(lastSeenStr), Instant.now()).getSeconds();
		}

		String status = secondsAgo > 60 ? "OFFLINE" : "ONLINE";

		return Map.of("riderId", canonicalRiderId, "lat", point.getY(), "lng", point.getX(), "status", status,
				"lastSeenSecondsAgo", secondsAgo, "updatedAt", lastSeenStr != null ? lastSeenStr : "N/A");
	}

	// Ensure ki userId ya riderProfileId dono me se kuch bhi pass ho, hamesha
	// RiderProfile.id hi use ho
	private Long resolveCanonicalRiderId(Long inputId) {
		return riderProfileRepo.findById(inputId).map(RiderProfile::getId)
				.orElseGet(() -> riderProfileRepo.findByUserId(inputId).map(RiderProfile::getId).orElse(inputId));
	}

	private void validateLocationAccess(Long targetRiderId) {
		User currentUser = getLoggedInUser();
		String role = getLoggedInUserRole();

		if (role.equals("ADMIN")) {
			return;
		}

		if (role.equals("RIDER")) {
			validateRiderOwnership(targetRiderId);
			return;
		}

		List<OrderStatus> activeStatuses = List.of(OrderStatus.READY, OrderStatus.PICKED_UP);

		if (role.equals("CUSTOMER")) {
			Long customerId = customerRepo.findByUserId(currentUser.getId()).map(CustomerProfile::getId)
					.orElse(currentUser.getId());

			boolean hasActiveOrder = orderRepo.existsByCustomerIdAndRiderIdAndStatusIn(customerId, targetRiderId,
					activeStatuses);

			if (!hasActiveOrder) {
				throw new ApiException(
						"Access denied: You can only track a rider assigned to your active order (READY or PICKED_UP)",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		if (role.equals("RESTAURANT")) {
			Long restaurantId = restaurantRepo.findByUserId(currentUser.getId()).map(Restaurant::getId)
					.orElse(currentUser.getId());

			boolean hasActiveOrder = orderRepo.existsByRestaurantIdAndRiderIdAndStatusIn(restaurantId, targetRiderId,
					activeStatuses);

			if (!hasActiveOrder) {
				throw new ApiException(
						"Access denied: You can only track a rider assigned to your restaurant's active order",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		throw new ApiException("Access denied", HttpStatus.FORBIDDEN);
	}

	private User getLoggedInUser() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
			throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
		}
		return userRepo.findByEmail(auth.getName())
				.orElseThrow(() -> new ApiException("User not found from token", HttpStatus.UNAUTHORIZED));
	}

	private String getLoggedInUserRole() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
			throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
		}
		return auth.getAuthorities().stream().findFirst().map(a -> a.getAuthority().replace("ROLE_", "")).orElse("");
	}

	private void validateRiderOwnership(Long pathRiderId) {
		User user = getLoggedInUser();
		Long profileRiderId = riderProfileRepo.findByUserId(user.getId()).map(RiderProfile::getId).orElse(user.getId());

		if (!pathRiderId.equals(profileRiderId) && !pathRiderId.equals(user.getId())) {
			throw new ApiException("Access denied: You can only access your own rider location", HttpStatus.FORBIDDEN);
		}
	}

	public Map<String, Object> getOffers(Long riderId) {
		if (getLoggedInUserRole().equals("RIDER"))
			validateRiderOwnership(riderId);
		Long canonicalId = resolveCanonicalRiderId(riderId);
		var list = offerRepo.findByRiderIdAndStatus(canonicalId, "PENDING").stream()
				.filter(o -> Instant.now().isBefore(o.getExpiresAt())).toList();
		List<Map<String, Object>> out = new ArrayList<>();
		for (var o : list)
			out.add(Map.of("offerId", o.getId(), "orderId", o.getOrderId(), "expiresAt", o.getExpiresAt().toString()));
		return Map.of("offers", out);
	}

    @Transactional
    public Map<String, Object> acceptOffer(Long offerId) {
        RiderOffer offer = offerRepo.findById(offerId)
                .orElseThrow(() -> new ApiException("Offer not found", HttpStatus.NOT_FOUND));

        Long myRiderId = resolveCanonicalRiderId(getLoggedInUser().getId());
        if (!offer.getRiderId().equals(myRiderId)) {
            throw new ApiException("Access denied: This offer is not for you", HttpStatus.FORBIDDEN);
        }
        if (!"PENDING".equals(offer.getStatus()) || Instant.now().isAfter(offer.getExpiresAt())) {
            throw new ApiException("Offer expired", HttpStatus.CONFLICT);
        }

        // Lock rider row so parallel accepts cannot cross capacity
        riderProfileRepo.findByIdForUpdate(myRiderId)
                .orElseThrow(() -> new ApiException("Rider profile not found", HttpStatus.NOT_FOUND));

        long active = orderRepo.findByRiderIdAndStatusIn(myRiderId,
                List.of(OrderStatus.READY, OrderStatus.PICKED_UP)).size();
        if (active >= 2) {
            throw new ApiException("Capacity full: Maximum 2 active orders allowed", HttpStatus.CONFLICT);
        }

        // Atomic assign: only first parallel request will update 1 row
        int updated = orderRepo.assignRiderIfFree(offer.getOrderId(), myRiderId);
        if (updated == 0) {
            throw new ApiException("Already assigned to another rider", HttpStatus.CONFLICT);
        }

        offer.setStatus("ACCEPTED");
        offerRepo.save(offer);

        return Map.of("orderId", offer.getOrderId(), "riderId", myRiderId, "status", "READY");
    }

	@Transactional
	public Map<String, Object> rejectOffer(Long offerId) {
		RiderOffer offer = offerRepo.findById(offerId)
				.orElseThrow(() -> new ApiException("Offer not found", HttpStatus.NOT_FOUND));
		Long myRiderId = resolveCanonicalRiderId(getLoggedInUser().getId());
		if (!offer.getRiderId().equals(myRiderId))
			throw new ApiException("Access denied: This offer is not for you", HttpStatus.FORBIDDEN);
		if (!"PENDING".equals(offer.getStatus()))
			throw new ApiException("Offer is not pending", HttpStatus.CONFLICT);

		offer.setStatus("REJECTED");
		offerRepo.saveAndFlush(offer);
		dispatchToNextRider(offer.getOrderId());
		return Map.of("offerId", offerId, "status", "REJECTED");
	}

	// Send offer to next nearest rider, skipping riders who already got this order
	@Transactional
	public void dispatchToNextRider(Long orderId) {
		Order order = orderRepo.findById(orderId).orElse(null);
		if (order == null || order.getRiderId() != null || order.getStatus() != OrderStatus.READY)
			return;
		if (offerRepo.findByOrderIdAndStatus(orderId, "PENDING").isPresent())
			return;

		Restaurant restaurant = restaurantRepo.findById(order.getRestaurantId()).orElse(null);
		if (restaurant == null || restaurant.getLat() == null || restaurant.getLng() == null)
			return;

		var triedRiderIds = offerRepo.findByOrderId(orderId).stream().map(RiderOffer::getRiderId).toList();

		Point loc = new Point(restaurant.getLng(), restaurant.getLat());
		Circle area = new Circle(loc, new Distance(10, Metrics.KILOMETERS));
		var args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().sortAscending();
		var nearby = redisTemplate.opsForGeo().radius(RIDER_GEO_KEY, area, args);
		if (nearby == null)
			return;

		for (var r : nearby) {
			Long riderId = Long.parseLong(r.getContent().getName());
			if (triedRiderIds.contains(riderId))
				continue;
			String last = redisTemplate.opsForValue().get(RIDER_LAST_SEEN_PREFIX + riderId);
			if (last == null || Duration.between(Instant.parse(last), Instant.now()).getSeconds() > 60)
				continue;
			long active = offerRepo.countByRiderIdAndStatus(riderId, "PENDING")
					+ orderRepo.findByRiderIdAndStatusIn(riderId, List.of(OrderStatus.PICKED_UP)).size();
			if (active >= 2)
				continue;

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
