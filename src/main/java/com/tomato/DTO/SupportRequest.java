package com.tomato.DTO;

import com.fasterxml.jackson.annotation.JsonAlias;

public class SupportRequest {

	@JsonAlias({ "order_id", "id" })
	private Long orderId;

	@JsonAlias({ "message", "query", "text" })
	private String question;

	public Long getOrderId() {
		return orderId;
	}

	public void setOrderId(Long orderId) {
		this.orderId = orderId;
	}

	public String getQuestion() {
		return question;
	}

	public void setQuestion(String question) {
		this.question = question;
	}
}