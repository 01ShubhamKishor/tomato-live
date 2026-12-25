package com.tomato.service;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tomato.Config.JwtUtil;
import com.tomato.DTO.LoginRequest;
import com.tomato.DTO.RegisterRequest;
import com.tomato.Exception.ApiException;
import com.tomato.Repository.CustomerProfileRepository;
import com.tomato.Repository.RestaurantRepository;
import com.tomato.Repository.RiderProfileRepository;
import com.tomato.Repository.UserRepository;
import com.tomato.model.CustomerProfile;
import com.tomato.model.Restaurant;
import com.tomato.model.RiderProfile;
import com.tomato.model.Role;
import com.tomato.model.User;

@Service
public class AuthService {

    @Autowired private UserRepository userRepo;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private PasswordEncoder encoder;
    @Autowired private RiderProfileRepository riderRepo;
    @Autowired private RestaurantRepository restaurantRepo;
    @Autowired private CustomerProfileRepository customerRepo;

    @Transactional
    public Map<String, Object> register(RegisterRequest req) {
        if (req.getEmail() == null || req.getEmail().isBlank() ||
            req.getPassword() == null || req.getRole() == null) {
            throw new ApiException("Email, password, and role are required", HttpStatus.BAD_REQUEST);
        }
        if (req.getPassword().length() < 6) {
            throw new ApiException("Password must be at least 6 characters long", HttpStatus.BAD_REQUEST);
        }
        if (userRepo.findByEmail(req.getEmail()).isPresent()) {
            throw new ApiException("User already exists with this email", HttpStatus.CONFLICT);
        }

        validateFieldsByRole(req);

        User u = new User();
        u.setEmail(req.getEmail());
        u.setPassword(encoder.encode(req.getPassword()));
        u.setRole(req.getRole());
        User savedUser = userRepo.save(u);

        Map<String, Object> res = new HashMap<>();
        res.put("id", savedUser.getId());
        res.put("email", savedUser.getEmail());
        res.put("role", savedUser.getRole().name());

        if (req.getRole() == Role.RIDER) {
            RiderProfile rp = new RiderProfile();
            rp.setUserId(savedUser.getId());
            rp.setLat(null);
            rp.setLng(null);
            rp.setLastPing(null);
            riderRepo.save(rp);

            res.put("capacity", rp.getCapacity());
            res.put("riderProfileId", rp.getId());

        } else if (req.getRole() == Role.RESTAURANT) {
            Restaurant rest = new Restaurant();
            rest.setUserId(savedUser.getId());
            rest.setName(req.getName() != null ? req.getName() : "Restaurant-" + savedUser.getId());
            rest.setAddress(req.getAddress());
            rest.setLat(req.getLat());
            rest.setLng(req.getLng());
            restaurantRepo.save(rest);

            res.put("restaurantId", rest.getId());

        } else if (req.getRole() == Role.CUSTOMER) {
            CustomerProfile cp = new CustomerProfile();
            cp.setUserId(savedUser.getId());
            cp.setName(req.getName());
            cp.setAddress(req.getAddress());
            cp.setLat(req.getLat());
            cp.setLng(req.getLng());
            customerRepo.save(cp);

            res.put("customerProfileId", cp.getId());
        }

        res.put("token", jwtUtil.generate(savedUser.getEmail(), savedUser.getRole().name()));
        return res;
    }

    private void validateFieldsByRole(RegisterRequest req) {
        Role role = req.getRole();

        if (role == Role.CUSTOMER || role == Role.RESTAURANT) {
            if (req.getLat() == null || req.getLng() == null) {
                throw new ApiException(
                    "Latitude (lat) and Longitude (lng) are required for " + role.name(),
                    HttpStatus.BAD_REQUEST
                );
            }
            if (req.getLat() == 0.0 || req.getLng() == 0.0) {
                throw new ApiException(
                    "Invalid coordinates: 'lat' and 'lng' cannot be 0",
                    HttpStatus.BAD_REQUEST
                );
            }
            if (req.getLat() < -90 || req.getLat() > 90 || req.getLng() < -180 || req.getLng() > 180) {
                throw new ApiException("Invalid coordinates: lat must be -90 to 90 and lng -180 to 180", HttpStatus.BAD_REQUEST);
            }
        }

        if (role == Role.RIDER) {
            if (req.getAddress() != null || req.getLat() != null || req.getLng() != null) {
                throw new ApiException(
                    "Fields 'address', 'lat', and 'lng' are not applicable during RIDER registration",
                    HttpStatus.BAD_REQUEST
                );
            }
        }
    }

    public Map<String, Object> login(LoginRequest req) {
        if (req.getEmail() == null || req.getPassword() == null) {
            throw new ApiException("Email and password are required", HttpStatus.BAD_REQUEST);
        }

        User db = userRepo.findByEmail(req.getEmail())
                .orElseThrow(() -> new ApiException("Invalid credentials", HttpStatus.UNAUTHORIZED));

        if (!encoder.matches(req.getPassword(), db.getPassword())) {
            throw new ApiException("Invalid credentials", HttpStatus.UNAUTHORIZED);
        }

        return Map.of(
            "id", db.getId(),
            "token", jwtUtil.generate(db.getEmail(), db.getRole().name()),
            "role", db.getRole().name(),
            "email", db.getEmail()
        );
    }
}
