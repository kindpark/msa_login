package com.example.login.auth.dto;

public record GraceEntry (
        Long userId,
        String refreshToken
){
}
