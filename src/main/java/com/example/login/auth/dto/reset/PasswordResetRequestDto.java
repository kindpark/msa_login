package com.example.login.auth.dto.reset;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class PasswordResetRequestDto {
    @NotBlank
    @Email
    @Size(max = 100)
    private String email;
    // 본인 확인용. 회원가입 닉네임 규칙과 같은 길이
    @NotBlank
    @Size(max = 50)
    private String nickname;
}
