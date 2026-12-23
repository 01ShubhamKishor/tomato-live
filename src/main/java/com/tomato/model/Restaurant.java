package com.tomato.model;

import jakarta.persistence.*;

@Entity
@Table(name = "restaurants")
public class Restaurant {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(unique = true)
	private Long userId;
	private String name;
	private String address;
	private Double lat;
	private Double lng;
	private Boolean isOpen = true;
	private Double avgPrepTimeMin = 15.0;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getUserId() {
		return userId;
	}

	public void setUserId(Long u) {
		this.userId = u;
	}

	public String getName() {
		return name;
	}

	public void setName(String n) {
		this.name = n;
	}

	public String getAddress() {
		return address;
	}

	public void setAddress(String a) {
		this.address = a;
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

	public Boolean getIsOpen() {
		return isOpen;
	}

	public void setIsOpen(Boolean b) {
		this.isOpen = b;
	}

	public Double getAvgPrepTimeMin() {
		return avgPrepTimeMin;
	}

	public void setAvgPrepTimeMin(Double v) {
		this.avgPrepTimeMin = v;
	}
}