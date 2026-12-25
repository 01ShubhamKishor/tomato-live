package com.tomato.service;
import com.tomato.DTO.SupportRequest;
import com.tomato.Repository.OrderRepository;
import com.tomato.model.Order;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class SupportService {

    @Autowired private OrderRepository orders;
    @Autowired private StringRedisTemplate redis;

    // Tool 1: get real order data from DB
    public Order getOrderTool(Long orderId) {
        return orders.findById(orderId).orElse(null);
    }

    // Tool 2: get real rider location from Redis
    public Map<String, Object> getRiderLocationTool(Order o) {
        Map<String, Object> m = new HashMap<>();
        if (o.getRiderId() == null) {
            m.put("riderStatus", "NOT_ASSIGNED");
            return m;
        }
        List<Point> pos = redis.opsForGeo().position("riders:geo", String.valueOf(o.getRiderId()));
        String last = redis.opsForValue().get("rider:last_seen:" + o.getRiderId());
        long sec = last == null ? 999 : Duration.between(Instant.parse(last), Instant.now()).getSeconds();
        m.put("riderStatus", sec > 60 ? "OFFLINE" : "ONLINE");
        if (pos != null && !pos.isEmpty() && pos.get(0) != null) {
            double lat = pos.get(0).getY(), lng = pos.get(0).getX();
            double dist = distance(lat, lng, o.getDeliveryLat(), o.getDeliveryLng());
            m.put("riderLat", lat);
            m.put("riderLng", lng);
            m.put("distanceKm", Math.round(dist * 100) / 100.0);
            m.put("etaMinutes", Math.round(dist / 30 * 60 * 10) / 10.0);
        }
        return m;
    }

    // Tool 3: classify delay reason for ops from real timestamps
    public String classifyDelayTool(Order o) {
        Instant now = Instant.now();
        return switch (o.getStatus()) {
            case PLACED -> "PENDING".equalsIgnoreCase(o.getPaymentStatus())
                    || "failed".equalsIgnoreCase(o.getPaymentStatus())
                    ? "PAYMENT_PENDING" : "RESTAURANT_NOT_ACCEPTED";
            case ACCEPTED -> o.getAcceptedAt() != null
                    && Duration.between(o.getAcceptedAt(), now).toMinutes() > 15
                    ? "RESTAURANT_DELAY" : "ON_TIME";
            case READY -> {
                if (o.getRiderId() == null) {
                    yield o.getReadyAt() != null
                            && Duration.between(o.getReadyAt(), now).toMinutes() > 5
                            ? "NO_RIDER_AVAILABLE" : "WAITING_FOR_RIDER";
                }
                yield "WAITING_FOR_PICKUP";
            }
            case PICKED_UP -> o.getPickedUpAt() != null
                    && Duration.between(o.getPickedUpAt(), now).toMinutes() > 20
                    ? "RIDER_DELAY" : "ON_TIME";
            case DELIVERED -> "DELIVERED";
            case CANCELLED -> "CANCELLED";
        };
    }

    public Map<String, Object> ask(SupportRequest req) {
        Map<String, Object> res = new HashMap<>();
        if (req.getOrderId() == null) {
            res.put("answer", "Please share your orderId so I can check the real status.");
            return res;
        }

        Order o = getOrderTool(req.getOrderId());
        if (o == null) {
            res.put("orderId", req.getOrderId());
            res.put("answer", "I could not find order #" + req.getOrderId() + " in our system. Please check the orderId.");
            return res;
        }

        String delayCode = classifyDelayTool(o);
        Map<String, Object> rider = getRiderLocationTool(o);
        String q = req.getQuestion() != null ? req.getQuestion().toLowerCase() : "";

        String answer;
        if (q.contains("late") || q.contains("der") || q.contains("why") || q.contains("kyu") || q.contains("kyon")) {
            answer = "Your order #" + o.getId() + " is " + o.getStatus().name()
                    + ". Delay reason: " + delayCode + "."
                    + (rider.containsKey("etaMinutes") ? " ETA is " + rider.get("etaMinutes") + " minutes." : "");
        } else {
            // Where is my order, and every other question: answer only from real data
            answer = switch (o.getStatus()) {
                case PLACED -> "Your order #" + o.getId() + " is PLACED. Payment status is " + o.getPaymentStatus() + ".";
                case ACCEPTED -> "Your order #" + o.getId() + " is ACCEPTED and being prepared at the restaurant.";
                case READY -> o.getRiderId() == null
                        ? "Your order #" + o.getId() + " is READY. A rider is not assigned yet."
                        : "Your order #" + o.getId() + " is READY and assigned to rider #" + o.getRiderId() + ".";
                case PICKED_UP -> "Your order #" + o.getId() + " is PICKED_UP by rider #" + o.getRiderId()
                        + (rider.containsKey("etaMinutes") ? ". ETA is " + rider.get("etaMinutes") + " minutes." : ".");
                case DELIVERED -> "Your order #" + o.getId() + " is DELIVERED.";
                case CANCELLED -> "Your order #" + o.getId() + " is CANCELLED. Payment status is " + o.getPaymentStatus() + ".";
            };
        }

        res.put("orderId", o.getId());
        res.put("status", o.getStatus().name());
        res.put("paymentStatus", o.getPaymentStatus());
        res.put("riderId", o.getRiderId());
        res.put("delayReason", delayCode);
        res.put("delayReasonCode", delayCode);
        res.putAll(rider);
        res.put("answer", answer);
        return res;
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