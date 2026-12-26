package com.tomato.Controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.DTO.SupportRequest;
import com.tomato.service.SupportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/support")
@SecurityRequirement(name = "bearerAuth")
public class SupportController {

	@Autowired
	private SupportService supportService;

	@Operation(summary = "Ask about an order, answer comes from real order data")
	@PostMapping("/ask")
	public ResponseEntity<Map<String, Object>> ask(@RequestBody SupportRequest req) {
		Map<String, Object> result = supportService.ask(req);
		return ResponseEntity.ok(result);
	}
}