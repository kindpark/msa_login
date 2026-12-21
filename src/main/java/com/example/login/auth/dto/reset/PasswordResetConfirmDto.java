package com.example.login.auth.dto.reset;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordResetConfirmDto (
    @NotBlank
    @Size(max = 100)
    String token,
    // 회원가입·비밀번호 변경과 같은 규칙. 72바이트 검사는 서비스에서 PasswordPolicy 로 한다
    @NotBlank
    @Size(min = 8)
    String newPassword
){
}
