package com.finledger.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "请输入邮箱") @Email(message = "请输入有效的邮箱地址") @Size(max = 190) String email,
        @NotBlank(message = "请输入密码") @Size(min = 8, max = 72, message = "密码长度需为 8-72 位") String password,
        @NotBlank(message = "请输入姓名") @Size(max = 100) String fullName
) {
}
