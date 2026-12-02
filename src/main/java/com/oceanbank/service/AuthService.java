package com.oceanbank.service;

import com.oceanbank.dto.AccountResponse;
import com.oceanbank.dto.LoginRequest;
import com.oceanbank.dto.RegisterRequest;
import com.oceanbank.exception.BankingException;
import com.oceanbank.model.Account;
import com.oceanbank.model.Customer;
import com.oceanbank.repository.AccountRepository;
import com.oceanbank.repository.CustomerRepository;
import com.oceanbank.security.PasswordHasher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{3,50}$");
    private static final int MAX_ACCOUNT_GENERATION_ATTEMPTS = 25;

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final PasswordHasher passwordHasher;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            CustomerRepository customerRepository,
            AccountRepository accountRepository,
            PasswordHasher passwordHasher
    ) {
        this.customerRepository = customerRepository;
        this.accountRepository = accountRepository;
        this.passwordHasher = passwordHasher;
    }

    public record AuthenticatedCustomer(Long customerId, AccountResponse account) {
    }

    @Transactional
    public AuthenticatedCustomer register(RegisterRequest request) {
        if (request == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Registration details are required");
        }

        String name = trimToEmpty(request.name());
        String username = trimToEmpty(request.username()).toLowerCase(Locale.ROOT);
        String password = request.password() == null ? "" : request.password();

        if (name.length() < 2 || name.length() > 100) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Name must be between 2 and 100 characters");
        }
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new BankingException(
                    HttpStatus.BAD_REQUEST,
                    "Username must be 3-50 characters using letters, numbers, '.', '_' or '-'"
            );
        }
        if (password.length() < 6 || password.length() > 128) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Password must be between 6 and 128 characters");
        }
        if (customerRepository.existsByUsernameIgnoreCase(username)) {
            throw new BankingException(HttpStatus.CONFLICT, "Username is already taken");
        }

        String hashedPassword = passwordHasher.hash(password);
        Customer customer = customerRepository.save(new Customer(name, username, hashedPassword));

        String accountNumber = generateUniqueAccountNumber();
        Account account = accountRepository.save(new Account(accountNumber, customer));

        return new AuthenticatedCustomer(customer.getId(), toAccountResponse(customer, account));
    }

    @Transactional(readOnly = true)
    public AuthenticatedCustomer login(LoginRequest request) {
        if (request == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Login credentials are required");
        }

        String username = trimToEmpty(request.username()).toLowerCase(Locale.ROOT);
        String password = request.password() == null ? "" : request.password();

        if (username.isEmpty() || password.isEmpty()) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Username and password are required");
        }

        Customer customer = customerRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new BankingException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));

        if (!passwordHasher.matches(password, customer.getPasswordHash())) {
            throw new BankingException(HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }

        Account account = accountRepository.findByCustomerId(customer.getId())
                .orElseThrow(() -> new BankingException(HttpStatus.INTERNAL_SERVER_ERROR, "Account not found for customer"));

        return new AuthenticatedCustomer(customer.getId(), toAccountResponse(customer, account));
    }

    private String generateUniqueAccountNumber() {
        for (int attempt = 0; attempt < MAX_ACCOUNT_GENERATION_ATTEMPTS; attempt++) {
            StringBuilder sb = new StringBuilder("40");
            for (int i = 0; i < 10; i++) {
                sb.append(secureRandom.nextInt(10));
            }
            String candidate = sb.toString();
            if (!accountRepository.existsByAccountNumber(candidate)) {
                return candidate;
            }
        }
        throw new BankingException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to generate unique account number");
    }

    private static AccountResponse toAccountResponse(Customer customer, Account account) {
        return new AccountResponse(
                customer.getName(),
                customer.getUsername(),
                account.getAccountNumber(),
                account.getBalance()
        );
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
