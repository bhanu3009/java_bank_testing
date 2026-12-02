package com.oceanbank.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        LocalDateTime date,
        BigDecimal amount,
        BigDecimal balanceAfter,
        String type,
        String referenceNumber,
        String counterpartyAccountNumber,
        String description
) {
}
