package com.example.login.user.dto;

import com.example.login.user.entity.Users;

public record UserMeResponseDto (
    Long id,
    String email,
    String nickname,
    String role
){
    public static UserMeResponseDto from(Users user){
        return new UserMeResponseDto(
                user.getId(),
                user.getEmail(),
                user.getNickname(),
                user.getRole()
        );
    }
}
