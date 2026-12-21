package com.example.login.auth.dto.update;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdatePasswordRequestDto (
    @NotBlank
    String currentPassword,
    // 회원가입과 같은 규칙
    @NotBlank
    @Size(min = 8)
    String newPassword
){
}
