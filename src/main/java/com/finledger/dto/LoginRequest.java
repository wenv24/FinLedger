package com.finledger.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "请输入邮箱") @Email(message = "请输入有效的邮箱地址") String email,
        @NotBlank(message = "请输入密码") String password
) {
}
