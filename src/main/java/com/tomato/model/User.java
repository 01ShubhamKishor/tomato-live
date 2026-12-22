package com.tomato.model;

import jakarta.persistence.*;
@Entity @Table(name="users")
public class User {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) 
 private Long id;
 private String email;
 private String password;
 private String role;
 private Integer capacity=2; 
 private Double lat; 
 private Double lng; 
 private Long lastPing;
 
 public Long getId()
 {
	 return id;
 } 
 public void setId(Long id){this.id=id;}
 public String getEmail(){return email;} public void setEmail(String e){this.email=e;}
 public String getPassword(){return password;} public void setPassword(String p){this.password=p;}
 public String getRole(){return role;} public void setRole(String r){this.role=r;}
 public Integer getCapacity(){return capacity;} public void setCapacity(Integer c){this.capacity=c;}
 public Double getLat(){return lat;} public void setLat(Double l){this.lat=l;}
 public Double getLng(){return lng;} public void setLng(Double l){this.lng=l;}
 public Long getLastPing(){return lastPing;} public void setLastPing(Long t){this.lastPing=t;}
}