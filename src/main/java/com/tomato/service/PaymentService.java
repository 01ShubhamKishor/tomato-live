package com.tomato.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.PaymentRepository;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.Payment;

@Service
public class PaymentService {

	@Autowired
	private OrderRepository orders;

	@Autowired
	private PaymentRepository payments;

	@Value("${webhook.secret}")
	private String secret;

	private ObjectMapper mapper = new ObjectMapper();

	@Transactional
	public synchronized Map<String, Object> handleWebhook(String signature, String rawBody) {

		// Step 1: Check signature, is this request really from payment gateway?
		if (signature == null || rawBody == null) {
			throw new ApiException("Invalid signature", HttpStatus.UNAUTHORIZED);
		}

		String receivedSignature = signature.trim();
		String signedData = rawBody;

		// Brief format: t=<unix seconds>,v1=<hex signature of "<t>.<raw body>">
		if (receivedSignature.contains("v1=")) {
			String timestamp = "";
			String[] parts = receivedSignature.split(",");
			for (int i = 0; i < parts.length; i++) {
				String part = parts[i].trim();
				if (part.startsWith("t=")) {
					timestamp = part.substring(2);
				}
				if (part.startsWith("v1=")) {
					receivedSignature = part.substring(3);
				}
			}
			signedData = timestamp + "." + rawBody;

			// Reject replayed webhooks signed long ago
			try {
				long t = Long.parseLong(timestamp);
				long now = Instant.now().getEpochSecond();
				if (Math.abs(now - t) > 300) {
					throw new ApiException("Webhook timestamp too old", HttpStatus.UNAUTHORIZED);
				}
			} catch (NumberFormatException e) {
				throw new ApiException("Invalid signature", HttpStatus.UNAUTHORIZED);
			}
		} else if (receivedSignature.startsWith("sha256=")) {
			receivedSignature = receivedSignature.substring(7);
		}
		receivedSignature = receivedSignature.toLowerCase();

		String correctSignature = makeSignature(signedData);

		boolean signatureOk = MessageDigest.isEqual(correctSignature.getBytes(StandardCharsets.UTF_8),
				receivedSignature.getBytes(StandardCharsets.UTF_8));

		if (signatureOk == false) {
			throw new ApiException("Invalid signature", HttpStatus.UNAUTHORIZED);
		}

		// Step 2: Read values from JSON body
		// Brief body: {"id": "...", "type": "payment.succeeded", "data": {"order_id":
		// 1, "amount": 500}}
		JsonNode json = null;
		try {
			json = mapper.readTree(rawBody);
		} catch (Exception e) {
			throw new ApiException("Invalid JSON body", HttpStatus.BAD_REQUEST);
		}

		String paymentId = getStringValue(json, "paymentId", "id");
		String status = getStringValue(json, "status", "type");
		Long orderId = getLongValue(json, "orderId", "order_id");
		Double amount = getDoubleValue(json, "amount", "totalAmount");

		// Brief format keeps order_id and amount inside "data"
		if (json.hasNonNull("data")) {
			JsonNode data = json.get("data");
			if (orderId == null) {
				orderId = getLongValue(data, "order_id", "orderId");
			}
			if (amount == null) {
				amount = getDoubleValue(data, "amount", "total");
			}
			if (paymentId == null) {
				paymentId = getStringValue(data, "payment_id", "paymentId");
			}
		}

		// Convert type like payment.succeeded to succeeded
		if (status != null && status.contains(".")) {
			int dotIndex = status.lastIndexOf(".");
			status = status.substring(dotIndex + 1);
		}

		if (paymentId == null || orderId == null || status == null) {
			throw new ApiException("paymentId, orderId and status are required", HttpStatus.BAD_REQUEST);
		}

		String paymentStatus = status.toLowerCase();

		// Step 3: Find the order
		Optional<Order> foundOrder = orders.findById(orderId);
		if (foundOrder.isPresent() == false) {
			throw new ApiException("Order not found", HttpStatus.NOT_FOUND);
		}
		Order order = foundOrder.get();

		// Step 4: If this payment already finished, do not process again
		// This also stops replayed webhooks, same event id comes again
		Optional<Payment> foundPayment = payments.findByPaymentId(paymentId);
		Payment payment = null;

		if (foundPayment.isPresent()) {
			payment = foundPayment.get();
			String oldStatus = payment.getStatus();

			if (oldStatus != null) {
				oldStatus = oldStatus.toLowerCase();
			} else {
				oldStatus = "";
			}

			if (oldStatus.equals(paymentStatus) || oldStatus.equals("succeeded") || oldStatus.equals("failed")) {
				Map<String, Object> response = makeResponse(order, paymentId);
				response.put("message", "Already processed");
				return response;
			}
			// Old status was pending, now new status came, so continue below
		}

		// Step 5: If payment succeeded, amount must match order total
		if (paymentStatus.equals("succeeded")) {
			if (amount == null) {
				throw new ApiException("Amount is required", HttpStatus.BAD_REQUEST);
			}
			double difference = Math.abs(amount - order.getTotalAmount());
			if (difference > 0.01) {
				throw new ApiException("Amount does not match order total", HttpStatus.BAD_REQUEST);
			}
		}

		// Step 6: Save payment in database
		if (payment == null) {
			payment = new Payment();
			payment.setPaymentId(paymentId);
			payment.setOrderId(orderId);
			payment.setCreatedAt(Instant.now());
		}
		payment.setStatus(paymentStatus);
		payment.setAmount(amount);
		payments.saveAndFlush(payment);

		// Step 7: Update order according to payment result
		// Payment only updates paymentStatus, never the order status.
		// The restaurant moves it to ACCEPTED, and only after payment succeeds.
		if (paymentStatus.equals("succeeded")) {
			order.setPaymentId(paymentId);
			order.setPaymentStatus("succeeded");
		} else if (paymentStatus.equals("failed")) {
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

		// Step 8: Send response
		Map<String, Object> response = makeResponse(order, paymentId);
		return response;
	}

	private Map<String, Object> makeResponse(Order order, String paymentId) {
		Map<String, Object> response = new HashMap<String, Object>();
		response.put("orderId", order.getId());
		response.put("order_id", order.getId());
		response.put("orderStatus", order.getStatus().name());
		response.put("status", order.getStatus().name());
		response.put("paymentStatus", order.getPaymentStatus());
		response.put("paymentId", paymentId);
		response.put("payment_id", paymentId);
		return response;
	}

	// Make HMAC SHA256 signature of given data using secret key
	private String makeSignature(String data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			SecretKeySpec key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
			mac.init(key);

			byte[] hashBytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));

