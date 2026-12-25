package com.tomato.Controller;

import com.tomato.DTO.SupportRequest;
import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RiderLocationRepository;
import com.tomato.model.Order;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    @Autowired OrderRepository orders;
    @Autowired RiderLocationRepository riderLocations;

    // POST /api/support/ask - AI Support - DB se real status dekh ke jawab dega
    @PostMapping("/ask")
    public ResponseEntity<?> ask(@RequestBody SupportRequest req) {
        if (req.getOrderId() == null) {
            return ResponseEntity.status(400).body(Map.of("error", "Invalid input", "answer", "OrderId bhejo, tabhi bata paunga."));
        }

        var opt = orders.findById(req.getOrderId());
        if (opt.isEmpty()) {
            // Jhootha status mat banana - Saaf bol do nahi mila
            return ResponseEntity.ok(Map.of(
                "orderId", req.getOrderId(),
                "answer", "Ye order mujhe DB me nahi mila. OrderId check karke dobara bhejo."
            ));
        }

        Order o = opt.get();
        String q = req.getQuestion() != null ? req.getQuestion().toLowerCase() : "";

        // Late hone ka reason nikalo - DB ke time se
        String lateReason = getLateReason(o);
        String statusHindi = getStatusHindi(o);

        String answer;

        // User ne kya pucha, us hisab se jawab
        if (q.contains("kahan") || q.contains("where") || q.contains("track") || q.contains("pahuncha")) {
            // "Mera order kahan hai?"
            if (o.getStatus().name().equals("DELIVERED")) {
                answer = "Tumhara order #" + o.getId() + " deliver ho gaya hai. Enjoy karo!";
            } else if (o.getStatus().name().equals("PLACED")) {
                answer = "Tumhara order #" + o.getId() + " abhi " + statusHindi + " hai. Restaurant ne abhi accept nahi kiya hai. " + lateReason;
            } else if (o.getStatus().name().equals("ACCEPTED")) {
                answer = "Tumhara order #" + o.getId() + " restaurant me ban raha hai. " + lateReason;
            } else if (o.getStatus().name().equals("READY")) {
                if (o.getRiderId() == null) {
                    answer = "Tumhara order #" + o.getId() + " ban gaya hai, ab rider ka wait ho raha hai. " + lateReason;
                } else {
                    answer = "Tumhara order #" + o.getId() + " ban gaya hai aur Rider #" + o.getRiderId() + " ko assign ho gaya hai, wo pick karne aa raha hai. " + lateReason;
                }
            } else if (o.getStatus().name().equals("PICKED_UP")) {
                answer = "Tumhara order #" + o.getId() + " Rider #" + o.getRiderId() + " ne pick kar liya hai aur tumhare paas aa raha hai. " + lateReason;
            } else if (o.getStatus().name().equals("CANCELLED")) {
                answer = "Tumhara order #" + o.getId() + " cancel ho gaya hai. Payment failed hoga ya restaurant ne cancel kiya hoga.";
            } else {
                answer = "Tumhara order #" + o.getId() + " abhi " + statusHindi + " hai. " + lateReason;
            }
        } else if (q.contains("late") || q.contains("der") || q.contains("kab") || q.contains("time") || q.contains("eta")) {
            // "Late kyu hai? Kab aayega?"
            answer = "Tumhara order #" + o.getId() + " abhi " + statusHindi + " hai. " + lateReason;
        } else {
            // Koi bhi aur sawal - General jawab, lekin DB ka status ke saath
            answer = "Tumhara order #" + o.getId() + " abhi " + statusHindi + " hai. Payment: " + o.getPaymentStatus() + ". " + lateReason;
        }

        return ResponseEntity.ok(Map.of(
            "orderId", o.getId(),
            "status", o.getStatus().name(),
            "paymentStatus", o.getPaymentStatus(),
            "riderId", o.getRiderId() != null ? o.getRiderId() : 0,
            "lateReason", lateReason,
            "answer", answer
        ));
    }

    // Late hone ka reason - DB ke time se nikalenge, apne man se nahi
    private String getLateReason(Order o) {
        Instant now = Instant.now();

        // 1. Restaurant late hai? - ACCEPTED hue 15 min se zyada ho gaya, abhi tak READY nahi hua
        if (o.getStatus().name().equals("ACCEPTED") && o.getAcceptedAt() != null) {
            long min = Duration.between(o.getAcceptedAt(), now).toMinutes();
            if (min > 15) return "Late hone ka reason: Restaurant late hai, order banane me " + min + " min se zyada lag gaya hai.";
            return "Restaurant order bana raha hai, thoda wait karo.";
        }

        // 2. Rider nahi mila? - READY hue 5 min ho gaya, abhi tak rider assign nahi hua
        if (o.getStatus().name().equals("READY") && o.getReadyAt() != null) {
            long min = Duration.between(o.getReadyAt(), now).toMinutes();
            if (o.getRiderId() == null && min > 5) return "Late hone ka reason: Paas me koi rider khaali nahi hai, isliye rider assign hone me time lag raha hai.";
            if (o.getRiderId() == null) return "Rider assign ho raha hai, 1-2 min me ho jayega.";
            return "Rider pick karne aa raha hai.";
        }

        // 3. Rider late hai? - PICKED_UP hue 20 min se zyada ho gaya
        if (o.getStatus().name().equals("PICKED_UP") && o.getPickedUpAt() != null) {
            long min = Duration.between(o.getPickedUpAt(), now).toMinutes();
            if (min > 20) return "Late hone ka reason: Rider late hai, traffic me fasa hua lag raha hai ya door se aa raha hai. Pick kiye hue " + min + " min ho gaye hain.";
            return "Rider raste me hai, traffic ke hisab se 10-15 min me pahunch jayega.";
        }

        // 4. Payment pending hai? - PLACED me hi atka hai
        if (o.getStatus().name().equals("PLACED")) {
            if ("PENDING".equals(o.getPaymentStatus())) return "Late hone ka reason: Payment abhi pending hai, payment succeed hote hi restaurant order accept karega.";
            return "Restaurant ne abhi order accept nahi kiya hai.";
        }

        return "Sab thik chal raha hai, koi dikkat nahi hai.";
    }

    private String getStatusHindi(Order o) {
        return switch (o.getStatus().name()) {
            case "PLACED" -> "PLACED (order mil gaya hai)";
            case "ACCEPTED" -> "ACCEPTED (restaurant ne accept kar liya)";
            case "READY" -> "READY (khana ban gaya)";
            case "PICKED_UP" -> "PICKED_UP (rider ne utha liya)";
            case "DELIVERED" -> "DELIVERED (pahunch gaya)";
            case "CANCELLED" -> "CANCELLED (cancel ho gaya)";
            default -> o.getStatus().name();
        };
    }
}