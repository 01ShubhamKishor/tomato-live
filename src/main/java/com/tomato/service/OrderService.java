package com.tomato.service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato.DTO.CreateOrderRequest;
import com.tomato.DTO.OrderStatusUpdateRequest;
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

@Service
public class OrderService {

	@Autowired
	private OrderRepository orders;

	@Autowired
	private RestaurantRepository restaurants;

	@Autowired
	private RiderOfferRepository offers;

	@Autowired
	private RiderProfileRepository riderRepo;

	@Autowired
	private UserRepository userRepo;

	@Autowired
	private CustomerProfileRepository customerRepo;

	@Autowired
	private DispatchWorker dispatchWorker;

	@Transactional
	public synchronized Map<String, Object> createOrder(String idempotencyKey, CreateOrderRequest req) {

		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new ApiException("Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
		}

		String role = getLoggedInUserRole();
		if (role.equals("CUSTOMER") == false) {
			throw new ApiException("Only customer can place order", HttpStatus.FORBIDDEN);
		}

		Long customerId = myProfileId();

		// Same idempotency key means this order was already created, return the old one
		Optional<Order> existing = orders.findByIdempotencyKey(idempotencyKey);
		if (existing.isPresent()) {
			Order oldOrder = existing.get();
			if (oldOrder.getCustomerId().equals(customerId) == false) {
				throw new ApiException("Idempotency-Key already used", HttpStatus.CONFLICT);
			}
			return orderToMap(oldOrder);
		}

		if (req.getRestaurantId() == null) {
			throw new ApiException("restaurantId is required", HttpStatus.BAD_REQUEST);
		}
		if (req.getItemsJson() == null || req.getItemsJson().isBlank()) {
			throw new ApiException("itemsJson is required", HttpStatus.BAD_REQUEST);
		}
		if (req.getTotalAmount() == null || req.getTotalAmount() <= 0) {
			throw new ApiException("totalAmount must be greater than 0", HttpStatus.BAD_REQUEST);
		}
		if (req.getDeliveryLat() == null || req.getDeliveryLng() == null) {
			throw new ApiException("deliveryLat and deliveryLng are required", HttpStatus.BAD_REQUEST);
		}
		if (req.getDeliveryLat() == 0.0 || req.getDeliveryLng() == 0.0) {
			throw new ApiException("deliveryLat and deliveryLng cannot be 0", HttpStatus.BAD_REQUEST);
		}
		if (req.getDeliveryLat() < -90 || req.getDeliveryLat() > 90) {
			throw new ApiException("deliveryLat must be -90 to 90", HttpStatus.BAD_REQUEST);
		}
		if (req.getDeliveryLng() < -180 || req.getDeliveryLng() > 180) {
			throw new ApiException("deliveryLng must be -180 to 180", HttpStatus.BAD_REQUEST);
		}
		if (req.getDeliveryAddress() == null || req.getDeliveryAddress().isBlank()) {
			throw new ApiException("deliveryAddress is required", HttpStatus.BAD_REQUEST);
		}

		Optional<Restaurant> foundRestaurant = restaurants.findById(req.getRestaurantId());
		if (foundRestaurant.isPresent() == false) {
			throw new ApiException("Restaurant not found", HttpStatus.NOT_FOUND);
		}
		Restaurant restaurant = foundRestaurant.get();

		Order order = new Order();
		order.setCustomerId(customerId);
		order.setRestaurantId(restaurant.getId());
		order.setItemsJson(req.getItemsJson());
		order.setTotalAmount(req.getTotalAmount());
		order.setDeliveryLat(req.getDeliveryLat());
		order.setDeliveryLng(req.getDeliveryLng());
		order.setDeliveryAddress(req.getDeliveryAddress());
		order.setIdempotencyKey(idempotencyKey);
		order.setStatus(OrderStatus.PLACED);
		order.setPaymentStatus("PENDING");
		order.setCreatedAt(Instant.now());

		Order savedOrder = orders.saveAndFlush(order);
		return orderToMap(savedOrder);
	}

