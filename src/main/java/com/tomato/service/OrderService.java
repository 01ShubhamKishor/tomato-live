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
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

        String role = getLoggedInUserRole();
        if (role.equals("CUSTOMER") == false) {
            throw new ApiException("Only customer can place order", HttpStatus.FORBIDDEN);
        }

        Long customerId = getLoggedInCustomerId();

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

        Restaurant restaurant = null;
        Optional<Restaurant> byId = restaurants.findById(req.getRestaurantId());
        if (byId.isPresent()) {
            restaurant = byId.get();
        } else {
            Optional<Restaurant> byUserId = restaurants.findByUserId(req.getRestaurantId());
            if (byUserId.isPresent()) {
                restaurant = byUserId.get();
            }
        }
        if (restaurant == null) {
            throw new ApiException("Restaurant not found", HttpStatus.NOT_FOUND);
        }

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

        Order saved = orders.saveAndFlush(o);
        return orderToMap(saved);
    }

    @Transactional
    public Map<String, Object> updateOrderStatus(Long id, OrderStatusUpdateRequest body) {

        Optional<Order> found = orders.findById(id);
        if (found.isPresent() == false) {
            throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
        }
        Order o = found.get();

        if (body.getStatus() == null || body.getStatus().isBlank()) {
            throw new ApiException("Status is required", HttpStatus.BAD_REQUEST);
        }

        OrderStatus next = null;
        try {
            next = OrderStatus.valueOf(body.getStatus().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ApiException("Invalid order status: " + body.getStatus(), HttpStatus.BAD_REQUEST);
        }

        String role = getLoggedInUserRole();
        OrderStatus cur = o.getStatus();

        if (next == OrderStatus.CANCELLED) {
            checkCancelPermission(o, cur, role);
        } else {
            if (isValidTransition(cur, next) == false) {
                throw new ApiException("Invalid status transition from " + cur + " to " + next, HttpStatus.CONFLICT);
            }
            if (next == OrderStatus.ACCEPTED || next == OrderStatus.READY) {
                if (role.equals("RESTAURANT") == false) {
                    throw new ApiException("Only restaurant can update status to " + next, HttpStatus.FORBIDDEN);
                }
            }
            if (next == OrderStatus.PICKED_UP || next == OrderStatus.DELIVERED) {
                if (role.equals("RIDER") == false) {
                    throw new ApiException("Only rider can update status to " + next, HttpStatus.FORBIDDEN);
                }
            }
            if (role.equals("RESTAURANT")) {
                if (getLoggedInRestaurantId().equals(o.getRestaurantId()) == false) {
                    throw new ApiException("Access denied: This order does not belong to your restaurant", HttpStatus.FORBIDDEN);
                }
            }
            if (role.equals("RIDER")) {
                if (o.getRiderId() == null) {
                    throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
                }
                if (getLoggedInRiderId().equals(o.getRiderId()) == false) {
                    throw new ApiException("Access denied: This order is not assigned to you", HttpStatus.FORBIDDEN);
                }
            }
            if (next == OrderStatus.ACCEPTED) {
                if (o.getPaymentStatus() == null || o.getPaymentStatus().equalsIgnoreCase("succeeded") == false) {
                    throw new ApiException("Order cannot be accepted before payment succeeds", HttpStatus.CONFLICT);
                }
            }
        }

        o.setStatus(next);

        if (next == OrderStatus.ACCEPTED) {
            o.setAcceptedAt(Instant.now());
        }
        if (next == OrderStatus.READY) {
            o.setReadyAt(Instant.now());
            orders.saveAndFlush(o);
            dispatchToNearestRider(o);
            return orderToMap(o);
        }
        if (next == OrderStatus.PICKED_UP) {
            o.setPickedUpAt(Instant.now());
        }
        if (next == OrderStatus.DELIVERED) {
            o.setDeliveredAt(Instant.now());
        }
        if (next == OrderStatus.CANCELLED) {
            o.setCancelledAt(Instant.now());
            Optional<RiderOffer> pending = offers.findByOrderIdAndStatus(o.getId(), "PENDING");
            if (pending.isPresent()) {
                RiderOffer off = pending.get();
                off.setStatus("EXPIRED");
                offers.save(off);
            }
        }

        Order saved = orders.saveAndFlush(o);
        return orderToMap(saved);
    }

    private void checkCancelPermission(Order o, OrderStatus cur, String role) {

        if (cur == OrderStatus.DELIVERED || cur == OrderStatus.CANCELLED) {
            throw new ApiException("Order cannot be cancelled from " + cur, HttpStatus.CONFLICT);
        }

        if (role.equals("ADMIN")) {
            return;
        }

        if (role.equals("CUSTOMER")) {
            if (cur == OrderStatus.PICKED_UP) {
                throw new ApiException("Customer cannot cancel after pickup", HttpStatus.FORBIDDEN);
            }
            if (getLoggedInCustomerId().equals(o.getCustomerId()) == false) {
                throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
            }
            return;
        }

        if (role.equals("RESTAURANT")) {
            if (cur == OrderStatus.PICKED_UP) {
                throw new ApiException("Restaurant cannot cancel after pickup", HttpStatus.FORBIDDEN);
            }
            if (getLoggedInRestaurantId().equals(o.getRestaurantId()) == false) {
                throw new ApiException("Access denied: This order does not belong to your restaurant", HttpStatus.FORBIDDEN);
            }
            return;
        }

        if (role.equals("RIDER")) {
            if (cur != OrderStatus.PICKED_UP) {
                throw new ApiException("Rider can cancel only after pickup", HttpStatus.FORBIDDEN);
            }
            if (o.getRiderId() == null || getLoggedInRiderId().equals(o.getRiderId()) == false) {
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
        Order o = found.get();
        checkOrderAccess(o);
        return orderToMap(o);
    }

    public Map<String, Object> getOrderSummary(Long id) {
        Optional<Order> found = orders.findById(id);
        if (found.isPresent() == false) {
            throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
        }
        Order o = found.get();
        checkOrderAccess(o);
        Map<String, Object> m = orderToMap(o);
        if (o.getCreatedAt() != null && o.getDeliveredAt() != null) {
            long minutes = Duration.between(o.getCreatedAt(), o.getDeliveredAt()).toMinutes();
            m.put("totalTimeMinutes", minutes);
        }
        return m;
    }

    private void checkOrderAccess(Order o) {
        String role = getLoggedInUserRole();
        boolean allowed = false;

        if (role.equals("ADMIN")) {
            allowed = true;
        }
        if (role.equals("CUSTOMER")) {
            if (getLoggedInCustomerId().equals(o.getCustomerId())) {
                allowed = true;
            }
        }
        if (role.equals("RESTAURANT")) {
            if (getLoggedInRestaurantId().equals(o.getRestaurantId())) {
                allowed = true;
            }
        }
        if (role.equals("RIDER")) {
            if (o.getRiderId() != null && getLoggedInRiderId().equals(o.getRiderId())) {
                allowed = true;
            }
        }

        if (allowed == false) {
            throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
        }
    }

    private void dispatchToNearestRider(Order o) {

        Optional<RiderOffer> pending = offers.findByOrderIdAndStatus(o.getId(), "PENDING");
        if (pending.isPresent()) {
            return;
        }

        Optional<Restaurant> found = restaurants.findById(o.getRestaurantId());
        if (found.isPresent() == false) {
            return;
        }
        Restaurant restaurant = found.get();
        if (restaurant.getLat() == null || restaurant.getLng() == null) {
            return;
        }

        Point loc = new Point(restaurant.getLng(), restaurant.getLat());
        Circle area = new Circle(loc, new Distance(10, Metrics.KILOMETERS));
        RedisGeoCommands.GeoRadiusCommandArgs args =
                RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs().includeDistance().sortAscending();
        GeoResults<RedisGeoCommands.GeoLocation<String>> nearby =
                redisTemplate.opsForGeo().radius(RIDER_GEO_KEY, area, args);

        if (nearby == null || nearby.getContent().isEmpty()) {
            return;
        }

        List<OrderStatus> activeStatuses = new ArrayList<OrderStatus>();
        activeStatuses.add(OrderStatus.READY);
        activeStatuses.add(OrderStatus.PICKED_UP);

        for (GeoResult<RedisGeoCommands.GeoLocation<String>> r : nearby) {

            Long riderId = Long.parseLong(r.getContent().getName());

            String last = redisTemplate.opsForValue().get(RIDER_LAST_SEEN_PREFIX + riderId);
            if (last == null) {
                continue;
            }
            long seconds = Duration.between(Instant.parse(last), Instant.now()).getSeconds();
            if (seconds > 60) {
                continue;
            }

            long pendingCount = offers.countByRiderIdAndStatus(riderId, "PENDING");
            long activeCount = orders.countByRiderIdAndStatusIn(riderId, activeStatuses);
            long active = pendingCount + activeCount;

            int capacity = 2;
            Optional<RiderProfile> profile = riderRepo.findById(riderId);
            if (profile.isPresent()) {
                capacity = profile.get().getCapacity();
            }

            if (active >= capacity) {
                continue;
            }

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
        if (auth == null || auth.isAuthenticated() == false) {
            throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
        }
        if (auth.getPrincipal().equals("anonymousUser")) {
            throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
        }
        Optional<User> found = userRepo.findByEmail(auth.getName());
        if (found.isPresent() == false) {
            throw new ApiException("User not found from token", HttpStatus.UNAUTHORIZED);
        }
        return found.get();
    }

    private Long getLoggedInCustomerId() {
        User u = getLoggedInUser();
        Optional<CustomerProfile> found = customerRepo.findByUserId(u.getId());
        if (found.isPresent()) {
            return found.get().getId();
        }
        return u.getId();
    }

    private Long getLoggedInRestaurantId() {
        User u = getLoggedInUser();
        Optional<Restaurant> found = restaurants.findByUserId(u.getId());
        if (found.isPresent()) {
            return found.get().getId();
        }
        return u.getId();
    }

    private Long getLoggedInRiderId() {
        User u = getLoggedInUser();
        Optional<RiderProfile> found = riderRepo.findByUserId(u.getId());
        if (found.isPresent()) {
            return found.get().getId();
        }
        return u.getId();
    }

    private String getLoggedInUserRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return "";
        }
        for (GrantedAuthority a : auth.getAuthorities()) {
            String name = a.getAuthority();
            name = name.replace("ROLE_", "");
            return name;
        }
        return "";
    }

    private boolean isValidTransition(OrderStatus cur, OrderStatus next) {
        if (cur == OrderStatus.PLACED && next == OrderStatus.ACCEPTED) {
            return true;
        }
        if (cur == OrderStatus.ACCEPTED && next == OrderStatus.READY) {
            return true;
        }
        if (cur == OrderStatus.READY && next == OrderStatus.PICKED_UP) {
            return true;
        }
        if (cur == OrderStatus.PICKED_UP && next == OrderStatus.DELIVERED) {
            return true;
        }
        return false;
    }

    public static Map<String, Object> orderToMap(Order o) {
        Map<String, Object> m = new HashMap<String, Object>();
        m.put("id", o.getId());
        m.put("order_id", o.getId());
        m.put("status", o.getStatus().name());
        m.put("total", o.getTotalAmount());
        m.put("totalAmount", o.getTotalAmount());
        m.put("customerId", o.getCustomerId());
        m.put("restaurantId", o.getRestaurantId());
        m.put("riderId", o.getRiderId());
        m.put("itemsJson", o.getItemsJson());
        m.put("paymentStatus", o.getPaymentStatus());
        m.put("deliveryLat", o.getDeliveryLat());
        m.put("deliveryLng", o.getDeliveryLng());
        m.put("deliveryAddress", o.getDeliveryAddress());
        m.put("createdAt", o.getCreatedAt());
        m.put("acceptedAt", o.getAcceptedAt());
        m.put("readyAt", o.getReadyAt());
        m.put("pickedUpAt", o.getPickedUpAt());
        m.put("deliveredAt", o.getDeliveredAt());
        m.put("cancelledAt", o.getCancelledAt());
        return m;
    }
}