package com.oceanbank.controller;

import com.oceanbank.dto.AccountResponse;
import com.oceanbank.dto.AmountRequest;
import com.oceanbank.dto.TransactionActionResponse;
import com.oceanbank.dto.TransactionResponse;
import com.oceanbank.dto.TransferRequest;
import com.oceanbank.security.SessionManager;
import com.oceanbank.service.BankingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class BankingController {

    private final BankingService bankingService;
    private final SessionManager sessionManager;

    public BankingController(BankingService bankingService, SessionManager sessionManager) {
        this.bankingService = bankingService;
        this.sessionManager = sessionManager;
    }

    @GetMapping("/me")
    public ResponseEntity<AccountResponse> getMyAccount(HttpServletRequest httpRequest) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.getAccountSummary(customerId));
    }

    @PostMapping("/deposit")
    public ResponseEntity<TransactionActionResponse> deposit(
            @RequestBody AmountRequest request,
            HttpServletRequest httpRequest
    ) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.deposit(customerId, request));
    }

    @PostMapping("/withdraw")
    public ResponseEntity<TransactionActionResponse> withdraw(
            @RequestBody AmountRequest request,
            HttpServletRequest httpRequest
    ) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.withdraw(customerId, request));
    }

    @PostMapping("/transfer")
    public ResponseEntity<TransactionActionResponse> transfer(
            @RequestBody TransferRequest request,
            HttpServletRequest httpRequest
    ) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.transfer(customerId, request));
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<TransactionResponse>> getTransactions(HttpServletRequest httpRequest) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.getTransactionHistory(customerId));
    }
}
