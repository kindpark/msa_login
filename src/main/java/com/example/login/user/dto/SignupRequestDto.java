package com.example.login.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequestDto(
    @NotBlank
    @Email
    @Size(max = 100)
    String email,
    @NotBlank
    @Size(min = 8)
    String password,
    @NotBlank
    @Size(max = 50)
    String nickname,
    @NotBlank
    @Pattern(regexp = "^[a-z][a-z0-9_]{3,14}$")
    String handle
){
}
