package com.oceanbank.service;

import com.oceanbank.dto.AccountResponse;
import com.oceanbank.dto.AmountRequest;
import com.oceanbank.dto.TransactionActionResponse;
import com.oceanbank.dto.TransactionResponse;
import com.oceanbank.dto.TransferRequest;
import com.oceanbank.exception.BankingException;
import com.oceanbank.model.Account;
import com.oceanbank.model.BankTransaction;
import com.oceanbank.model.TransactionType;
import com.oceanbank.repository.AccountRepository;
import com.oceanbank.repository.BankTransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class BankingService {

    private static final BigDecimal MAX_SINGLE_TRANSACTION = new BigDecimal("10000000.00");
    private static final DateTimeFormatter REF_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final AccountRepository accountRepository;
    private final BankTransactionRepository transactionRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public BankingService(
            AccountRepository accountRepository,
            BankTransactionRepository transactionRepository
    ) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountSummary(Long authenticatedCustomerId) {
        Account account = resolveOwnedAccountReadOnly(authenticatedCustomerId, null);
        return toAccountResponse(account);
    }

    @Transactional
    public TransactionActionResponse deposit(Long authenticatedCustomerId, AmountRequest request) {
        if (request == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Deposit details are required");
        }
        BigDecimal amount = validatePositiveAmount(request.amount());
        Account account = resolveOwnedAccountForUpdate(authenticatedCustomerId, request.accountNumber());

        BigDecimal updatedBalance = account.getBalance().add(amount).setScale(2, RoundingMode.HALF_UP);
        account.setBalance(updatedBalance);
        accountRepository.save(account);

        String reference = generateReferenceNumber("DEP");
        transactionRepository.save(new BankTransaction(
                account,
                TransactionType.DEPOSIT,
                amount,
                updatedBalance,
                reference,
                null,
                "Cash / Account Deposit"
        ));

        return new TransactionActionResponse(
                "Deposit successful",
                reference,
                toAccountResponse(account)
        );
    }

    @Transactional
    public TransactionActionResponse withdraw(Long authenticatedCustomerId, AmountRequest request) {
        if (request == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Withdrawal details are required");
        }
        BigDecimal amount = validatePositiveAmount(request.amount());
        Account account = resolveOwnedAccountForUpdate(authenticatedCustomerId, request.accountNumber());

        if (account.getBalance().compareTo(amount) < 0) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Insufficient balance");
        }

        BigDecimal updatedBalance = account.getBalance().subtract(amount).setScale(2, RoundingMode.HALF_UP);
        account.setBalance(updatedBalance);
        accountRepository.save(account);

        String reference = generateReferenceNumber("WDR");
        transactionRepository.save(new BankTransaction(
                account,
                TransactionType.WITHDRAWAL,
                amount,
                updatedBalance,
                reference,
                null,
                "Account Withdrawal"
        ));

        return new TransactionActionResponse(
                "Withdrawal successful",
                reference,
                toAccountResponse(account)
        );
    }

    @Transactional
    public TransactionActionResponse transfer(Long authenticatedCustomerId, TransferRequest request) {
        if (request == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Transfer details are required");
        }

        String receiverNumber = request.receiverAccountNumber() == null
                ? ""
                : request.receiverAccountNumber().trim();
        if (receiverNumber.isEmpty()) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Receiver account number is required");
        }

        BigDecimal amount = validatePositiveAmount(request.amount());

        // Verify ownership of the acting sender account before proceeding
        Account ownedSender = resolveOwnedAccountReadOnly(authenticatedCustomerId, request.fromAccountNumber());

        if (ownedSender.getAccountNumber().equals(receiverNumber)) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Cannot transfer to your own account");
        }

        Account receiverLookup = accountRepository.findByAccountNumber(receiverNumber)
                .orElseThrow(() -> new BankingException(HttpStatus.NOT_FOUND, "Receiver account not found"));

        // Lock both accounts in deterministic ID order to avoid concurrent deadlocks
        Long senderId = ownedSender.getId();
        Long receiverId = receiverLookup.getId();
        Account sender;
        Account receiver;
        if (senderId < receiverId) {
            sender = lockAccountById(senderId);
            receiver = lockAccountById(receiverId);
        } else {
            receiver = lockAccountById(receiverId);
            sender = lockAccountById(senderId);
        }

        // Re-assert ownership after acquiring lock
        assertAccountOwnership(sender, authenticatedCustomerId);

        if (sender.getBalance().compareTo(amount) < 0) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Insufficient balance");
        }

        BigDecimal senderNewBalance = sender.getBalance().subtract(amount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal receiverNewBalance = receiver.getBalance().add(amount).setScale(2, RoundingMode.HALF_UP);

        sender.setBalance(senderNewBalance);
        receiver.setBalance(receiverNewBalance);
        accountRepository.save(sender);
        accountRepository.save(receiver);

        String sharedReference = generateReferenceNumber("TRF");

        transactionRepository.save(new BankTransaction(
                sender,
                TransactionType.SENT,
                amount,
                senderNewBalance,
                sharedReference,
                receiver.getAccountNumber(),
                "Transfer to " + receiver.getAccountNumber()
        ));

        transactionRepository.save(new BankTransaction(
                receiver,
                TransactionType.RECEIVED,
                amount,
                receiverNewBalance,
                sharedReference,
                sender.getAccountNumber(),
                "Transfer from " + sender.getAccountNumber()
        ));

        return new TransactionActionResponse(
                "Transfer successful",
                sharedReference,
                toAccountResponse(sender)
        );
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactionHistory(Long authenticatedCustomerId) {
        Account account = resolveOwnedAccountReadOnly(authenticatedCustomerId, null);
        return transactionRepository.findByAccountIdOrderByCreatedAtDescIdDesc(account.getId())
                .stream()
                .map(tx -> new TransactionResponse(
                        tx.getCreatedAt(),
                        tx.getAmount(),
                        tx.getBalanceAfter(),
                        tx.getTransactionType().getDisplayLabel(),
                        tx.getReferenceNumber(),
                        tx.getCounterpartyAccountNumber(),
                        tx.getDescription()
                ))
                .toList();
    }

    private Account resolveOwnedAccountReadOnly(Long authenticatedCustomerId, String requestedAccountNumber) {
        Account ownedAccount = accountRepository.findByCustomerId(authenticatedCustomerId)
                .orElseThrow(() -> new BankingException(HttpStatus.NOT_FOUND, "Account not found"));
        verifyRequestedAccountNumber(ownedAccount, requestedAccountNumber, authenticatedCustomerId);
        return ownedAccount;
    }

    private Account resolveOwnedAccountForUpdate(Long authenticatedCustomerId, String requestedAccountNumber) {
        Account ownedAccount = accountRepository.findByCustomerIdForUpdate(authenticatedCustomerId)
                .orElseThrow(() -> new BankingException(HttpStatus.NOT_FOUND, "Account not found"));
        verifyRequestedAccountNumber(ownedAccount, requestedAccountNumber, authenticatedCustomerId);
        return ownedAccount;
    }

    private void verifyRequestedAccountNumber(
            Account ownedAccount,
            String requestedAccountNumber,
            Long authenticatedCustomerId
    ) {
        assertAccountOwnership(ownedAccount, authenticatedCustomerId);
        if (requestedAccountNumber != null && !requestedAccountNumber.trim().isEmpty()) {
            if (!ownedAccount.getAccountNumber().equals(requestedAccountNumber.trim())) {
                throw new BankingException(HttpStatus.FORBIDDEN, "Access denied: you do not own this account");
            }
        }
    }

    private void assertAccountOwnership(Account account, Long authenticatedCustomerId) {
        if (authenticatedCustomerId == null
                || account.getCustomer() == null
                || !account.getCustomer().getId().equals(authenticatedCustomerId)) {
            throw new BankingException(HttpStatus.FORBIDDEN, "Access denied: you do not own this account");
        }
    }

    private Account lockAccountById(Long accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new BankingException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    private BigDecimal validatePositiveAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Amount is required");
        }
        BigDecimal stripped = rawAmount.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Amount cannot have more than 2 decimal places");
        }
        if (rawAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Amount must be greater than zero");
        }
        if (rawAmount.compareTo(MAX_SINGLE_TRANSACTION) > 0) {
            throw new BankingException(HttpStatus.BAD_REQUEST, "Amount exceeds single transaction limit");
        }
        return rawAmount.setScale(2, RoundingMode.HALF_UP);
    }

    private String generateReferenceNumber(String prefix) {
        String datePart = LocalDate.now().format(REF_DATE_FORMAT);
        StringBuilder code = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            code.append(REF_CHARS.charAt(secureRandom.nextInt(REF_CHARS.length())));
        }
        return prefix + "-" + datePart + "-" + code;
    }

    private static AccountResponse toAccountResponse(Account account) {
        return new AccountResponse(
                account.getCustomer().getName(),
                account.getCustomer().getUsername(),
                account.getAccountNumber(),
                account.getBalance()
        );
    }
}
