package com.tomato.Controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tomato.service.TrackingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/orders")
@SecurityRequirement(name = "bearerAuth")
public class TrackController {

	@Autowired
	private TrackingService trackingService;

	@Operation(summary = "Live tracking stream for an order (SSE)")
	@GetMapping(value = "/{id}/track", produces = "text/event-stream")
	public SseEmitter track(@PathVariable Long id) {
		SseEmitter emitter = trackingService.trackOrder(id);
		return emitter;
	}
}