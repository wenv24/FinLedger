package com.finledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "请输入账号")
        @Size(max = 190, message = "账号长度不能超过 190 个字符")
        String email,
        @NotBlank(message = "请输入密码")
        String password
) {
}
