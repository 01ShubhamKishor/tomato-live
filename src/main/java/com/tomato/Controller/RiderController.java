package com.tomato.Controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato.DTO.LocationRequest;
import com.tomato.service.RiderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/riders")
@SecurityRequirement(name = "bearerAuth")
public class RiderController {

	@Autowired
	private RiderService riderService;

	@Operation(summary = "Update rider location (Allowed: RIDER, ADMIN)")
	@PostMapping("/{id}/location")
	public ResponseEntity<Map<String, Object>> updateLocation(@PathVariable Long id,
			@Valid @RequestBody LocationRequest req) {
		Map<String, Object> response = riderService.updateLocation(id, req);
		return ResponseEntity.ok(response);
	}

	@Operation(summary = "Get rider location and status (Allowed: Assigned CUSTOMER/RESTAURANT, own RIDER, ADMIN)")
	@GetMapping("/{id}/location")
	public ResponseEntity<Map<String, Object>> getLocation(@PathVariable Long id) {
		Map<String, Object> response = riderService.getLocation(id);
		return ResponseEntity.ok(response);
	}

	@Operation(summary = "Accept an offer (Allowed: RIDER)")
	@PostMapping("/{id}/offers/{offerId}/accept")
	public ResponseEntity<Map<String, Object>> acceptOffer(@PathVariable Long id, @PathVariable Long offerId) {
		Map<String, Object> response = riderService.acceptOffer(id, offerId);
		return ResponseEntity.ok(response);
	}

	@Operation(summary = "Get pending offers of a rider (Allowed: RIDER, ADMIN)")
	@GetMapping("/{id}/offers")
	public ResponseEntity<Map<String, Object>> getOffers(@PathVariable Long id) {
		Map<String, Object> response = riderService.getOffers(id);
		return ResponseEntity.ok(response);
	}

	@Operation(summary = "Reject an offer (Allowed: RIDER)")
	@PostMapping("/offers/{offerId}/reject")
	public ResponseEntity<Map<String, Object>> rejectOffer(@PathVariable Long offerId) {
		Map<String, Object> response = riderService.rejectOffer(offerId);
		return ResponseEntity.ok(response);
	}

	// Same reject with rider id in the URL, in case the client calls this form
	@Operation(summary = "Reject an offer (Allowed: RIDER)")
	@PostMapping("/{id}/offers/{offerId}/reject")
	public ResponseEntity<Map<String, Object>> rejectOfferWithRiderId(@PathVariable Long id,
			@PathVariable Long offerId) {
		Map<String, Object> response = riderService.rejectOffer(offerId);
		return ResponseEntity.ok(response);
	}
}