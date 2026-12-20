package com.example.login.auth.dto.reset;

import com.example.login.common.MaxBytes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class PasswordResetConfirmDto {
    @NotBlank
    @Size(max = 100)
    private String token;
    // 회원가입·비밀번호 변경과 같은 규칙 (bcrypt 는 72바이트까지만 본다)
    @NotBlank
    @Size(min = 8)
    @MaxBytes(72)
    private String newPassword;
}
