package com.oceanbank.controller;

import com.oceanbank.dto.AccountResponse;
import com.oceanbank.dto.AmountRequest;
import com.oceanbank.dto.TransactionActionResponse;
import com.oceanbank.exception.BankingException;
import com.oceanbank.exception.GlobalExceptionHandler;
import com.oceanbank.security.SessionManager;
import com.oceanbank.service.AuthService;
import com.oceanbank.service.BankingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class BankingControllerTest {

    @Mock
    private AuthService authService;

    @Mock
    private BankingService bankingService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        SessionManager sessionManager = new SessionManager();
        AuthController authController = new AuthController(authService, bankingService, sessionManager);
        BankingController bankingController = new BankingController(bankingService, sessionManager);
        mockMvc = MockMvcBuilders.standaloneSetup(authController, bankingController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/accounts/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Please sign in to access your account"));
    }

    @Test
    void loginSessionAccessAndLogoutLifecycleWorks() throws Exception {
        AccountResponse account = new AccountResponse("Aarav", "aarav", "401122334455", new BigDecimal("500.00"));
        when(authService.login(any())).thenReturn(new AuthService.AuthenticatedCustomer(1L, account));
        when(bankingService.getAccountSummary(1L)).thenReturn(account);

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"aarav\",\"password\":\"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.accountNumber").value("401122334455"))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        mockMvc.perform(get("/api/accounts/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(500.00));

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Signed out successfully"));

        mockMvc.perform(get("/api/accounts/me").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void withdrawInsufficientBalanceReturnsBadRequestWithMessage() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionManager.SESSION_CUSTOMER_ID, 1L);

        when(bankingService.withdraw(eq(1L), any(AmountRequest.class)))
                .thenThrow(new BankingException(HttpStatus.BAD_REQUEST, "Insufficient balance"));

        mockMvc.perform(post("/api/accounts/withdraw")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":600}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Insufficient balance"));
    }

    @Test
    void depositReturnsReferenceAndUpdatedBalance() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionManager.SESSION_CUSTOMER_ID, 1L);

        AccountResponse updated = new AccountResponse("Aarav", "aarav", "401122334455", new BigDecimal("750.00"));
        when(bankingService.deposit(eq(1L), any(AmountRequest.class)))
                .thenReturn(new TransactionActionResponse("Deposit successful", "DEP-20261202-ABCD1234", updated));

        mockMvc.perform(post("/api/accounts/deposit")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":250}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceNumber").value("DEP-20261202-ABCD1234"))
                .andExpect(jsonPath("$.account.balance").value(750.00));
    }
}
