package com.tomato.service;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Component
public class DispatchWorker {

	@Autowired
	private RiderService riderService;

	// Orders waiting for a rider go in this queue
	private BlockingQueue<Long> queue = new LinkedBlockingQueue<Long>();

	// Called from HTTP request, only puts order in queue and returns fast
	public void addOrder(Long orderId) {
		queue.offer(orderId);
	}

	// Ten worker threads, so ten orders find a rider at the same time
	@PostConstruct
	public void startWorker() {
		for (int i = 0; i < 1; i++) { 
			Thread workerThread = new Thread(new Runnable() {
				public void run() {
					while (true) {
						try {
							Long orderId = queue.take();

							// Small wait so the READY status is saved in DB first
//							Thread.sleep(200);

							riderService.dispatchToNextRider(orderId);
						} catch (Exception e) {
							// One order failing should not stop the worker
							System.out.println("Dispatch failed: " + e.getMessage());
						}
					}
				}
			});
			workerThread.setDaemon(true);
			workerThread.start();
		}
	}
}