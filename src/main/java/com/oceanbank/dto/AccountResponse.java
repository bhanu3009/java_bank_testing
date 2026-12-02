package com.oceanbank.dto;

import java.math.BigDecimal;

public record AccountResponse(
        String name,
        String username,
        String accountNumber,
        BigDecimal balance
) {
}
