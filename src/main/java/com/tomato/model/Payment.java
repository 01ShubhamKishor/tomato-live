package com.tomato.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "payments")
public class Payment {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(unique = true)
	private String paymentId; // Stripe / Razorpay wala id - Isi se duplicate rokhenge
	private Long orderId;
	private String status; // succeeded, failed, pending
	private Double amount;
	private Instant createdAt;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(String p) {
		this.paymentId = p;
	}

	public Long getOrderId() {
		return orderId;
	}

	public void setOrderId(Long o) {
		this.orderId = o;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String s) {
		this.status = s;
	}

	public Double getAmount() {
		return amount;
	}

	public void setAmount(Double a) {
		this.amount = a;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant t) {
		this.createdAt = t;
	}
}
