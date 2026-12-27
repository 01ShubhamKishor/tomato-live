package com.tomato.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.tomato.model.RiderProfile;

import jakarta.persistence.LockModeType;

public interface RiderProfileRepository extends JpaRepository<RiderProfile, Long> {
	Optional<RiderProfile> findByUserId(Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM RiderProfile r WHERE r.id = :id")
	Optional<RiderProfile> findByIdForUpdate(@Param("id") Long id);
	
	@Query("SELECT o.riderId, COUNT(o) FROM RiderOffer o WHERE o.riderId IN :ids AND o.status = 'PENDING' AND o.expiresAt > :now GROUP BY o.riderId")
	List<Object[]> countPendingForRiders(@Param("ids") List<Long> ids, @Param("now") Instant now);
}
