package com.example.login.auth.dto;

public record TokenPair(
        String accessToken,
        String refreshToken
) {
}
