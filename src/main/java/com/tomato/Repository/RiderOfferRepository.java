package com.tomato.Repository;

import com.tomato.model.RiderOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.*;

public interface RiderOfferRepository extends JpaRepository<RiderOffer, Long> {
	Optional<RiderOffer> findByOrderIdAndStatus(Long orderId, String status);

	List<RiderOffer> findByRiderIdAndStatus(Long riderId, String status);

	List<RiderOffer> findByOrderId(Long orderId);

	long countByRiderIdAndStatus(Long riderId, String status);

	List<RiderOffer> findByStatusAndExpiresAtBefore(String status, Instant time);
	
	long countByRiderIdAndStatusAndExpiresAtAfter(Long riderId, String status, Instant time);
}