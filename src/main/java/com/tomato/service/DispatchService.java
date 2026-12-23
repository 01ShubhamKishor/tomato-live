package com.tomato.service;

import org.springframework.stereotype.Service;
import com.tomato.model.Order;

@Service
public class DispatchService {
   
    public void dispatchForOrder(Order order) {
        // TODO: M4 me implement karenge - Nearest rider ko offer bhejna hai
        System.out.println("Dispatch called for order: " + order.getId() + " - M4 me implement hoga");
    }
}