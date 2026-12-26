package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class CreateOrderRequest {

	@NotNull(message = "Restaurant ID is required")
	@JsonAlias({ "restaurant_id" })
	private Long restaurantId;

	@NotBlank(message = "Items JSON is required")
	@JsonAlias({ "items_json" })
	private String itemsJson;

	@NotNull(message = "Total amount is required")
	@Positive(message = "Total amount must be greater than 0")
	@JsonAlias({ "total", "amount", "total_amount" })
	private Double totalAmount;

	@DecimalMin(value = "-90.0", message = "deliveryLat must be between -90 and 90")
	@DecimalMax(value = "90.0", message = "deliveryLat must be between -90 and 90")
	@NotNull(message = "Delivery latitude is required")
	@JsonAlias({ "delivery_lat", "lat" })
	private Double deliveryLat;

	@DecimalMin(value = "-180.0", message = "deliveryLng must be between -180 and 180")
	@DecimalMax(value = "180.0", message = "deliveryLng must be between -180 and 180")
	@NotNull(message = "Delivery longitude is required")
	@JsonAlias({ "delivery_lng", "lng", "lon" })
	private Double deliveryLng;

	@NotBlank(message = "Delivery address is required")
	@JsonAlias({ "delivery_address", "address" })
	private String deliveryAddress;

	// Test may send items as a list instead of itemsJson string
	public void setItems(JsonNode items) {
		if (items != null) {
			this.itemsJson = items.toString();
		}
	}

	public Long getRestaurantId() {
		return restaurantId;
	}

	public void setRestaurantId(Long restaurantId) {
		this.restaurantId = restaurantId;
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
}