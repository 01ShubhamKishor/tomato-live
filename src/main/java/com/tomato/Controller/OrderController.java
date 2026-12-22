//package com.tomato.Controller;
//
//import com.tomato.model.Order;
//import com.tomato.Repository.OrderRepository;
//import com.tomato.service.*;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
//import java.util.*;
//
//@RestController
//@RequestMapping("/api/orders")
//public class OrderController {
//	@Autowired
//	OrderRepository orderRepo;
//	@Autowired
//	TrackingService tracking;
//
//	@PostMapping
//	public ResponseEntity<?> create(@RequestHeader(value = "Idempotency-Key", required = false) String key,
//			@RequestBody Map<String, Object> b) {
//		if (key != null) {
//			var old = orderRepo.findByIdempotencyKey(key);
//			if (old.isPresent())
//				return ResponseEntity.ok(old.get());
//		}
//		Order o = new Order();
//		o.setCustomerId(b.get("customerId") != null ? Long.valueOf(b.get("customerId").toString()) : 1L);
//		o.setRestaurantId(b.get("restaurantId") != null ? Long.valueOf(b.get("restaurantId").toString()) : 1L);
//		o.setTotal(b.get("total") != null ? Double.valueOf(b.get("total").toString()) : 100.0);
//		if (b.get("restaurantLat") != null)
//			o.setRestaurantLat(Double.valueOf(b.get("restaurantLat").toString()));
//		if (b.get("restaurantLng") != null)
//			o.setRestaurantLng(Double.valueOf(b.get("restaurantLng").toString()));
//		o.setStatus("PLACED");
//		o.setIdempotencyKey(key != null ? key : UUID.randomUUID().toString());
//		return ResponseEntity.ok(orderRepo.save(o));
//	}
//
//	@PostMapping("/{id}/status")
//	public ResponseEntity<?> status(@PathVariable Long id, @RequestBody Map<String, String> b) {
//		Order o = orderRepo.findById(id).orElseThrow(() -> new RuntimeException("Order not found"));
//		String next = b.get("status");
//		Map<String, List<String>> allowed = Map.of("PLACED", List.of("ACCEPTED", "CANCELLED"), "ACCEPTED",
//				List.of("READY", "CANCELLED"), "READY", List.of("PICKED_UP"), "PICKED_UP", List.of("DELIVERED"),
//				"DELIVERED", List.of(), "CANCELLED", List.of());
//		if (!allowed.getOrDefault(o.getStatus(), List.of()).contains(next))
//			return ResponseEntity.badRequest()
//					.body(Map.of("error", "Illegal transition " + o.getStatus() + " -> " + next));
//		o.setStatus(next);
//		orderRepo.save(o);
//		if (next.equals("READY"))
//			DispatchService.enqueue(o.getId());
//		TrackingService.broadcast(Map.of("order_id", id, "status", next, "eta_minutes", 15));
//		return ResponseEntity.ok(o);
//	}
//
//	@GetMapping("/{id}")
//	public Order get(@PathVariable Long id) {
//		return orderRepo.findById(id).orElseThrow(() -> new RuntimeException("Order not found"));
//	}
//
//	@GetMapping("/{id}/track")
//	public SseEmitter track(@PathVariable Long id) {
//		SseEmitter e = tracking.subscribe();
//		Order o = orderRepo.findById(id).orElseThrow();
//		try {
//			e.send(SseEmitter.event().name("update").data(Map.of("order_id", id, "status", o.getStatus(), "rider_id",
//					o.getRiderId() != null ? o.getRiderId() : 0, "eta_minutes", 15)));
//		} catch (Exception ex) {
//		}
//		return e;
//	}
//}