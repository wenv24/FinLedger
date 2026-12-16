package com.finledger.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TransferRequest(
        @NotBlank(message = "请输入转出账户") String fromAccountNumber,
        @NotBlank(message = "请输入转入账户") String toAccountNumber,
        @NotNull(message = "请输入金额")
        @DecimalMin(value = "0.01", message = "金额需大于等于 0.01")
        @Digits(integer = 15, fraction = 4, message = "金额最多 15 位整数、4 位小数")
        BigDecimal amount,
        @Size(max = 255, message = "备注最多 255 个字符") String description
) {
}
