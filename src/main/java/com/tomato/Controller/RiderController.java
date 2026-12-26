package com.tomato.Controller;

import com.tomato.DTO.LocationRequest;
import com.tomato.service.RiderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/riders")
@SecurityRequirement(name = "bearerAuth")
public class RiderController {

    @Autowired
    private RiderService riderService;

    @Operation(summary = "Update rider location (Allowed: RIDER, ADMIN)")
    @PostMapping("/{id}/location")
    public ResponseEntity<Map<String, Object>> updateLocation(
            @PathVariable Long id,
            @RequestBody LocationRequest req) {
        return ResponseEntity.ok(riderService.updateLocation(id, req));
    }

    @Operation(summary = "Get rider location & status (Allowed: Assigned CUSTOMER/RESTAURANT, own RIDER, ADMIN)")
    @GetMapping("/{id}/location")
    public ResponseEntity<Map<String, Object>> getLocation(@PathVariable Long id) {
        return ResponseEntity.ok(riderService.getLocation(id));
    }
    
    @PostMapping("/{id}/offers/{offerId}/accept")
    public ResponseEntity<Map<String,Object>> acceptOffer(@PathVariable Long offerId) {
        return ResponseEntity.ok(riderService.acceptOffer(offerId));
    }

    @GetMapping("/{id}/offers")
    public ResponseEntity<Map<String,Object>> getOffers(@PathVariable Long id) {
        return ResponseEntity.ok(riderService.getOffers(id));
    }
    
    @PostMapping("/offers/{offerId}/reject")
    public ResponseEntity<Map<String,Object>> rejectOffer(@PathVariable Long offerId) {
        return ResponseEntity.ok(riderService.rejectOffer(offerId));
    }
}
