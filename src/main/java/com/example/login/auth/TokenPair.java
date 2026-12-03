package com.example.login.auth;

public record TokenPair(
        String accessToken,
        String refreshToken
) {
}
