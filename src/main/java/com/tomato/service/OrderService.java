package com.tomato.service;

import com.tomato.DTO.CreateOrderRequest;
import com.tomato.DTO.OrderStatusUpdateRequest;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderLocationRepository;
import com.tomato.Repository.RiderOfferRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderLocation;
import com.tomato.model.RiderOffer;
import com.tomato.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Service
public class OrderService {

    @Autowired private OrderRepository orders;
    @Autowired private RestaurantRepository restaurants;
    @Autowired private RiderLocationRepository riderLocations;
    @Autowired private RiderOfferRepository offers;
    @Autowired private UserRepository userRepo;
    @Autowired private CustomerProfileRepository customerRepo;

    @Transactional
    public Map<String, Object> createOrder(String idempotencyKey, CreateOrderRequest req) {
        // 1. Idempotency-Key check (Mandatory)
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException("Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
        }

        var existing = orders.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return orderToMap(existing.get());
        }

        // 2. JWT se logged-in Customer nikalna
        Long customerId = getLoggedInCustomerId();

        // 3. All Fields Required & Value Validation
        if (req.getRestaurantId() == null) {
            throw new ApiException("restaurantId is required", HttpStatus.BAD_REQUEST);
        }
        if (req.getItemsJson() == null || req.getItemsJson().isBlank()) {
            throw new ApiException("itemsJson is required", HttpStatus.BAD_REQUEST);
        }
        if (req.getTotalAmount() == null) {
            throw new ApiException("totalAmount is required", HttpStatus.BAD_REQUEST);
        }
        if (req.getTotalAmount() <= 0) {
            throw new ApiException("totalAmount must be greater than 0 (negative or zero not allowed)", HttpStatus.BAD_REQUEST);
        }
        if (req.getDeliveryLat() == null) {
            throw new ApiException("deliveryLat is required", HttpStatus.BAD_REQUEST);
        }
        if (req.getDeliveryLng() == null) {
            throw new ApiException("deliveryLng is required", HttpStatus.BAD_REQUEST);
        }
        if (req.getDeliveryLat() == 0.0 || req.getDeliveryLng() == 0.0) {
            throw new ApiException("deliveryLat and deliveryLng cannot be 0", HttpStatus.BAD_REQUEST);
        }
        if (req.getDeliveryAddress() == null || req.getDeliveryAddress().isBlank()) {
            throw new ApiException("deliveryAddress is required", HttpStatus.BAD_REQUEST);
        }

        // 4. Restaurant check
        Restaurant restaurant = restaurants.findById(req.getRestaurantId())
                .orElseGet(() -> restaurants.findByUserId(req.getRestaurantId())
                        .orElseThrow(() -> new ApiException("Restaurant not found", HttpStatus.NOT_FOUND)));

        Order o = new Order();
        o.setCustomerId(customerId);
        o.setRestaurantId(restaurant.getId());
        o.setItemsJson(req.getItemsJson());
        o.setTotalAmount(req.getTotalAmount());

        // Exact delivery coordinates aur address set karein
        o.setDeliveryLat(req.getDeliveryLat());
        o.setDeliveryLng(req.getDeliveryLng());
        o.setDeliveryAddress(req.getDeliveryAddress());

        // Restaurant coordinates
        o.setRestaurantLat(restaurant.getLat());
        o.setRestaurantLng(restaurant.getLng());

        o.setIdempotencyKey(idempotencyKey);
        o.setStatus(OrderStatus.PLACED);
        o.setPaymentStatus("PENDING");

