package com.tomato.Controller;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.DTO.EvalActorsRequest;
import com.tomato.service.EvalService;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

	@Autowired
	private EvalService evalService;

	@Operation(summary = "Test hook: create actors with tokens")
	@PostMapping("/actors")
	public ResponseEntity<Map<String, Object>> actors(@Valid @RequestBody EvalActorsRequest req) {

		Map<String, Object> body = new HashMap<>();
		body.put("riders", req.ridersOrDefault());
		body.put("restaurants", req.restaurantsOrDefault());
		body.put("customers", req.customersOrDefault());
		body.put("rider_capacity", req.capacityOrDefault());

		Map<String, Object> near = new HashMap<>();
		near.put("lat", req.latOrDefault());
		near.put("lng", req.lngOrDefault());
		body.put("near", near);

		Map<String, Object> result = evalService.createActors(body);
		return ResponseEntity.ok(result);
	}
}