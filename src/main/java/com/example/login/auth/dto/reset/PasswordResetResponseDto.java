package com.example.login.auth.dto.reset;

/** 본인 확인을 통과하면 받는 일회용 토큰. 15분 안에 /password-reset/confirm 에 한 번만 쓸 수 있다 */
public record PasswordResetResponseDto(String token) {
}
