package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record EvalActorsRequest(

		@Min(0) @Max(500)
		Integer riders,

		@Min(0) @Max(500)
		Integer restaurants,

		@Min(0) @Max(500)
		Integer customers,

		@Valid
		Near near,

		@JsonProperty("rider_capacity")
		@Min(1) @Max(10)
		Integer riderCapacity
) {

	public record Near(Double lat, Double lng) {
	}

	public int ridersOrDefault() {
		return riders == null ? 0 : riders;
	}

	public int restaurantsOrDefault() {
		return restaurants == null ? 0 : restaurants;
	}

	public int customersOrDefault() {
		return customers == null ? 0 : customers;
	}

	public int capacityOrDefault() {
		return riderCapacity == null ? 2 : riderCapacity;
	}

	public double latOrDefault() {
		return near == null || near.lat() == null ? 28.6139 : near.lat();
	}

	public double lngOrDefault() {
		return near == null || near.lng() == null ? 77.2090 : near.lng();
	}
}
