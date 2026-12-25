package com.tomato.Controller;

import com.tomato.DTO.SupportRequest;
import com.tomato.service.SupportService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    @Autowired
    private SupportService supportService;

    @PostMapping("/ask")
    public ResponseEntity<Map<String, Object>> ask(@RequestBody SupportRequest req) {
        return ResponseEntity.ok(supportService.ask(req));
    }
}