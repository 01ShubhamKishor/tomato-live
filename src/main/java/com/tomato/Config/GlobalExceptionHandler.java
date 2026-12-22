package com.tomato.Config;

import org.springframework.http.*; import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestControllerAdvice public class GlobalExceptionHandler {
 @ExceptionHandler(Exception.class) public ResponseEntity<Map<String,Object>> handle(Exception e){ return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()!=null?e.getMessage():"Bad request", "status", "error")); }
}