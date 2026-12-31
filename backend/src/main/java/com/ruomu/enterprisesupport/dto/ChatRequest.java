package com.ruomu.enterprisesupport.dto;

public record ChatRequest(
        String conversationId,
        String message
) {
}