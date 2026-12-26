package com.tomato.Controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.DTO.CreateOrderRequest;
import com.tomato.DTO.OrderStatusUpdateRequest;
import com.tomato.service.OrderService;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    @Autowired
    private OrderService orderService;

    @PostMapping
    @Operation(summary = "Place a new order (Allowed: CUSTOMER). Send Idempotency-Key header, same key returns the same order")
    public ResponseEntity<Map<String, Object>> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
           @Valid @RequestBody CreateOrderRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.createOrder(key, req));
    }
    @PostMapping("/{id}/status")
    @PatchMapping("/{id}/status")
    @Operation(summary = "Update order status: PLACED to ACCEPTED to READY to PICKED_UP to DELIVERED, or CANCELLED")
    public ResponseEntity<Map<String, Object>> updateStatus(
            @PathVariable Long id,
           @Valid @RequestBody OrderStatusUpdateRequest body) {
        return ResponseEntity.ok(orderService.updateOrderStatus(id, body));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one order by id (Allowed: owner CUSTOMER, RESTAURANT, assigned RIDER, ADMIN)")
    public ResponseEntity<Map<String, Object>> get(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.getOrderById(id));
    }
    
    @GetMapping("/{id}/summary")
    @Operation(summary = "Get order summary with total delivery time")
    public ResponseEntity<Map<String, Object>> summary(@PathVariable Long id) {
        return ResponseEntity.ok(orderService.getOrderSummary(id));
    }
}
