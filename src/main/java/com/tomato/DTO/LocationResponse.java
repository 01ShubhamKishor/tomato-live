package com.tomato.DTO;

import io.swagger.v3.oas.annotations.media.Schema;

public class LocationResponse {

    @Schema(example = "1")
    private Long riderId;

    @Schema(example = "28.5355")
    private Double lat;

    @Schema(example = "77.3910")
    private Double lng;

    @Schema(example = "ONLINE")
    private String status;

    @Schema(example = "5")
    private Long lastSeenSecondsAgo;

    @Schema(example = "2026-12-25T13:55:10.123Z")
    private String updatedAt;

    public LocationResponse() {}

    public LocationResponse(Long riderId, Double lat, Double lng, String status, Long lastSeenSecondsAgo, String updatedAt) {
        this.riderId = riderId;
        this.lat = lat;
        this.lng = lng;
        this.status = status;
        this.lastSeenSecondsAgo = lastSeenSecondsAgo;
        this.updatedAt = updatedAt;
    }

    // Getters & Setters
    public Long getRiderId() { return riderId; }
    public void setRiderId(Long riderId) { this.riderId = riderId; }

    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }

    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getLastSeenSecondsAgo() { return lastSeenSecondsAgo; }
    public void setLastSeenSecondsAgo(Long lastSeenSecondsAgo) { this.lastSeenSecondsAgo = lastSeenSecondsAgo; }

    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}
