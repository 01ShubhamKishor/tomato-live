package com.tomato.Controller;

import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Order;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/orders")
public class TrackController {

    @Autowired private OrderRepository orders;
    @Autowired private StringRedisTemplate redis;
    @Autowired private UserRepository userRepo;
    @Autowired private CustomerProfileRepository customerRepo;
    @Autowired private RestaurantRepository restaurantRepo;
    @Autowired private RiderProfileRepository riderRepo;

    private final ExecutorService executor = Executors.newCachedThreadPool();

    @GetMapping(value = "/{id}/track", produces = "text/event-stream")
    public SseEmitter track(@PathVariable Long id) {
        Order order = orders.findById(id)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));
        checkAccess(order);

        SseEmitter emitter = new SseEmitter(0L);
        executor.execute(() -> {
            try {
                while (true) {
                    Order o = orders.findById(id).orElseThrow();
                    Map<String, Object> data = new HashMap<>();
                    data.put("orderId", o.getId());
                    data.put("status", o.getStatus().name());
                    data.put("riderId", o.getRiderId());

                    if (o.getRiderId() != null) {
                        List<Point> pos = redis.opsForGeo().position("riders:geo", String.valueOf(o.getRiderId()));
                        String last = redis.opsForValue().get("rider:last_seen:" + o.getRiderId());
                        if (pos != null && !pos.isEmpty() && pos.get(0) != null) {
                            double lat = pos.get(0).getY();
                            double lng = pos.get(0).getX();
                            long sec = last == null ? 999
                                    : Duration.between(Instant.parse(last), Instant.now()).getSeconds();
                            double dist = distance(lat, lng, o.getDeliveryLat(), o.getDeliveryLng());
                            data.put("riderLat", lat);
                            data.put("riderLng", lng);
                            data.put("riderStatus", sec > 60 ? "OFFLINE" : "ONLINE");
                            data.put("distanceKm", Math.round(dist * 100) / 100.0);
                            data.put("etaMinutes", Math.round(dist / 30 * 60 * 10) / 10.0);
                        } else {
                            data.put("riderStatus", "OFFLINE");
                        }
                    } else {
                        data.put("riderStatus", "NOT_ASSIGNED");
                    }

                    emitter.send(SseEmitter.event().name("location").data(data));
                    if (o.getStatus().name().equals("DELIVERED") || o.getStatus().name().equals("CANCELLED")) break;
                    Thread.sleep(5000);
                }
                emitter.complete();
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    private void checkAccess(Order o) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new ApiException("Unauthorized: Please login first", HttpStatus.UNAUTHORIZED);
        }
        String role = auth.getAuthorities().stream().findFirst()
                .map(a -> a.getAuthority().replace("ROLE_", "")).orElse("");
        if (role.equals("ADMIN")) return;

        User user = userRepo.findByEmail(auth.getName())
                .orElseThrow(() -> new ApiException("User not found", HttpStatus.UNAUTHORIZED));

        boolean allowed = switch (role) {
            case "CUSTOMER" -> customerRepo.findByUserId(user.getId())
                    .map(CustomerProfile::getId).orElse(user.getId()).equals(o.getCustomerId());
            case "RESTAURANT" -> restaurantRepo.findByUserId(user.getId())
                    .map(Restaurant::getId).orElse(user.getId()).equals(o.getRestaurantId());
            case "RIDER" -> o.getRiderId() != null && riderRepo.findByUserId(user.getId())
                    .map(RiderProfile::getId).orElse(user.getId()).equals(o.getRiderId());
            default -> false;
        };
        if (!allowed) throw new ApiException("Access denied: This order does not belong to you", HttpStatus.FORBIDDEN);
    }

    private double distance(double lat1, double lng1, double lat2, double lng2) {
        double R = 6371;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}