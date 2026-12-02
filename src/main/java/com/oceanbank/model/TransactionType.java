package com.oceanbank.model;

/**
 * Transaction types stored in the ledger and formatted for customer history.
 */
public enum TransactionType {
    DEPOSIT("Deposit"),
    WITHDRAWAL("Withdrawal"),
    SENT("Sent"),
    RECEIVED("Received");

    private final String displayLabel;

    TransactionType(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }
}
