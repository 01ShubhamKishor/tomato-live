package com.tomato.Repository;


import com.tomato.model.RiderLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface RiderLocationRepository extends JpaRepository<RiderLocation, Long> {

    
    Optional<RiderLocation> findByRiderId(Long riderId);

}