package com.finledger.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AccountResponse(
        Long id,
        String accountNumber,
        BigDecimal balance,
        String currency,
        String status,
        Long userId,
        LocalDateTime createdAt
) {
}
