package com.oceanbank.controller;

import com.oceanbank.dto.AccountResponse;
import com.oceanbank.dto.LoginRequest;
import com.oceanbank.dto.RegisterRequest;
import com.oceanbank.security.SessionManager;
import com.oceanbank.service.AuthService;
import com.oceanbank.service.BankingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final BankingService bankingService;
    private final SessionManager sessionManager;

    public AuthController(
            AuthService authService,
            BankingService bankingService,
            SessionManager sessionManager
    ) {
        this.authService = authService;
        this.bankingService = bankingService;
        this.sessionManager = sessionManager;
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(
            @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        AuthService.AuthenticatedCustomer created = authService.register(request);
        sessionManager.establishSession(httpRequest, created.customerId());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "Account created successfully",
                "account", created.account()
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(
            @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        AuthService.AuthenticatedCustomer authenticated = authService.login(request);
        sessionManager.establishSession(httpRequest, authenticated.customerId());
        return ResponseEntity.ok(Map.of(
                "message", "Signed in successfully",
                "account", authenticated.account()
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        sessionManager.clearSession(httpRequest, httpResponse);
        return ResponseEntity.ok(Map.of("message", "Signed out successfully"));
    }

    @GetMapping("/me")
    public ResponseEntity<AccountResponse> me(HttpServletRequest httpRequest) {
        Long customerId = sessionManager.requireAuthenticatedCustomerId(httpRequest);
        return ResponseEntity.ok(bankingService.getAccountSummary(customerId));
    }
}
