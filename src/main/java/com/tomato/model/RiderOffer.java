package com.tomato.model;


import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "rider_offers")
public class RiderOffer {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private Long orderId;
	private Long riderId;
	private String status; // PENDING, ACCEPTED, REJECTED, EXPIRED
	private Instant expiresAt;
	private Instant createdAt;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getOrderId() {
		return orderId;
	}

	public void setOrderId(Long o) {
		this.orderId = o;
	}

	public Long getRiderId() {
		return riderId;
	}

	public void setRiderId(Long r) {
		this.riderId = r;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String s) {
		this.status = s;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public void setExpiresAt(Instant t) {
		this.expiresAt = t;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant t) {
		this.createdAt = t;
	}
}