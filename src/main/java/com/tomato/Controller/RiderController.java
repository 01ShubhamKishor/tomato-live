package com.tomato.Controller;

import com.tomato.DTO.LocationRequest;
import com.tomato.Repository.RiderLocationRepository;
import com.tomato.model.RiderLocation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/riders")
@SecurityRequirement(name = "bearerAuth")
public class RiderController {

    @Autowired RiderLocationRepository riderLocations;

    // POST /api/riders/{id}/location - Rider har 5 sec me bhejega
    @PostMapping("/{id}/location")
    public ResponseEntity<?> updateLocation(@PathVariable Long id, @RequestBody LocationRequest req) {
        if (req.getLat() == null || req.getLng() == null) {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid input"));
        }

        // Agar pehle se hai to update kar, nahi to naya bana
        RiderLocation loc = riderLocations.findByRiderId(id).orElse(new RiderLocation());
        loc.setRiderId(id);
        loc.setLat(req.getLat());
        loc.setLng(req.getLng());
        loc.setUpdatedAt(Instant.now()); // Abhi ka time save kar liya, isi se OFFLINE check hoga
        riderLocations.save(loc);

        return ResponseEntity.ok(Map.of(
            "riderId", id,
            "lat", loc.getLat(),
            "lng", loc.getLng(),
            "status", "ONLINE",
            "updatedAt", loc.getUpdatedAt().toString()
        ));
    }

    // GET /api/riders/{id}/location - Rider ONLINE hai ya OFFLINE, ye check karne ke liye
    @GetMapping("/{id}/location")
    public ResponseEntity<?> getLocation(@PathVariable Long id) {
        var opt = riderLocations.findByRiderId(id);
        if (opt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "Rider location not found"));
        }

        RiderLocation loc = opt.get();
        // 60 sec wala rule - Abhi ka time - Last update > 60 sec to OFFLINE
        long secondsAgo = Duration.between(loc.getUpdatedAt(), Instant.now()).getSeconds();
        String status = secondsAgo > 60 ? "OFFLINE" : "ONLINE";

        return ResponseEntity.ok(Map.of(
            "riderId", id,
            "lat", loc.getLat(),
            "lng", loc.getLng(),
            "status", status,
            "lastSeenSecondsAgo", secondsAgo,
            "updatedAt", loc.getUpdatedAt().toString()
        ));
    }
}
