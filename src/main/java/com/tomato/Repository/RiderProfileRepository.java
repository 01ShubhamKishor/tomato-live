package com.tomato.Repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato.model.RiderProfile;

import java.util.Optional;
public interface RiderProfileRepository extends JpaRepository<RiderProfile, Long> {
  Optional<RiderProfile> findByUserId(Long userId);
}

