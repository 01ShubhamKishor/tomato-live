package com.tomato.Repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato.model.Restaurant;
public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {
  Optional<Restaurant> findByUserId(Long userId);
}
