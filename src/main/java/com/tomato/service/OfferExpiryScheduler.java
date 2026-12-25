package com.tomato.service;

import com.tomato.Repository.RiderOfferRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

@Component
public class OfferExpiryScheduler {

    @Autowired private RiderOfferRepository offerRepo;
    @Autowired private RiderService riderService;

    // Every 5 seconds: expire old offers and send to next rider
    @Scheduled(fixedRate = 5000)
    @Transactional
    public void expireOffers() {
        var expired = offerRepo.findByStatusAndExpiresAtBefore("PENDING", Instant.now());
        for (var offer : expired) {
            offer.setStatus("EXPIRED");
            offerRepo.saveAndFlush(offer);
            riderService.dispatchToNextRider(offer.getOrderId());
        }
    }
}