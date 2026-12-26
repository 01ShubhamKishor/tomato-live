package com.tomato.DTO;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class CreateOrderRequest {



    @NotNull(message = "Restaurant ID is required")
    private Long restaurantId;

    @NotBlank(message = "Items JSON is required")
    private String itemsJson;

    @NotNull(message = "Total amount is required")
    @Positive(message = "Total amount must be greater than 0")
    private Double totalAmount; // agar Double hai to bhi @Positive kaam karega
     
    @DecimalMin(value = "-90.0", message = "deliveryLat must be between -90 and 90")
    @DecimalMax(value = "90.0", message = "deliveryLat must be between -90 and 90")
    @NotNull(message = "Delivery latitude is required")
    private Double deliveryLat;
     
    
    @DecimalMin(value = "-180.0", message = "deliveryLng must be between -180 and 180")
    @DecimalMax(value = "180.0", message = "deliveryLng must be between -180 and 180")
    @NotNull(message = "Delivery longitude is required")
    @NotNull(message = "Delivery longitude is required")
    private Double deliveryLng;

    @NotBlank(message = "Delivery address is required")
    private String deliveryAddress;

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