	@Transactional
	public Map<String, Object> updateOrderStatus(Long id, OrderStatusUpdateRequest body) {

		Optional<Order> found = orders.findById(id);
		if (found.isPresent() == false) {
			throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
		}
		Order order = found.get();

		if (body.getStatus() == null || body.getStatus().isBlank()) {
			throw new ApiException("Status is required", HttpStatus.BAD_REQUEST);
		}

		OrderStatus nextStatus = null;
		try {
			nextStatus = OrderStatus.valueOf(body.getStatus().trim().toUpperCase());
		} catch (IllegalArgumentException e) {
			throw new ApiException("Invalid order status: " + body.getStatus(), HttpStatus.BAD_REQUEST);
		}

		String role = getLoggedInUserRole();
		OrderStatus currentStatus = order.getStatus();

		if (nextStatus == OrderStatus.CANCELLED) {
			checkCancelPermission(order, currentStatus, role);
		} else {
			if (isValidTransition(currentStatus, nextStatus) == false) {
				throw new ApiException("Invalid status transition from " + currentStatus + " to " + nextStatus,
						HttpStatus.CONFLICT);
			}
			if (nextStatus == OrderStatus.ACCEPTED || nextStatus == OrderStatus.READY) {
				if (role.equals("RESTAURANT") == false) {
					throw new ApiException("Only restaurant can update status to " + nextStatus, HttpStatus.FORBIDDEN);
				}
			}
			if (nextStatus == OrderStatus.PICKED_UP || nextStatus == OrderStatus.DELIVERED) {
				if (role.equals("RIDER") == false) {
					throw new ApiException("Only rider can update status to " + nextStatus, HttpStatus.FORBIDDEN);
				}
			}
			if (role.equals("RESTAURANT")) {
				if (myProfileId().equals(order.getRestaurantId()) == false) {
					throw new ApiException("Access denied: This order does not belong to your restaurant",
							HttpStatus.FORBIDDEN);
				}
			}
			if (role.equals("RIDER")) {
				if (order.getRiderId() == null) {
					throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
				}
				if (myProfileId().equals(order.getRiderId()) == false) {
					throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
				}
			}
			if (nextStatus == OrderStatus.ACCEPTED) {
				if (order.getPaymentStatus() == null
						|| order.getPaymentStatus().equalsIgnoreCase("succeeded") == false) {
					throw new ApiException("Order cannot be accepted before payment succeeds", HttpStatus.CONFLICT);
				}
			}
		}

		order.setStatus(nextStatus);

		if (nextStatus == OrderStatus.ACCEPTED) {
			order.setAcceptedAt(Instant.now());
		}
		if (nextStatus == OrderStatus.READY) {
			order.setReadyAt(Instant.now());
			orders.saveAndFlush(order);

			// Put order in dispatch queue, worker will find the nearest rider
			dispatchWorker.addOrder(order.getId());
			return orderToMap(order);
		}
		if (nextStatus == OrderStatus.PICKED_UP) {
			order.setPickedUpAt(Instant.now());
		}
		if (nextStatus == OrderStatus.DELIVERED) {
			order.setDeliveredAt(Instant.now());
		}
		if (nextStatus == OrderStatus.CANCELLED) {
			order.setCancelledAt(Instant.now());

			// Close the pending offer so no rider accepts a cancelled order
			Optional<RiderOffer> pending = offers.findByOrderIdAndStatus(order.getId(), "PENDING");
			if (pending.isPresent()) {
				RiderOffer offer = pending.get();
				offer.setStatus("EXPIRED");
				offers.save(offer);
			}
		}

		Order savedOrder = orders.saveAndFlush(order);
		return orderToMap(savedOrder);
	}

	private void checkCancelPermission(Order order, OrderStatus currentStatus, String role) {

		if (currentStatus == OrderStatus.DELIVERED || currentStatus == OrderStatus.CANCELLED) {
			throw new ApiException("Order cannot be cancelled from " + currentStatus, HttpStatus.CONFLICT);
		}

		if (role.equals("ADMIN")) {
			return;
		}

		if (role.equals("CUSTOMER")) {
			if (currentStatus == OrderStatus.PICKED_UP) {
				throw new ApiException("Customer cannot cancel after pickup", HttpStatus.FORBIDDEN);
			}
			if (myProfileId().equals(order.getCustomerId()) == false) {
				throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
			}
			return;
		}

		if (role.equals("RESTAURANT")) {
			if (currentStatus == OrderStatus.PICKED_UP) {
				throw new ApiException("Restaurant cannot cancel after pickup", HttpStatus.FORBIDDEN);
			}
			if (myProfileId().equals(order.getRestaurantId()) == false) {
				throw new ApiException("Access denied: This order does not belong to your restaurant",
						HttpStatus.FORBIDDEN);
			}
			return;
		}

		if (role.equals("RIDER")) {
			if (currentStatus != OrderStatus.PICKED_UP) {
				throw new ApiException("Rider can cancel only after pickup", HttpStatus.FORBIDDEN);
			}
			if (order.getRiderId() == null || myProfileId().equals(order.getRiderId()) == false) {
				throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
			}
			return;
		}

		throw new ApiException("Only customer, restaurant, rider or admin can cancel", HttpStatus.FORBIDDEN);
	}

