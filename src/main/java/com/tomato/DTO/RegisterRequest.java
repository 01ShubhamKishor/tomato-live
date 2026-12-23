package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.tomato.model.Role;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class RegisterRequest {
	
    // Required for ALL roles - CUSTOMER, RESTAURANT, RIDER, ADMIN
    private String email;

    // Required for ALL roles - CUSTOMER, RESTAURANT, RIDER, ADMIN
    private String password;

    // Required for ALL roles - Must be one of: CUSTOMER, RESTAURANT, RIDER, ADMIN
    private Role role;

    // Only for RIDER 
    // Optional, default is 2 if not provided
    private Integer capacity;

    // For RESTAURANT - Restaurant name
    // For CUSTOMER - Customer full name
    // Not used for RIDER, ADMIN
    private String name;

    // For RESTAURANT - Fixed location of restaurant, used for Dispatch to find nearest rider
    // For CUSTOMER - Home / delivery location, used as default delivery address
    // Not used for RIDER at register time - Rider live location comes from /api/riders/{id}/location API
    private Double lat;

    // For RESTAURANT - Fixed longitude of restaurant
    // For CUSTOMER - Home / delivery longitude
    private Double lng;

    // For RESTAURANT - Restaurant full address
    // For CUSTOMER - Customer delivery address
    private String address;


	public String getEmail() {
		return email;
	}

	public void setEmail(String e) {
		this.email = e;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String p) {
		this.password = p;
	}

	public Role getRole() {
		return role;
	}

	public void setRole(Role r) {
		this.role = r;
	}

	public Integer getCapacity() {
		return capacity;
	}

	public void setCapacity(Integer c) {
		this.capacity = c;
	}

	public String getName() {
		return name;
	}

	public void setName(String n) {
		this.name = n;
	}

	public Double getLat() {
		return lat;
	}

	public void setLat(Double l) {
		this.lat = l;
	}

	public Double getLng() {
		return lng;
	}

	public void setLng(Double l) {
		this.lng = l;
	}

	public String getAddress() {
		return address;
	}

	public void setAddress(String a) {
		this.address = a;
	}
}