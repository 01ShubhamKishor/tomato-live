package com.tomato.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "orders")
public class Order {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Customer who placed the order
	@Column(name = "customer_id", nullable = false)
	private Long customerId;

	// Restaurant from which the order was placed
	@Column(name = "restaurant_id", nullable = false)
	private Long restaurantId;

	// Assigned rider, null until dispatch
	@Column(name = "rider_id")
	private Long riderId;

	// Current order status, starts from PLACED
	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private OrderStatus status = OrderStatus.PLACED;

	// Ordered items stored as JSON string
	@Column(name = "items_json", length = 2000)
	private String itemsJson;

	// Total bill amount
	@Column(name = "total_amount", nullable = false)
	private Double totalAmount;

	// Snapshot of delivery location, will not change later
	@Column(name = "delivery_lat", nullable = false)
	private Double deliveryLat;

	@Column(name = "delivery_lng", nullable = false)
	private Double deliveryLng;

	@Column(name = "delivery_address", length = 500, nullable = false)
	private String deliveryAddress;

	// Idempotency key, duplicate key will not create a duplicate order
	@Column(name = "idempotency_key", unique = true)
	private String idempotencyKey;

	// Payment details, used in payment module
	@Column(name = "payment_id")
	private String paymentId;

	@Column(name = "payment_status")
	private String paymentStatus;

	// Timeline for tracking delays
	@Column(name = "created_at")
	private Instant createdAt = Instant.now();

	@Column(name = "accepted_at")
	private Instant acceptedAt;

	@Column(name = "ready_at")
	private Instant readyAt;

	@Column(name = "picked_up_at")
	private Instant pickedUpAt;

	@Column(name = "delivered_at")
	private Instant deliveredAt;

	@Column(name = "cancelled_at")
	private Instant cancelledAt;

	@Version
	@Column(name = "version") // to handle conflict between two rider
	private Long version;

	public Long getVersion() {
		return version;
	}

	public void setVersion(Long version) {
		this.version = version;
	}

	public Instant getCancelledAt() {
		return cancelledAt;
	}

	public void setCancelledAt(Instant cancelledAt) {
		this.cancelledAt = cancelledAt;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getCustomerId() {
		return customerId;
	}

	public void setCustomerId(Long customerId) {
		this.customerId = customerId;
	}

	public Long getRestaurantId() {
		return restaurantId;
	}

	public void setRestaurantId(Long restaurantId) {
		this.restaurantId = restaurantId;
	}

	public Long getRiderId() {
		return riderId;
	}

	public void setRiderId(Long riderId) {
		this.riderId = riderId;
	}

	public OrderStatus getStatus() {
		return status;
	}

	public void setStatus(OrderStatus status) {
		this.status = status;
	}

	public String getItemsJson() {
		return itemsJson;
	}

	public void setItemsJson(String itemsJson) {
		this.itemsJson = itemsJson;
	}

	public Double getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(Double totalAmount) {
		this.totalAmount = totalAmount;
	}

	public Double getDeliveryLat() {
		return deliveryLat;
	}

	public void setDeliveryLat(Double deliveryLat) {
		this.deliveryLat = deliveryLat;
	}

	public Double getDeliveryLng() {
		return deliveryLng;
	}

	public void setDeliveryLng(Double deliveryLng) {
		this.deliveryLng = deliveryLng;
	}

	public String getDeliveryAddress() {
		return deliveryAddress;
	}

	public void setDeliveryAddress(String deliveryAddress) {
		this.deliveryAddress = deliveryAddress;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public void setIdempotencyKey(String idempotencyKey) {
		this.idempotencyKey = idempotencyKey;
	}

	public String getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(String paymentId) {
		this.paymentId = paymentId;
	}

	public String getPaymentStatus() {
		return paymentStatus;
	}

	public void setPaymentStatus(String paymentStatus) {
		this.paymentStatus = paymentStatus;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getAcceptedAt() {
		return acceptedAt;
	}

	public void setAcceptedAt(Instant acceptedAt) {
		this.acceptedAt = acceptedAt;
	}

	public Instant getReadyAt() {
		return readyAt;
	}

	public void setReadyAt(Instant readyAt) {
		this.readyAt = readyAt;
	}

	public Instant getPickedUpAt() {
		return pickedUpAt;
	}

	public void setPickedUpAt(Instant pickedUpAt) {
		this.pickedUpAt = pickedUpAt;
	}

	public Instant getDeliveredAt() {
		return deliveredAt;
	}

	public void setDeliveredAt(Instant deliveredAt) {
		this.deliveredAt = deliveredAt;
	}
}