package com.tomato.model;
import jakarta.persistence.*; import java.time.LocalDateTime;
@Entity @Table(name="offers")
public class Offer {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(unique=true) private Long orderId; private Long riderId;
 private String status="PENDING"; private LocalDateTime expiresAt; private LocalDateTime createdAt=LocalDateTime.now();
 public Long getId(){return id;} public void setId(Long id){this.id=id;}
 public Long getOrderId(){return orderId;} public void setOrderId(Long o){this.orderId=o;}
 public Long getRiderId(){return riderId;} public void setRiderId(Long r){this.riderId=r;}
 public String getStatus(){return status;} public void setStatus(String s){this.status=s;}
 public LocalDateTime getExpiresAt(){return expiresAt;} public void setExpiresAt(LocalDateTime e){this.expiresAt=e;}
 public LocalDateTime getCreatedAt(){return createdAt;} public void setCreatedAt(LocalDateTime c){this.createdAt=c;}
}