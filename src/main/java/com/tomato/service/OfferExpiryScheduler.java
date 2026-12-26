package com.tomato.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tomato.Repository.OrderRepository;
import com.tomato.Repository.RiderOfferRepository;
import com.tomato.model.Order;
import com.tomato.model.OrderStatus;
import com.tomato.model.RiderOffer;

@Component
public class OfferExpiryScheduler {

	@Autowired
	private RiderOfferRepository offerRepo;

	@Autowired
	private OrderRepository orderRepo;

	@Autowired
	private RiderService riderService;

	// Every 5 seconds, expire old offers and send the order to the next rider
	@Scheduled(fixedRate = 5000)
	@Transactional
	public void expireOffers() {
		List<RiderOffer> expiredOffers = offerRepo.findByStatusAndExpiresAtBefore("PENDING", Instant.now());

		for (RiderOffer offer : expiredOffers) {
			offer.setStatus("EXPIRED");
			offerRepo.saveAndFlush(offer);
			riderService.dispatchToNextRider(offer.getOrderId());
		}
	}

	// Every 10 seconds, retry orders which are READY but got no rider yet
	// This covers the case where no rider was online when the order became READY
	@Scheduled(fixedRate = 10000)
	@Transactional
	public void retryWaitingOrders() {
		List<Order> waitingOrders = orderRepo.findByStatusAndRiderIdIsNull(OrderStatus.READY);

		for (Order order : waitingOrders) {
			Optional<RiderOffer> pendingOffer = offerRepo.findByOrderIdAndStatus(order.getId(), "PENDING");
			if (pendingOffer.isPresent()) {
				continue;
			}
			riderService.dispatchToNextRider(order.getId());
		}
	}
}