package com.tomato.Controller;

import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RiderLocationRepository;
import com.tomato.model.Order;
import com.tomato.model.RiderLocation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/orders")
public class TrackController {

	@Autowired
	OrderRepository orders;
	@Autowired
	RiderLocationRepository riderLocations;

	// GET /api/orders/{id}/track - SSE Live Tracking
	@GetMapping(value = "/{id}/track", produces = "text/event-stream")
	public SseEmitter track(@PathVariable Long id) {
		SseEmitter emitter = new SseEmitter(60000L); // 60 sec tak khula rahega

		// Alag thread me bhejte rahenge, taaki main thread block na ho
		Executors.newSingleThreadExecutor().execute(() -> {
			try {
				for (int i = 0; i < 12; i++) { // 12 baar = 60 sec tak, har 5 sec me
					var orderOpt = orders.findById(id);
					if (orderOpt.isEmpty()) {
						emitter.send(SseEmitter.event().name("error").data(Map.of("error", "Order not found")));
						break;
					}
					Order o = orderOpt.get();

					// Agar order DELIVERED / CANCELLED ho gaya to stream band kar do
					if (o.getStatus().name().equals("DELIVERED") || o.getStatus().name().equals("CANCELLED")) {
						emitter.send(SseEmitter.event().name("status").data(Map.of("orderId", o.getId(), "status",
								o.getStatus().name(), "message", "Order " + o.getStatus().name())));
						break;
					}

					// Rider ki location dhoondo
					Double riderLat = null, riderLng = null;
					String riderStatus = "NO_RIDER";
					Double etaMinutes = null;
					Double distanceKm = null;

					if (o.getRiderId() != null) {
						var locOpt = riderLocations.findByRiderId(o.getRiderId());
						if (locOpt.isPresent()) {
							RiderLocation loc = locOpt.get();
							riderLat = loc.getLat();
							riderLng = loc.getLng();

							// 60 sec wala OFFLINE check
							long secAgo = java.time.Duration.between(loc.getUpdatedAt(), Instant.now()).getSeconds();
							riderStatus = secAgo > 60 ? "OFFLINE" : "ONLINE";

							// Distance - Rider se Customer tak kitni doori hai
							if (o.getDeliveryLat() != null && o.getDeliveryLng() != null) {
								distanceKm = distanceInKm(riderLat, riderLng, o.getDeliveryLat(), o.getDeliveryLng());
								// ETA - Speed maan le 30 km/h, to time = distance / speed * 60
								// Jaise 3 km hai to 3 / 30 * 60 = 6 min
								etaMinutes = Math.round((distanceKm / 30 * 60) * 10.0) / 10.0;
							}
						}
					}

					// Live data bhejo
					emitter.send(SseEmitter.event().name("location")
							.data(Map.of("orderId", o.getId(), "status", o.getStatus().name(), "riderId",
									o.getRiderId() != null ? o.getRiderId() : 0, "riderLat",
									riderLat != null ? riderLat : 0, "riderLng", riderLng != null ? riderLng : 0,
									"deliveryLat", o.getDeliveryLat() != null ? o.getDeliveryLat() : 0, "deliveryLng",
									o.getDeliveryLng() != null ? o.getDeliveryLng() : 0, "riderStatus", riderStatus,
									"distanceKm", distanceKm != null ? Math.round(distanceKm * 100.0) / 100.0 : 0,
									"etaMinutes", etaMinutes != null ? etaMinutes : 0)));

					Thread.sleep(5000); // Har 5 sec me bhejo
				}
				emitter.complete();
			} catch (Exception e) {
				emitter.completeWithError(e);
			}
		});

		return emitter;
	}

	// Distance nikalne ka formula - Haversine
	private double distanceInKm(double lat1, double lng1, double lat2, double lng2) {
		double R = 6371; // Earth radius km me
		double dLat = Math.toRadians(lat2 - lat1);
		double dLng = Math.toRadians(lng2 - lng1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
				* Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
		double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
		return R * c;
	}
}