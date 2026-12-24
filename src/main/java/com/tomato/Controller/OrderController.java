package com.tomato.Controller;


import com.tomato.DTO.CreateOrderRequest;
import com.tomato.DTO.OrderStatusUpdateRequest;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderLocationRepository;
import com.tomato.Repository.RiderOfferRepository;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.RiderLocation;
import com.tomato.model.RiderOffer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    @Autowired OrderRepository orders;
    @Autowired RestaurantRepository restaurants;
    @Autowired RiderLocationRepository riderLocations;
    @Autowired RiderOfferRepository offers;
   

    // POST /api/orders - Order creation
    @PostMapping
    public ResponseEntity<?> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody CreateOrderRequest req) {

        // 1. Idempotency - Same key dobara aaya to naya ni banega, purana return hoga
        if (key != null && !key.isEmpty()) {
            var existing = orders.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                return ResponseEntity.ok(orderToMap(existing.get()));
            }
        }

        // 2. Validation -Same Error
        if (req.getCustomerId() == null || req.getRestaurantId() == null) {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
        }

        Order o = new Order();
        o.setCustomerId(req.getCustomerId());
        o.setRestaurantId(req.getRestaurantId());
        o.setItemsJson(req.getItemsJson() != null ? req.getItemsJson() : "[]");
        o.setTotalAmount(req.getTotalAmount() != null ? req.getTotalAmount() : 0.0);

        // Delivery snapshot - Customer ne bheja to wahi
        o.setDeliveryLat(req.getDeliveryLat());
        o.setDeliveryLng(req.getDeliveryLng());
        o.setDeliveryAddress(req.getDeliveryAddress());

        // Restaurant snapshot - getting fromRestaurant table
        var restOpt = restaurants.findById(req.getRestaurantId());
        if (restOpt.isPresent()) {
            o.setRestaurantLat(restOpt.get().getLat());
            o.setRestaurantLng(restOpt.get().getLng());
        } else {
            // Agar tester ne User id bheja hai to User id se dhoondo
            var byUser = restaurants.findByUserId(req.getRestaurantId());
            if (byUser.isPresent()) {
                o.setRestaurantLat(byUser.get().getLat());
                o.setRestaurantLng(byUser.get().getLng());
                o.setRestaurantId(byUser.get().getId());
            }
        }

        o.setIdempotencyKey(key);
        o.setStatus(OrderStatus.PLACED);
        o.setPaymentStatus("PENDING");
        orders.save(o);

        return ResponseEntity.status(201).body(orderToMap(o));
    }

 // PATCH /api/orders/{id}/status - Status aage badhao - Role check ke saath
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(@PathVariable Long id, @RequestBody OrderStatusUpdateRequest body) {
        var opt = orders.findById(id);
        if (opt.isEmpty()) return ResponseEntity.status(404).body(Map.of("error", "Order not found"));

        Order o = opt.get();
        OrderStatus next;
        try {
            next = OrderStatus.valueOf(body.getStatus());
        } catch (Exception e) {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
        }

        // 1. Transition check - Galat hoga to 409
        if (!isValid(o.getStatus(), next)) {
            return ResponseEntity.status(409).body(Map.of("error", "Invalid status transition from " + o.getStatus() + " to " + next));
        }

        // 2. Role check - Kaun kya kar sakta hai
        String role = "";
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            role = auth.getAuthorities().stream().findFirst().map(a -> a.getAuthority()).orElse("");
            // ROLE_RESTAURANT -> RESTAURANT bana de, taaki compare karna easy ho
            role = role.replace("ROLE_", "");
        }

        // PLACED -> ACCEPTED / READY sirf RESTAURANT kar sakta hai
        if ((next == OrderStatus.ACCEPTED || next == OrderStatus.READY) && !role.equals("RESTAURANT")) {
            return ResponseEntity.status(403).body(Map.of("error", "Only restaurant can do " + next));
        }

        // READY -> PICKED_UP / DELIVERED sirf RIDER kar sakta hai
        if ((next == OrderStatus.PICKED_UP || next == OrderStatus.DELIVERED) && !role.equals("RIDER")) {
            return ResponseEntity.status(403).body(Map.of("error", "Only rider can do " + next));
        }

        // CANCELLED sirf CUSTOMER ya RESTAURANT kar sakta hai
        if (next == OrderStatus.CANCELLED && !(role.equals("CUSTOMER") || role.equals("RESTAURANT"))) {
            return ResponseEntity.status(403).body(Map.of("error", "Only customer or restaurant can cancel"));
        }

        o.setStatus(next);
        if (next == OrderStatus.ACCEPTED) o.setAcceptedAt(Instant.now());
        if (next == OrderStatus.READY) {
            o.setReadyAt(Instant.now());
            orders.save(o);
            // READY hote hi sabse paas wale rider ko offer bhejo
            dispatchToNearestRider(o);
            return ResponseEntity.ok(orderToMap(o));
        }
        if (next == OrderStatus.PICKED_UP) o.setPickedUpAt(Instant.now());
        if (next == OrderStatus.DELIVERED) o.setDeliveredAt(Instant.now());

        orders.save(o);
        return ResponseEntity.ok(orderToMap(o));
    }
    
    @GetMapping("/{id}")
    public ResponseEntity<?> get(@PathVariable Long id) {
        var o = orders.findById(id);
        if (o.isEmpty()) return ResponseEntity.status(404).body(Map.of("error", "Order not found"));
        return ResponseEntity.ok(orderToMap(o.get()));
    }

   
    private boolean isValid(OrderStatus cur, OrderStatus next) {
        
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
        m.put("totalAmount", o.getTotalAmount());
        return m;
    }
    //helping function for nearest rider finding
 // M4 - Dispatch - Sabse paas wala khaali rider dhoondo
    private void dispatchToNearestRider(Order o) {
        // 1. Pehle check kar - Kya is order ka koi PENDING offer pehle se hai? Agar hai to naya mat banao - Niyam 1
        if (offers.findByOrderIdAndStatus(o.getId(), "PENDING").isPresent()) return;

        // 2. Saare rider ki location lo
        var allLocs = riderLocations.findAll();
        RiderLocation best = null;
        double bestDist = Double.MAX_VALUE;

        for (RiderLocation loc : allLocs) {
            // 60 sec wala OFFLINE check - OFFLINE rider ko offer mat bhejo
            long secAgo = java.time.Duration.between(loc.getUpdatedAt(), Instant.now()).getSeconds();
            if (secAgo > 60) {
            	continue;
            }

            // 3. Capacity check - Is rider ke paas pehle se 2 PENDING offer to nahi hain? - Niyam 2
            long active = offers.countByRiderIdAndStatus(loc.getRiderId(), "PENDING");
            // Aur is rider ke paas kitne PICKED_UP order hain, wo bhi check karo
            long pickedUp = orders.findAll().stream()
                .filter(ord -> loc.getRiderId().equals(ord.getRiderId()) && ord.getStatus() == OrderStatus.PICKED_UP)
                .count();
            if (active + pickedUp >= 2) continue; // Capacity full hai, isko skip karo

            // 4. Distance nikalo - Restaurant se Rider kitna door hai
            double d = Math.sqrt(Math.pow(loc.getLat() - o.getRestaurantLat(), 2) + Math.pow(loc.getLng() - o.getRestaurantLng(), 2));
            if (d < bestDist) {
                bestDist = d;
                best = loc;
            }
        }

        if (best == null) return; // Koi rider khaali nahi hai, offer nahi banega

        // 5. Offer banao - 30 sec ke liye
        RiderOffer offer = new RiderOffer();
        offer.setOrderId(o.getId());
        offer.setRiderId(best.getRiderId());
        offer.setStatus("PENDING");
        offer.setCreatedAt(Instant.now());
        offer.setExpiresAt(Instant.now().plusSeconds(30));
        offers.save(offer);
    }
}