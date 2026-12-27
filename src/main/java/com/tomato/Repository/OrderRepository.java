package com.tomato.Repository;


import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


import com.tomato.model.Order;
import com.tomato.model.OrderStatus;

public interface OrderRepository extends JpaRepository<Order, Long> {
    // Idempotency ke liye - Same key hai to purana order return karo
    Optional<Order> findByIdempotencyKey(String key);

    // M4 me Capacity check ke liye - Rider ke active order kitne hai
    List<Order> findByRiderIdAndStatusIn(Long riderId, List<OrderStatus> statuses);
    
    // Customer ke liye check: kya is rider ke paas customer ka active order hai?
    boolean existsByCustomerIdAndRiderIdAndStatusIn(Long customerId, Long riderId, List<OrderStatus> statuses);

    // Restaurant ke liye check: kya is rider ke paas restaurant ka active order hai?
    boolean existsByRestaurantIdAndRiderIdAndStatusIn(Long restaurantId, Long riderId, List<OrderStatus> statuses);
    
    long countByRiderIdAndStatusIn(Long riderId, List<OrderStatus> statuses);

    
    @Modifying
    @Query("UPDATE Order o SET o.riderId = :riderId WHERE o.id = :orderId AND o.riderId IS NULL AND o.status = com.tomato.model.OrderStatus.READY")
    int assignRiderIfFree(@Param("orderId") Long orderId, @Param("riderId") Long riderId);
    
    // Orders waiting for a rider, used by the retry scheduler
    List<Order> findByStatusAndRiderIdIsNull(OrderStatus status);
    
    @Query("SELECT o.riderId, COUNT(o) FROM Order o WHERE o.riderId IN :ids AND o.status IN :statuses GROUP BY o.riderId")
    List<Object[]> countActiveForRiders(@Param("ids") List<Long> ids, @Param("statuses") List<OrderStatus> statuses);
    
}