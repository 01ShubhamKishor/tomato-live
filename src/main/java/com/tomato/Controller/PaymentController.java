package com.tomato.Controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.service.PaymentService;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

	@Autowired
	private PaymentService paymentService;

	@Operation(summary = "Payment gateway webhook, verified by HMAC signature")
	@PostMapping("/webhook")
	public ResponseEntity<Map<String, Object>> webhook(
			@RequestHeader(value = "X-Signature", required = false) String signature,
			@RequestBody String rawBody) {
		Map<String, Object> result = paymentService.handleWebhook(signature, rawBody);
		return ResponseEntity.ok(result);
	}
}