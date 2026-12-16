package com.finledger.service;

import com.finledger.domain.Transaction;

public record TransactionResult(Transaction transaction, boolean replayed) {
}
