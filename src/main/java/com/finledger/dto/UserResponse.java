package com.finledger.dto;

public record UserResponse(
        Long id,
        String email,
        String fullName,
        String role
) {
}
