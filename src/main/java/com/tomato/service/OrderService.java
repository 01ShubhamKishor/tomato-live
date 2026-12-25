package com.tomato.service;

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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Service
public class OrderService {

    private static final String RIDER_GEO_KEY = "riders:geo";
    private static final String RIDER_LAST_SEEN_PREFIX = "rider:last_seen:";

    @Autowired private OrderRepository orders;
    @Autowired private RestaurantRepository restaurants;
    @Autowired private RiderOfferRepository offers;
    @Autowired private RiderProfileRepository riderRepo;
    @Autowired private UserRepository userRepo;
    @Autowired private CustomerProfileRepository customerRepo;
    @Autowired private StringRedisTemplate redisTemplate;

    @Transactional
    public Map<String, Object> createOrder(String idempotencyKey, CreateOrderRequest req) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException("Idempotency-Key header is required", HttpStatus.BAD_REQUEST);
        }
        var existing = orders.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) return orderToMap(existing.get());

        Long customerId = getLoggedInCustomerId();
        if (req.getRestaurantId() == null) throw new ApiException("restaurantId is required", HttpStatus.BAD_REQUEST);
        if (req.getItemsJson() == null || req.getItemsJson().isBlank()) throw new ApiException("itemsJson is required", HttpStatus.BAD_REQUEST);
        if (req.getTotalAmount() == null || req.getTotalAmount() <= 0) throw new ApiException("totalAmount must be greater than 0", HttpStatus.BAD_REQUEST);
        if (req.getDeliveryLat() == null || req.getDeliveryLng() == null || req.getDeliveryLat() == 0.0 || req.getDeliveryLng() == 0.0)
            throw new ApiException("deliveryLat and deliveryLng are required and cannot be 0", HttpStatus.BAD_REQUEST);
        if (req.getDeliveryAddress() == null || req.getDeliveryAddress().isBlank()) throw new ApiException("deliveryAddress is required", HttpStatus.BAD_REQUEST);

        Restaurant restaurant = restaurants.findById(req.getRestaurantId())
                .orElseGet(() -> restaurants.findByUserId(req.getRestaurantId())
                        .orElseThrow(() -> new ApiException("Restaurant not found", HttpStatus.NOT_FOUND)));

        Order o = new Order();
        o.setCustomerId(customerId);
        o.setRestaurantId(restaurant.getId());
        o.setItemsJson(req.getItemsJson());
        o.setTotalAmount(req.getTotalAmount());
        o.setDeliveryLat(req.getDeliveryLat());
        o.setDeliveryLng(req.getDeliveryLng());
        o.setDeliveryAddress(req.getDeliveryAddress());
        o.setIdempotencyKey(idempotencyKey);
        o.setStatus(OrderStatus.PLACED);
        o.setPaymentStatus("PENDING");
        o.setCreatedAt(Instant.now());

        return orderToMap(orders.saveAndFlush(o));
    }
    @Transactional
    public Map<String, Object> updateOrderStatus(Long id, OrderStatusUpdateRequest body) {
        Order o = orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));
        if (body.getStatus() == null || body.getStatus().isBlank())
            throw new ApiException("Status is required", HttpStatus.BAD_REQUEST);

        OrderStatus next;
        try { next = OrderStatus.valueOf(body.getStatus().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new ApiException("Invalid order status: " + body.getStatus(), HttpStatus.BAD_REQUEST); }

        String role = getLoggedInUserRole();
        OrderStatus cur = o.getStatus();

        if (next == OrderStatus.CANCELLED) {
            checkCancelPermission(o, cur, role);
        } else {
            if (!isValidTransition(cur, next))
                throw new ApiException("Invalid status transition from " + cur + " to " + next, HttpStatus.CONFLICT);
            if ((next == OrderStatus.ACCEPTED || next == OrderStatus.READY) && !role.equals("RESTAURANT"))
                throw new ApiException("Only restaurant can update status to " + next, HttpStatus.FORBIDDEN);
            if ((next == OrderStatus.PICKED_UP || next == OrderStatus.DELIVERED) && !role.equals("RIDER"))
                throw new ApiException("Only rider can update status to " + next, HttpStatus.FORBIDDEN);
            if (role.equals("RESTAURANT") && !getLoggedInRestaurantId().equals(o.getRestaurantId()))
                throw new ApiException("Access denied: This order does not belong to your restaurant", HttpStatus.FORBIDDEN);
            if (role.equals("RIDER") && (o.getRiderId() == null || !getLoggedInRiderId().equals(o.getRiderId())))
                throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);

            // Order can be accepted only after payment succeeds
            if (next == OrderStatus.ACCEPTED && !"succeeded".equalsIgnoreCase(o.getPaymentStatus()))
                throw new ApiException("Order cannot be accepted before payment succeeds", HttpStatus.CONFLICT);
        }

        o.setStatus(next);
        if (next == OrderStatus.ACCEPTED) o.setAcceptedAt(Instant.now());
        else if (next == OrderStatus.READY) {
            o.setReadyAt(Instant.now());
            orders.saveAndFlush(o);
            dispatchToNearestRider(o);
            return orderToMap(o);
        }
        else if (next == OrderStatus.PICKED_UP) o.setPickedUpAt(Instant.now());
        else if (next == OrderStatus.DELIVERED) o.setDeliveredAt(Instant.now());
        else if (next == OrderStatus.CANCELLED) o.setCancelledAt(Instant.now());

        return orderToMap(orders.saveAndFlush(o));
    }

    // Cancel rules
    private void checkCancelPermission(Order o, OrderStatus cur, String role) {
        if (cur == OrderStatus.DELIVERED || cur == OrderStatus.CANCELLED)
            throw new ApiException("Order cannot be cancelled from " + cur, HttpStatus.CONFLICT);

        switch (role) {
            case "ADMIN" -> { /* Admin can cancel anytime before delivered */ }
            case "CUSTOMER" -> {
                // Customer: PLACED to before DELIVERED
                if (!getLoggedInCustomerId().equals(o.getCustomerId()))
                    throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
            }
            case "RESTAURANT" -> {
                // Restaurant: PLACED to before PICKED_UP
                if (cur == OrderStatus.PICKED_UP)
                    throw new ApiException("Restaurant cannot cancel after pickup", HttpStatus.FORBIDDEN);
                if (!getLoggedInRestaurantId().equals(o.getRestaurantId()))
                    throw new ApiException("Access denied: This order does not belong to your restaurant", HttpStatus.FORBIDDEN);
            }
            case "RIDER" -> {
                // Rider: only after PICKED_UP and before DELIVERED
                if (cur != OrderStatus.PICKED_UP)
                    throw new ApiException("Rider can cancel only after pickup", HttpStatus.FORBIDDEN);
                if (o.getRiderId() == null || !getLoggedInRiderId().equals(o.getRiderId()))
                    throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
            }
            default -> throw new ApiException("Only customer, restaurant, rider or admin can cancel", HttpStatus.FORBIDDEN);
        }
    }

    public Map<String, Object> getOrderById(Long id) {
        return orderToMap(orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND)));
    }

    // Order summary with full timeline
    public Map<String, Object> getOrderSummary(Long id) {
        Order o = orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));
        Map<String, Object> m = orderToMap(o);
        m.put("createdAt", o.getCreatedAt());
        m.put("acceptedAt", o.getAcceptedAt());
        m.put("readyAt", o.getReadyAt());
        m.put("pickedUpAt", o.getPickedUpAt());
        m.put("deliveredAt", o.getDeliveredAt());
        m.put("cancelledAt", o.getCancelledAt());
        if (o.getCreatedAt() != null && o.getDeliveredAt() != null)
            m.put("totalTimeMinutes", Duration.between(o.getCreatedAt(), o.getDeliveredAt()).toMinutes());
        return m;
    }

    private void dispatchToNearestRider(Order o) {
        if (offers.findByOrderIdAndStatus(o.getId(), "PENDING").isPresent()) return;
        Restaurant restaurant = restaurants.findById(o.getRestaurantId()).orElse(null);
        if (restaurant == null || restaurant.getLat() == null || restaurant.getLng() == null) return;

        Point loc = new Point(restaurant.getLng(), restaurant.getLat());
        Circle area = new Circle(loc, new Distance(10, Metrics.KILOMETERS));
        var args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().sortAscending();
        GeoResults<RedisGeoCommands.GeoLocation<String>> nearby = redisTemplate.opsForGeo().radius(RIDER_GEO_KEY, area, args);
        if (nearby == null || nearby.getContent().isEmpty()) return;

        for (GeoResult<RedisGeoCommands.GeoLocation<String>> r : nearby) {
            Long riderId = Long.parseLong(r.getContent().getName());
            String last = redisTemplate.opsForValue().get(RIDER_LAST_SEEN_PREFIX + riderId);
            if (last == null || Duration.between(Instant.parse(last), Instant.now()).getSeconds() > 60) continue;
            long active = offers.countByRiderIdAndStatus(riderId, "PENDING")
                + orders.findAll().stream().filter(x -> riderId.equals(x.getRiderId()) && x.getStatus() == OrderStatus.PICKED_UP).count();
            if (active >= 2) continue;

            RiderOffer offer = new RiderOffer();
            offer.setOrderId(o.getId());
            offer.setRiderId(riderId);
            offer.setStatus("PENDING");
            offer.setCreatedAt(Instant.now());
            offer.setExpiresAt(Instant.now().plusSeconds(30));
            offers.save(offer);
            break;
        }
    }

    private User getLoggedInUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal()))
            throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
        return userRepo.findByEmail(auth.getName())
                .orElseThrow(() -> new ApiException("User not found from token", HttpStatus.UNAUTHORIZED));
    }
    private Long getLoggedInCustomerId() {
        User u = getLoggedInUser();
        return customerRepo.findByUserId(u.getId()).map(CustomerProfile::getId).orElse(u.getId());
    }
    private Long getLoggedInRestaurantId() {
        User u = getLoggedInUser();
        return restaurants.findByUserId(u.getId()).map(Restaurant::getId).orElse(u.getId());
    }
    private Long getLoggedInRiderId() {
        User u = getLoggedInUser();
        return riderRepo.findByUserId(u.getId()).map(RiderProfile::getId).orElse(u.getId());
    }
    private String getLoggedInUserRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null)
            return auth.getAuthorities().stream().findFirst()
                    .map(a -> a.getAuthority().replace("ROLE_", "")).orElse("");
        return "";
    }
    private boolean isValidTransition(OrderStatus cur, OrderStatus next) {
        return switch (cur) {
            case PLACED -> next == OrderStatus.ACCEPTED;
            case ACCEPTED -> next == OrderStatus.READY;
            case READY -> next == OrderStatus.PICKED_UP;
            case PICKED_UP -> next == OrderStatus.DELIVERED;
            default -> false;
        };
    }
    public static Map<String, Object> orderToMap(Order o) {
        Map<String, Object> m = new HashMap<>();
        m.put("order_id", o.getId());
        m.put("status", o.getStatus().name());
        m.put("customerId", o.getCustomerId());
        m.put("restaurantId", o.getRestaurantId());
        m.put("riderId", o.getRiderId());
        m.put("itemsJson", o.getItemsJson());
        m.put("paymentStatus", o.getPaymentStatus());
        m.put("deliveryLat", o.getDeliveryLat());
        m.put("deliveryLng", o.getDeliveryLng());
        m.put("deliveryAddress", o.getDeliveryAddress());
        m.put("totalAmount", o.getTotalAmount());
        m.put("createdAt", o.getCreatedAt());
        m.put("acceptedAt", o.getAcceptedAt());
        m.put("readyAt", o.getReadyAt());
        m.put("pickedUpAt", o.getPickedUpAt());
        m.put("deliveredAt", o.getDeliveredAt());
        m.put("cancelledAt", o.getCancelledAt());
        return m;
    }
}