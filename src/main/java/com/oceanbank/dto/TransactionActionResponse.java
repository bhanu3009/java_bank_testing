package com.oceanbank.dto;

public record TransactionActionResponse(
        String message,
        String referenceNumber,
        AccountResponse account
) {
}