	public Map<String, Object> getOrderById(Long id) {
		Optional<Order> found = orders.findById(id);
		if (found.isPresent() == false) {
			throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
		}
		Order order = found.get();
		checkOrderAccess(order);
		return orderToMap(order);
	}

	public Map<String, Object> getOrderSummary(Long id) {
		Optional<Order> found = orders.findById(id);
		if (found.isPresent() == false) {
			throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
		}
		Order order = found.get();
		checkOrderAccess(order);

		Map<String, Object> response = orderToMap(order);
		if (order.getCreatedAt() != null && order.getDeliveredAt() != null) {
			long minutes = Duration.between(order.getCreatedAt(), order.getDeliveredAt()).toMinutes();
			response.put("totalTimeMinutes", minutes);
		}
		return response;
	}

	private void checkOrderAccess(Order order) {
		String role = getLoggedInUserRole();
		boolean allowed = false;

		if (role.equals("ADMIN")) {
			allowed = true;
		}
		if (role.equals("CUSTOMER")) {
			if (myProfileId().equals(order.getCustomerId())) {
				allowed = true;
			}
		}
		if (role.equals("RESTAURANT")) {
			if (myProfileId().equals(order.getRestaurantId())) {
				allowed = true;
			}
		}
		if (role.equals("RIDER")) {
			if (order.getRiderId() != null && myProfileId().equals(order.getRiderId())) {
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

		// Old token without profile id, find it from database
		User user = getLoggedInUser();
		String role = getLoggedInUserRole();

		if (role.equals("CUSTOMER")) {
			Optional<CustomerProfile> found = customerRepo.findByUserId(user.getId());
			if (found.isPresent()) {
				return found.get().getId();
			}
		} else if (role.equals("RESTAURANT")) {
			Optional<Restaurant> found = restaurants.findByUserId(user.getId());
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

	private boolean isValidTransition(OrderStatus currentStatus, OrderStatus nextStatus) {
		if (currentStatus == OrderStatus.PLACED && nextStatus == OrderStatus.ACCEPTED) {
			return true;
		}
		if (currentStatus == OrderStatus.ACCEPTED && nextStatus == OrderStatus.READY) {
			return true;
		}
		if (currentStatus == OrderStatus.READY && nextStatus == OrderStatus.PICKED_UP) {
			return true;
		}
		if (currentStatus == OrderStatus.PICKED_UP && nextStatus == OrderStatus.DELIVERED) {
			return true;
		}
		return false;
	}

	public static Map<String, Object> orderToMap(Order order) {
		Map<String, Object> response = new HashMap<String, Object>();
		response.put("id", order.getId());
		response.put("order_id", order.getId());
		response.put("status", order.getStatus().name());
		response.put("total", order.getTotalAmount());
		response.put("totalAmount", order.getTotalAmount());
		response.put("customerId", order.getCustomerId());
		response.put("restaurantId", order.getRestaurantId());
		response.put("riderId", order.getRiderId());
		response.put("itemsJson", order.getItemsJson());
		response.put("paymentStatus", order.getPaymentStatus());
		response.put("deliveryLat", order.getDeliveryLat());
		response.put("deliveryLng", order.getDeliveryLng());
		response.put("deliveryAddress", order.getDeliveryAddress());
		response.put("createdAt", order.getCreatedAt());
		response.put("acceptedAt", order.getAcceptedAt());
		response.put("readyAt", order.getReadyAt());
		response.put("pickedUpAt", order.getPickedUpAt());
		response.put("deliveredAt", order.getDeliveredAt());
		response.put("cancelledAt", order.getCancelledAt());
		return response;
	}
}