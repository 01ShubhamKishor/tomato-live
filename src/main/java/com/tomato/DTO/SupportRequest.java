package com.tomato.DTO;

public class SupportRequest {
	private Long orderId;
	private String question;

	public Long getOrderId() {
		return orderId;
	}

	public void setOrderId(Long o) {
		this.orderId = o;
	}

	public String getQuestion() {
		return question;
	}

	public void setQuestion(String q) {
		this.question = q;
	}
}