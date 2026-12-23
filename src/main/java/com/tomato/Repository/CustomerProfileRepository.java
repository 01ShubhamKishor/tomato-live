package com.tomato.Repository;
import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato.model.CustomerProfile;

import java.util.Optional;
public interface CustomerProfileRepository extends JpaRepository<CustomerProfile, Long> {
  Optional<CustomerProfile> findByUserId(Long userId);
}
