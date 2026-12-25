package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.tomato.model.Role;

public class RegisterRequest {
	private String email;
	private String password;
	private Role role;
	private String name;
	private String address;
	private Double lat;
	private Double lng;
	

	@JsonAnySetter
	public void handleUnknownField(String key, Object value) {
		throw new IllegalArgumentException("Unknown field '" + key + "' is not allowed in request");
	}

	// Getters and Setters
	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public Role getRole() {
		return role;
	}

	public void setRole(Role role) {
		this.role = role;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getAddress() {
		return address;
	}

	public void setAddress(String address) {
		this.address = address;
	}

	public Double getLat() {
		return lat;
	}

	public void setLat(Double lat) {
		this.lat = lat;
	}

	public Double getLng() {
		return lng;
	}

	public void setLng(Double lng) {
		this.lng = lng;
	}

	
}
