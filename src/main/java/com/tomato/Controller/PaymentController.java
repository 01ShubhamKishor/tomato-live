package com.tomato.Controller;

import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.PaymentRepository;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Payment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;

    // Secret - Tester ko yahi chahiye
    private static final String SECRET = "whsec_aiopen_r2_test";

    // POST /api/payments/webhook - Payment gateway yahan bhejega
    @PostMapping("/webhook")
    public ResponseEntity<?> webhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody String rawBody) {

        // 1. Signature check - Nakli ho to reject
        // Signature = HMAC_SHA256(secret, rawBody) ka hex
        String expected = hmacSHA256(rawBody, SECRET);
        if (signature == null || !signature.equals(expected)) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid signature"));
        }

        // 2. Body se data nikalo - Simple JSON parse, bina DTO ke kyunki rawBody chahiye signature ke liye
        // Body aisa aayega: {"paymentId":"pay_123","orderId":1,"status":"succeeded","amount":500}
        String paymentId = extract(rawBody, "paymentId");
        String status = extract(rawBody, "status");
        Long orderId = null;
        try { orderId = Long.parseLong(extract(rawBody, "orderId")); } catch (Exception e) {}
        Double amount = 0.0;
        try { amount = Double.parseDouble(extract(rawBody, "amount")); } catch (Exception e) {}

        if (paymentId == null || orderId == null) {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
        }

        // 3. Idempotency - Ek hi payment dobara aaye to dobara process mat karo
        if (payments.findByPaymentId(paymentId).isPresent()) {
            return ResponseEntity.ok(Map.of("message", "Already processed", "paymentId", paymentId));
        }

        // 4. Payment save karo
        Payment p = new Payment();
        p.setPaymentId(paymentId);
        p.setOrderId(orderId);
        p.setStatus(status);
        p.setAmount(amount);
        p.setCreatedAt(Instant.now());
        payments.save(p);

        // 5. Order ka status badlo - Sirf succeeded hoga tabhi ACCEPTED hoga
        var orderOpt = orders.findById(orderId);
        if (orderOpt.isPresent()) {
            Order o = orderOpt.get();
            if ("succeeded".equals(status)) {
                o.setPaymentStatus("PAID");
                // Sirf PLACED wala order hi ACCEPTED hoga
                if (o.getStatus() == OrderStatus.PLACED) {
                    o.setStatus(OrderStatus.ACCEPTED);
                    o.setAcceptedAt(Instant.now());
                }
            } else if ("failed".equals(status)) {
                o.setPaymentStatus("FAILED");
                // Failed hua to order CANCEL kar do
                if (o.getStatus() == OrderStatus.PLACED) {
                    o.setStatus(OrderStatus.CANCELLED);
                }
            } else {
                o.setPaymentStatus("PENDING");
            }
            orders.save(o);
            return ResponseEntity.ok(Map.of("orderId", o.getId(), "orderStatus", o.getStatus().name(), "paymentStatus", o.getPaymentStatus()));
        }

        return ResponseEntity.ok(Map.of("message", "Payment recorded, order not found"));
    }

    // HMAC SHA256 banane ka function
    private String hmacSHA256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(key);
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // Chhota sa JSON parser - {"key":"value"} se value nikalne ke liye
    private String extract(String json, String key) {
        try {
            String search = "\"" + key + "\"";
            int idx = json.indexOf(search);
            if (idx == -1) return null;
            int colon = json.indexOf(":", idx + search.length());
            int start = colon + 1;
            while (start < json.length() && (json.charAt(start) == ' ' || json.charAt(start) == '"')) {
                if (json.charAt(start) == '"') { start++; break; }
                start++;
            }
            int end = start;
            while (end < json.length() && json.charAt(end) != '"' && json.charAt(end) != ',' && json.charAt(end) != '}') end++;
            return json.substring(start, end).trim();
        } catch (Exception e) { return null; }
    }
}