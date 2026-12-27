package com.tomato.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tomato.model.RiderOffer;

public interface RiderOfferRepository extends JpaRepository<RiderOffer, Long> {
	Optional<RiderOffer> findByOrderIdAndStatus(Long orderId, String status);

	List<RiderOffer> findByRiderIdAndStatus(Long riderId, String status);

	List<RiderOffer> findByOrderId(Long orderId);

	long countByRiderIdAndStatus(Long riderId, String status);

	List<RiderOffer> findByStatusAndExpiresAtBefore(String status, Instant time);
	
	long countByRiderIdAndStatusAndExpiresAtAfter(Long riderId, String status, Instant time);
	
	@Query("SELECT o.riderId, COUNT(o) FROM RiderOffer o WHERE o.riderId IN :ids AND o.status = 'PENDING' AND o.expiresAt > :now GROUP BY o.riderId")
	List<Object[]> countPendingForRiders(@Param("ids") List<Long> ids, @Param("now") Instant now);
}