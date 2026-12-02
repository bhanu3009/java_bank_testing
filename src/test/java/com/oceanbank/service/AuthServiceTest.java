package com.oceanbank.service;

import com.oceanbank.dto.LoginRequest;
import com.oceanbank.dto.RegisterRequest;
import com.oceanbank.exception.BankingException;
import com.oceanbank.model.Account;
import com.oceanbank.model.Customer;
import com.oceanbank.repository.AccountRepository;
import com.oceanbank.repository.CustomerRepository;
import com.oceanbank.security.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private AccountRepository accountRepository;

    private PasswordHasher passwordHasher;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordHasher = new PasswordHasher();
        authService = new AuthService(customerRepository, accountRepository, passwordHasher);
    }

    @Test
    void registerCreatesCustomerWithUniqueAccountNumberAndZeroBalance() {
        when(customerRepository.existsByUsernameIgnoreCase("aarav")).thenReturn(false);
        when(accountRepository.existsByAccountNumber(anyString())).thenReturn(false);
        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 1L);
            return saved;
        });
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
            Account saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 10L);
            return saved;
        });

        AuthService.AuthenticatedCustomer result = authService.register(
                new RegisterRequest("Aarav Sharma", "Aarav", "secret123")
        );

        assertThat(result.customerId()).isEqualTo(1L);
        assertThat(result.account().name()).isEqualTo("Aarav Sharma");
        assertThat(result.account().username()).isEqualTo("aarav");
        assertThat(result.account().accountNumber()).matches("^40\\d{10}$");
        assertThat(result.account().balance()).isEqualByComparingTo(new BigDecimal("0.00"));
    }

    @Test
    void registerRejectsDuplicateUsername() {
        when(customerRepository.existsByUsernameIgnoreCase("aarav")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("Aarav", "aarav", "secret123")))
                .isInstanceOf(BankingException.class)
                .satisfies(ex -> assertThat(((BankingException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void loginSucceedsWithValidCredentialsAndFailsWithWrongPassword() {
        String hashed = passwordHasher.hash("secret123");
        Customer customer = new Customer("Aarav", "aarav", hashed);
        ReflectionTestUtils.setField(customer, "id", 1L);
        Account account = new Account("401234567890", customer);
        account.setBalance(new BigDecimal("500.00"));

        when(customerRepository.findByUsernameIgnoreCase("aarav")).thenReturn(Optional.of(customer));
        when(accountRepository.findByCustomerId(1L)).thenReturn(Optional.of(account));

        AuthService.AuthenticatedCustomer loggedIn = authService.login(new LoginRequest("aarav", "secret123"));
        assertThat(loggedIn.account().accountNumber()).isEqualTo("401234567890");
        assertThat(loggedIn.account().balance()).isEqualByComparingTo("500.00");

        assertThatThrownBy(() -> authService.login(new LoginRequest("aarav", "wrongpass")))
                .isInstanceOf(BankingException.class)
                .hasMessage("Invalid username or password");
    }
}
