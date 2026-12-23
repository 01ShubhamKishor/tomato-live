package com.tomato.Repository;


import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.tomato.model.Order;
import com.tomato.model.OrderStatus;

public interface OrderRepository extends JpaRepository<Order, Long> {
    // Idempotency ke liye - Same key hai to purana order return karo
    Optional<Order> findByIdempotencyKey(String key);

    // M4 me Capacity check ke liye - Rider ke active order kitne hai
    List<Order> findByRiderIdAndStatusIn(Long riderId, List<OrderStatus> statuses);
}