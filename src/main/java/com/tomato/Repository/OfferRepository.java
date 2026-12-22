package com.tomato.Repository;
import com.tomato.model.Offer; 
import org.springframework.data.jpa.repository.JpaRepository; 
import java.util.*;

public interface OfferRepository extends JpaRepository<Offer,Long>
{ 
	List<Offer> findByRiderIdAndStatus(Long riderId,String status); 
	Optional<Offer> findByOrderId(Long orderId); 
}