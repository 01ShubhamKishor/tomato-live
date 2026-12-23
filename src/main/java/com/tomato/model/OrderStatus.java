package com.tomato.model;


public enum OrderStatus {
    PLACED,     // Customer ne order kiya, payment pending
    ACCEPTED,   // Payment succeeded / Restaurant ne accept kiya
    READY,      // Khana ban gaya, ab Dispatch shuru hoga
    PICKED_UP,  // Rider ne utha liya
    DELIVERED,  // Customer ko mil gaya
    CANCELLED   // Beech me cancel, DELIVERED ke baad nahi ho sakta
}