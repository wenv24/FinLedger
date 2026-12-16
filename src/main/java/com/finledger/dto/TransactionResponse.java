package com.finledger.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        Long id,
        String referenceNo,
        String type,
        String status,
        BigDecimal amount,
        String fromAccountNumber,
        String toAccountNumber,
        String description,
        LocalDateTime createdAt
) {
}
