package com.oceanbank.dto;

import java.math.BigDecimal;

public record TransferRequest(String receiverAccountNumber, BigDecimal amount, String fromAccountNumber) {
}
