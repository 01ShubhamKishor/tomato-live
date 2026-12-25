package com.tomato.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.PaymentRepository;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Payment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Map;

@Service
public class PaymentService {

    @Autowired private OrderRepository orders;
    @Autowired private PaymentRepository payments;

    @Value("${webhook.secret}")
    private String secret;

    private final ObjectMapper mapper = new ObjectMapper();

    @Transactional
    public Map<String, Object> handleWebhook(String signature, String rawBody) {
        // Verify signature: HMAC_SHA256(secret, rawBody) in hex
        if (signature == null || rawBody == null) {
            throw new ApiException("Invalid signature", HttpStatus.UNAUTHORIZED);
        }
        String received = signature.trim();
        if (received.startsWith("sha256=")) received = received.substring(7);
        String expected = hmacSHA256(rawBody, secret);
        boolean valid = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                received.toLowerCase().getBytes(StandardCharsets.UTF_8));
        if (!valid) {
            throw new ApiException("Invalid signature", HttpStatus.UNAUTHORIZED);
        }

        // Parse body
        JsonNode json;
        try {
            json = mapper.readTree(rawBody);
        } catch (Exception e) {
            throw new ApiException("Invalid JSON body", HttpStatus.BAD_REQUEST);
        }
        String paymentId = json.path("paymentId").asText(null);
        String status = json.path("status").asText(null);
        Long orderId = json.hasNonNull("orderId") ? json.get("orderId").asLong() : null;
        Double amount = json.hasNonNull("amount") ? json.get("amount").asDouble() : null;

        if (paymentId == null || orderId == null || status == null) {
            throw new ApiException("paymentId, orderId and status are required", HttpStatus.BAD_REQUEST);
        }

        // Idempotency: same paymentId will not be processed again
        if (payments.findByPaymentId(paymentId).isPresent()) {
            Order existing = orders.findById(orderId).orElse(null);
            return Map.of("message", "Already processed", "paymentId", paymentId,
                    "orderId", orderId,
                    "paymentStatus", existing != null ? existing.getPaymentStatus() : status);
        }

        Order order = orders.findById(orderId)
                .orElseThrow(() -> new ApiException("Order not found", HttpStatus.NOT_FOUND));

        // Amount must match order total
        if ("succeeded".equalsIgnoreCase(status) && amount != null
                && Math.abs(amount - order.getTotalAmount()) > 0.01) {
            throw new ApiException("Amount does not match order total", HttpStatus.BAD_REQUEST);
        }

        Payment p = new Payment();
        p.setPaymentId(paymentId);
        p.setOrderId(orderId);
        p.setStatus(status);
        p.setAmount(amount);
        p.setCreatedAt(Instant.now());
        payments.save(p);

        if ("succeeded".equalsIgnoreCase(status)) {
            order.setPaymentId(paymentId);
            order.setPaymentStatus("succeeded");
            // Order is accepted only after payment succeeds
            if (order.getStatus() == OrderStatus.PLACED) {
                order.setStatus(OrderStatus.ACCEPTED);
                order.setAcceptedAt(Instant.now());
            }
        } else if ("failed".equalsIgnoreCase(status)) {
            order.setPaymentId(paymentId);
            order.setPaymentStatus("failed");
            if (order.getStatus() == OrderStatus.PLACED) {
                order.setStatus(OrderStatus.CANCELLED);
                order.setCancelledAt(Instant.now());
            }
        } else {
            order.setPaymentStatus("PENDING");
        }
        orders.saveAndFlush(order);

        return Map.of("orderId", order.getId(),
                "orderStatus", order.getStatus().name(),
                "paymentStatus", order.getPaymentStatus(),
                "paymentId", paymentId);
    }

    private String hmacSHA256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new ApiException("Signature verification failed", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}