package com.tomato.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "rider_profiles")
public class RiderProfile {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(unique = true)
	private Long userId;

	// Maximum active orders this rider can take at one time
	private Integer capacity = 2;

	// Last known location, live location is stored in Redis
	private Double lat;
	private Double lng;
	private Instant lastPing;

	private String vehicleType = "BIKE";
	private Boolean isActive = true;

	// Online check based on lastPing, live check is done from Redis last seen time
	public boolean isOnline() {
		if (lastPing == null) {
			return false;
		}
		Instant sixtySecondsAgo = Instant.now().minusSeconds(60);
		boolean online = sixtySecondsAgo.isBefore(lastPing);
		return online;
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

	public void setUserId(Long userId) {
		this.userId = userId;
	}

	public Integer getCapacity() {
		return capacity;
	}

	public void setCapacity(Integer capacity) {
		this.capacity = capacity;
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

	public Instant getLastPing() {
		return lastPing;
	}

	public void setLastPing(Instant lastPing) {
		this.lastPing = lastPing;
	}

	public String getVehicleType() {
		return vehicleType;
	}

	public void setVehicleType(String vehicleType) {
		this.vehicleType = vehicleType;
	}

	public Boolean getIsActive() {
		return isActive;
	}

	public void setIsActive(Boolean isActive) {
		this.isActive = isActive;
	}
}