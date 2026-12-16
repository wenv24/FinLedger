package com.finledger.dto;

import jakarta.validation.constraints.Pattern;

public record CreateAccountRequest(
        @Pattern(regexp = "[A-Z]{3}", message = "币种需为 3 位大写字母")
        String currency
) {
}
