package com.tomato.Controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.service.EvalService;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

	@Autowired
	private EvalService evalService;

	@Operation(summary = "Test hook: create actors with tokens")
	@PostMapping("/actors")
	public ResponseEntity<Map<String, Object>> actors(@RequestBody Map<String, Object> body) {
		Map<String, Object> result = evalService.createActors(body);
		return ResponseEntity.ok(result);
	}
}