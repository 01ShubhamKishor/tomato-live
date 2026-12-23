package com.tomato.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "orders")
public class Order {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Kaunse Customer ka order hai - User id
	private Long customerId;

	// Kaunse Restaurant ka order hai - Restaurant table ka id
	private Long restaurantId;

	// Kaunsa Rider leke jayega - Dispatch ke baad set hoga, pehle null rahega
	private Long riderId;

	// Current status - PLACED se start hoga
	@Enumerated(EnumType.STRING)
	private OrderStatus status = OrderStatus.PLACED;

	// Kya-kya order kiya - Simple JSON string me, e.g. "[{name:Biryani, qty:2}]"
	private String itemsJson;

	// Total bill
	private Double totalAmount;

	// Snapshot - Order time pe restaurant kahan tha, baad me nahi badlega
	// Restaurant table se uthake yahan save karenge
	private Double restaurantLat;
	private Double restaurantLng;

	// Snapshot - Delivery kahan karna hai, baad me nahi badlega
	private Double deliveryLat;
	private Double deliveryLng;
	private String deliveryAddress;

	// Idempotency - Same key dobara aaya to duplicate order nahi banega
	@Column(unique = true)
	private String idempotencyKey;

	// Payment se related - M6 me kaam aayega
	private String paymentId;
	private String paymentStatus; // PENDING, succeeded, failed

	// Timeline - M7 me late reason batane ke liye chahiye
	private Instant createdAt = Instant.now();
	private Instant acceptedAt;
	private Instant readyAt;
	private Instant pickedUpAt;
	private Instant deliveredAt;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getCustomerId() {
		return customerId;
	}

	public void setCustomerId(Long c) {
		this.customerId = c;
	}

	public Long getRestaurantId() {
		return restaurantId;
	}

	public void setRestaurantId(Long r) {
		this.restaurantId = r;
	}

	public Long getRiderId() {
		return riderId;
	}

	public void setRiderId(Long r) {
		this.riderId = r;
	}

	public OrderStatus getStatus() {
		return status;
	}

	public void setStatus(OrderStatus s) {
		this.status = s;
	}

	public String getItemsJson() {
		return itemsJson;
	}

	public void setItemsJson(String s) {
		this.itemsJson = s;
	}

	public Double getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(Double v) {
		this.totalAmount = v;
	}

	public Double getRestaurantLat() {
		return restaurantLat;
	}

	public void setRestaurantLat(Double v) {
		this.restaurantLat = v;
	}

	public Double getRestaurantLng() {
		return restaurantLng;
	}

	public void setRestaurantLng(Double v) {
		this.restaurantLng = v;
	}

	public Double getDeliveryLat() {
		return deliveryLat;
	}

	public void setDeliveryLat(Double v) {
		this.deliveryLat = v;
	}

	public Double getDeliveryLng() {
		return deliveryLng;
	}

	public void setDeliveryLng(Double v) {
		this.deliveryLng = v;
	}

	public String getDeliveryAddress() {
		return deliveryAddress;
	}

	public void setDeliveryAddress(String s) {
		this.deliveryAddress = s;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public void setIdempotencyKey(String k) {
		this.idempotencyKey = k;
	}

	public String getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(String p) {
		this.paymentId = p;
	}

	public String getPaymentStatus() {
		return paymentStatus;
	}

	public void setPaymentStatus(String p) {
		this.paymentStatus = p;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getAcceptedAt() {
		return acceptedAt;
	}

	public void setAcceptedAt(Instant t) {
		this.acceptedAt = t;
	}

	public Instant getReadyAt() {
		return readyAt;
	}

	public void setReadyAt(Instant t) {
		this.readyAt = t;
	}

	public Instant getPickedUpAt() {
		return pickedUpAt;
	}

	public void setPickedUpAt(Instant t) {
		this.pickedUpAt = t;
	}

	public Instant getDeliveredAt() {
		return deliveredAt;
	}

	public void setDeliveredAt(Instant t) {
		this.deliveredAt = t;
	}
}