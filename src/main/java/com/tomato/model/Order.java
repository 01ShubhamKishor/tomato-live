package com.tomato.model;
import jakarta.persistence.*; import java.time.LocalDateTime;
@Entity @Table(name="orders")
public class Order {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 private Long customerId; private Long restaurantId; private Long riderId;
 private String status="PLACED"; private Double total=100.0;
 @Column(unique=true) private String idempotencyKey;
 private String paymentId; private LocalDateTime createdAt=LocalDateTime.now();
 private Double restaurantLat=13.0; private Double restaurantLng=77.0;
 public Long getId(){return id;} public void setId(Long id){this.id=id;}
 public Long getCustomerId(){return customerId;} public void setCustomerId(Long c){this.customerId=c;}
 public Long getRestaurantId(){return restaurantId;} public void setRestaurantId(Long r){this.restaurantId=r;}
 public Long getRiderId(){return riderId;} public void setRiderId(Long r){this.riderId=r;}
 public String getStatus(){return status;} public void setStatus(String s){this.status=s;}
 public Double getTotal(){return total;} public void setTotal(Double t){this.total=t;}
 public String getIdempotencyKey(){return idempotencyKey;} public void setIdempotencyKey(String k){this.idempotencyKey=k;}
 public String getPaymentId(){return paymentId;} public void setPaymentId(String p){this.paymentId=p;}
 public LocalDateTime getCreatedAt(){return createdAt;} public void setCreatedAt(LocalDateTime t){this.createdAt=t;}
 public Double getRestaurantLat(){return restaurantLat;} public void setRestaurantLat(Double v){this.restaurantLat=v;}
 public Double getRestaurantLng(){return restaurantLng;} public void setRestaurantLng(Double v){this.restaurantLng=v;}
}