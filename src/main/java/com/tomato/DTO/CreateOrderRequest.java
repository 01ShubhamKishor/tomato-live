package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class CreateOrderRequest {

    // Required - Kaunsa Customer order kar raha hai - User id
    private Long customerId;

    // Required - Kaunse Restaurant se order kar raha hai - Restaurant table ka id
    // Eval me jo restaurantId milta hai wahi bhejega tester
    private Long restaurantId;

    // Optional - Kya-kya khana hai, JSON string me
    // Example: "[{\"name\":\"Biryani\",\"qty\":2}]"
    private String itemsJson;

    // Optional - Total bill
    private Double totalAmount;

    // Required - Delivery kahan karna hai
    // Customer ka ghar / current location
    private Double deliveryLat;

    // Required - Delivery longitude
    private Double deliveryLng;

    // Optional - Delivery ka full address
    private String deliveryAddress;

    public Long getCustomerId(){return customerId;} public void setCustomerId(Long c){this.customerId=c;}
    public Long getRestaurantId(){return restaurantId;} public void setRestaurantId(Long r){this.restaurantId=r;}
    public String getItemsJson(){return itemsJson;} public void setItemsJson(String s){this.itemsJson=s;}
    public Double getTotalAmount(){return totalAmount;} public void setTotalAmount(Double v){this.totalAmount=v;}
    public Double getDeliveryLat(){return deliveryLat;} public void setDeliveryLat(Double v){this.deliveryLat=v;}
    public Double getDeliveryLng(){return deliveryLng;} public void setDeliveryLng(Double v){this.deliveryLng=v;}
    public String getDeliveryAddress(){return deliveryAddress;} public void setDeliveryAddress(String s){this.deliveryAddress=s;}
}