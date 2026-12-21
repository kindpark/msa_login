package com.example.login.user.dto;

public record UserMeResponseDto (
    Long id,
    String email,
    String nickname,
    String role
){

}
