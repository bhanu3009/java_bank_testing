package com.oceanbank.service;

import com.oceanbank.dto.AmountRequest;
import com.oceanbank.dto.TransactionActionResponse;
import com.oceanbank.dto.TransactionResponse;
import com.oceanbank.dto.TransferRequest;
import com.oceanbank.exception.BankingException;
import com.oceanbank.model.Account;
import com.oceanbank.model.BankTransaction;
import com.oceanbank.model.Customer;
import com.oceanbank.model.TransactionType;
import com.oceanbank.repository.AccountRepository;
import com.oceanbank.repository.BankTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BankingServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private BankTransactionRepository transactionRepository;

    private BankingService bankingService;
    private Customer alice;
    private Account aliceAccount;
    private Customer bob;
    private Account bobAccount;

    @BeforeEach
    void setUp() {
        bankingService = new BankingService(accountRepository, transactionRepository);

        alice = new Customer("Alice", "alice", "hash1");
        ReflectionTestUtils.setField(alice, "id", 1L);
        aliceAccount = new Account("400000000001", alice);
        ReflectionTestUtils.setField(aliceAccount, "id", 101L);
        aliceAccount.setBalance(new BigDecimal("500.00"));

        bob = new Customer("Bob", "bob", "hash2");
        ReflectionTestUtils.setField(bob, "id", 2L);
        bobAccount = new Account("400000000002", bob);
        ReflectionTestUtils.setField(bobAccount, "id", 102L);
        bobAccount.setBalance(new BigDecimal("100.00"));
    }

    @Test
    void depositAddsPositiveAmountAndRecordsTransaction() {
        when(accountRepository.findByCustomerIdForUpdate(1L)).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(BankTransaction.class))).thenAnswer(i -> i.getArgument(0));

        TransactionActionResponse response = bankingService.deposit(1L, new AmountRequest(new BigDecimal("250.50"), null));

        assertThat(response.account().balance()).isEqualByComparingTo("750.50");
        assertThat(response.referenceNumber()).startsWith("DEP-");

        ArgumentCaptor<BankTransaction> txCaptor = ArgumentCaptor.forClass(BankTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getTransactionType()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(txCaptor.getValue().getAmount()).isEqualByComparingTo("250.50");
        assertThat(txCaptor.getValue().getReferenceNumber()).isEqualTo(response.referenceNumber());
    }

    @Test
    void withdrawMoreThanBalanceShowsInsufficientBalanceAndPreservesFunds() {
        when(accountRepository.findByCustomerIdForUpdate(1L)).thenReturn(Optional.of(aliceAccount));

        assertThatThrownBy(() -> bankingService.withdraw(1L, new AmountRequest(new BigDecimal("600.00"), null)))
                .isInstanceOf(BankingException.class)
                .hasMessage("Insufficient balance");

        assertThat(aliceAccount.getBalance()).isEqualByComparingTo("500.00");
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void withdrawOrTransferWithNonOwnedAccountNumberIsRejectedWithForbidden() {
        when(accountRepository.findByCustomerIdForUpdate(1L)).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.findByCustomerId(1L)).thenReturn(Optional.of(aliceAccount));

        assertThatThrownBy(() -> bankingService.withdraw(1L, new AmountRequest(new BigDecimal("50.00"), "400000000002")))
                .isInstanceOf(BankingException.class)
                .satisfies(ex -> assertThat(((BankingException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> bankingService.transfer(1L, new TransferRequest("400000000001", new BigDecimal("50.00"), "400000000002")))
                .isInstanceOf(BankingException.class)
                .satisfies(ex -> assertThat(((BankingException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void transferVerifiesReceiverExistsDifferentAccountAndCreatesSharedReference() {
        when(accountRepository.findByCustomerId(1L)).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.findByAccountNumber("400000000002")).thenReturn(Optional.of(bobAccount));
        when(accountRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.findByIdForUpdate(102L)).thenReturn(Optional.of(bobAccount));
        when(accountRepository.save(any(Account.class))).thenAnswer(i -> i.getArgument(0));
        when(transactionRepository.save(any(BankTransaction.class))).thenAnswer(i -> i.getArgument(0));

        TransactionActionResponse response = bankingService.transfer(
                1L,
                new TransferRequest("400000000002", new BigDecimal("200.00"), "400000000001")
        );

        assertThat(aliceAccount.getBalance()).isEqualByComparingTo("300.00");
        assertThat(bobAccount.getBalance()).isEqualByComparingTo("300.00");
        assertThat(response.referenceNumber()).startsWith("TRF-");

        ArgumentCaptor<BankTransaction> txCaptor = ArgumentCaptor.forClass(BankTransaction.class);
        verify(transactionRepository, times(2)).save(txCaptor.capture());

        List<BankTransaction> saved = txCaptor.getAllValues();
        BankTransaction sentTx = saved.get(0);
        BankTransaction receivedTx = saved.get(1);

        assertThat(sentTx.getTransactionType()).isEqualTo(TransactionType.SENT);
        assertThat(sentTx.getTransactionType().getDisplayLabel()).isEqualTo("Sent");
        assertThat(receivedTx.getTransactionType()).isEqualTo(TransactionType.RECEIVED);
        assertThat(receivedTx.getTransactionType().getDisplayLabel()).isEqualTo("Received");
        assertThat(sentTx.getReferenceNumber()).isEqualTo(receivedTx.getReferenceNumber());
        assertThat(sentTx.getReferenceNumber()).isEqualTo(response.referenceNumber());
    }

    @Test
    void transferRejectsSameAccountOrMissingReceiver() {
        when(accountRepository.findByCustomerId(1L)).thenReturn(Optional.of(aliceAccount));
        when(accountRepository.findByAccountNumber("409999999999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bankingService.transfer(1L, new TransferRequest("400000000001", new BigDecimal("50.00"), null)))
                .isInstanceOf(BankingException.class)
                .hasMessage("Cannot transfer to your own account");

        assertThatThrownBy(() -> bankingService.transfer(1L, new TransferRequest("409999999999", new BigDecimal("50.00"), null)))
                .isInstanceOf(BankingException.class)
                .hasMessage("Receiver account not found");
    }

    @Test
    void historyReturnsDisplayLabelsForCustomer() {
        when(accountRepository.findByCustomerId(1L)).thenReturn(Optional.of(aliceAccount));
        BankTransaction tx = new BankTransaction(
                aliceAccount,
                TransactionType.SENT,
                new BigDecimal("100.00"),
                new BigDecimal("400.00"),
                "TRF-20261202-ABCD1234",
                "400000000002",
                "Transfer to 400000000002"
        );
        when(transactionRepository.findByAccountIdOrderByCreatedAtDescIdDesc(101L)).thenReturn(List.of(tx));

        List<TransactionResponse> history = bankingService.getTransactionHistory(1L);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).type()).isEqualTo("Sent");
        assertThat(history.get(0).referenceNumber()).isEqualTo("TRF-20261202-ABCD1234");
        assertThat(history.get(0).amount()).isEqualByComparingTo("100.00");
    }
}
