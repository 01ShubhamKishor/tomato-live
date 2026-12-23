package com.tomato.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "rider_profiles")
public class RiderProfile {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(unique = true)
	private Long userId;
	private Integer capacity = 2;
	private Double lat;
	private Double lng;
	private Instant lastPing;
	private String vehicleType = "BIKE";
	private Boolean isActive = true;

	public boolean isOnline() {
		return lastPing != null && Instant.now().minusSeconds(60).isBefore(lastPing);
	}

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

	public Integer getCapacity() {
		return capacity;
	}

	public void setCapacity(Integer c) {
		this.capacity = c;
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

	public Instant getLastPing() {
		return lastPing;
	}

	public void setLastPing(Instant t) {
		this.lastPing = t;
	}

	public String getVehicleType() {
		return vehicleType;
	}

	public void setVehicleType(String v) {
		this.vehicleType = v;
	}

	public Boolean getIsActive() {
		return isActive;
	}

	public void setIsActive(Boolean b) {
		this.isActive = b;
	}
}