        Order savedOrder = orders.save(o);
        return orderToMap(savedOrder);
    }

    @Transactional
    public Map<String, Object> updateOrderStatus(Long id, OrderStatusUpdateRequest body) {
        Order o = orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));

        if (body.getStatus() == null || body.getStatus().isBlank()) {
            throw new ApiException("Status is required", HttpStatus.BAD_REQUEST);
        }

        OrderStatus next;
        try {
            next = OrderStatus.valueOf(body.getStatus().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ApiException("Invalid order status: " + body.getStatus(), HttpStatus.BAD_REQUEST);
        }

        // 1. Transition check
        if (!isValidTransition(o.getStatus(), next)) {
            throw new ApiException(
                    "Invalid status transition from " + o.getStatus() + " to " + next,
                    HttpStatus.CONFLICT
            );
        }

        // 2. Role check from JWT
        String role = getLoggedInUserRole();

        if ((next == OrderStatus.ACCEPTED || next == OrderStatus.READY) && !role.equals("RESTAURANT")) {
            throw new ApiException("Only restaurant can update status to " + next, HttpStatus.FORBIDDEN);
        }
        if ((next == OrderStatus.PICKED_UP || next == OrderStatus.DELIVERED) && !role.equals("RIDER")) {
            throw new ApiException("Only rider can update status to " + next, HttpStatus.FORBIDDEN);
        }
        if (next == OrderStatus.CANCELLED && !(role.equals("CUSTOMER") || role.equals("RESTAURANT"))) {
            throw new ApiException("Only customer or restaurant can cancel the order", HttpStatus.FORBIDDEN);
        }

        o.setStatus(next);
        if (next == OrderStatus.ACCEPTED) {
            o.setAcceptedAt(Instant.now());
        } else if (next == OrderStatus.READY) {
            o.setReadyAt(Instant.now());
            orders.save(o);
            dispatchToNearestRider(o);
            return orderToMap(o);
        } else if (next == OrderStatus.PICKED_UP) {
            o.setPickedUpAt(Instant.now());
        } else if (next == OrderStatus.DELIVERED) {
            o.setDeliveredAt(Instant.now());
        }

        Order updated = orders.save(o);
        return orderToMap(updated);
    }

    public Map<String, Object> getOrderById(Long id) {
        Order o = orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));
        return orderToMap(o);
    }

    private Long getLoggedInCustomerId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
        }

        String email = auth.getName();
        User user = userRepo.findByEmail(email)
                .orElseThrow(() -> new ApiException("User not found from token", HttpStatus.UNAUTHORIZED));

        return customerRepo.findByUserId(user.getId())
                .map(CustomerProfile::getId)
                .orElse(user.getId());
    }

    private String getLoggedInUserRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            return auth.getAuthorities().stream()
                    .findFirst()
                    .map(a -> a.getAuthority().replace("ROLE_", ""))
                    .orElse("");
        }
        return "";
    }

    private boolean isValidTransition(OrderStatus cur, OrderStatus next) {
        if (next == OrderStatus.CANCELLED) {
            return cur != OrderStatus.DELIVERED && cur != OrderStatus.CANCELLED;
        }
        return switch (cur) {
            case PLACED -> next == OrderStatus.ACCEPTED;
            case ACCEPTED -> next == OrderStatus.READY;
            case READY -> next == OrderStatus.PICKED_UP;
            case PICKED_UP -> next == OrderStatus.DELIVERED;
            default -> false;
        };
    }

    private void dispatchToNearestRider(Order o) {
        if (offers.findByOrderIdAndStatus(o.getId(), "PENDING").isPresent()) return;
        if (o.getRestaurantLat() == null || o.getRestaurantLng() == null) return;

        var allLocs = riderLocations.findAll();
        RiderLocation best = null;
        double bestDist = Double.MAX_VALUE;

        for (RiderLocation loc : allLocs) {
            if (loc.getUpdatedAt() == null || loc.getLat() == null || loc.getLng() == null) continue;

            long secAgo = Duration.between(loc.getUpdatedAt(), Instant.now()).getSeconds();
            if (secAgo > 60) continue;

            long activeOffers = offers.countByRiderIdAndStatus(loc.getRiderId(), "PENDING");
            long pickedUpOrders = orders.findAll().stream()
                    .filter(ord -> loc.getRiderId().equals(ord.getRiderId()) && ord.getStatus() == OrderStatus.PICKED_UP)
                    .count();

            if (activeOffers + pickedUpOrders >= 2) continue;

            double dist = Math.sqrt(
                    Math.pow(loc.getLat() - o.getRestaurantLat(), 2) +
                    Math.pow(loc.getLng() - o.getRestaurantLng(), 2)
            );
            if (dist < bestDist) {
                bestDist = dist;
                best = loc;
            }
        }

        if (best == null) return;

        RiderOffer offer = new RiderOffer();
        offer.setOrderId(o.getId());
        offer.setRiderId(best.getRiderId());
        offer.setStatus("PENDING");
        offer.setCreatedAt(Instant.now());
        offer.setExpiresAt(Instant.now().plusSeconds(30));
        offers.save(offer);
    }

    public static Map<String, Object> orderToMap(Order o) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", o.getId());
        m.put("order_id", o.getId());
        m.put("status", o.getStatus().name());
        m.put("customerId", o.getCustomerId());
        m.put("restaurantId", o.getRestaurantId());
        m.put("riderId", o.getRiderId());
        m.put("paymentStatus", o.getPaymentStatus());
        m.put("deliveryLat", o.getDeliveryLat());
        m.put("deliveryLng", o.getDeliveryLng());
        m.put("deliveryAddress", o.getDeliveryAddress());
        m.put("totalAmount", o.getTotalAmount());
        return m;
    }
}