			StringBuilder signature = new StringBuilder();
			for (int i = 0; i < hashBytes.length; i++) {
				String hexPart = String.format("%02x", hashBytes[i]);
				signature.append(hexPart);
			}
			return signature.toString();
		} catch (Exception e) {
			throw new ApiException("Signature verification failed", HttpStatus.INTERNAL_SERVER_ERROR);
		}
	}

	// Read String value, try first name then second name
	private String getStringValue(JsonNode json, String firstName, String secondName) {
		if (json.hasNonNull(firstName)) {
			return json.get(firstName).asText();
		}
		if (json.hasNonNull(secondName)) {
			return json.get(secondName).asText();
		}
		return null;
	}

	// Read Long value, try first name then second name
	private Long getLongValue(JsonNode json, String firstName, String secondName) {
		String textValue = getStringValue(json, firstName, secondName);
		if (textValue == null) {
			return null;
		}
		try {
			Long value = Long.parseLong(textValue);
			return value;
		} catch (Exception e) {
			return null;
		}
	}

	// Read Double value, try first name then second name
	private Double getDoubleValue(JsonNode json, String firstName, String secondName) {
		String textValue = getStringValue(json, firstName, secondName);
		if (textValue == null) {
			return null;
		}
		try {
			Double value = Double.parseDouble(textValue);
			return value;
		} catch (Exception e) {
			return null;
		}
	}
}