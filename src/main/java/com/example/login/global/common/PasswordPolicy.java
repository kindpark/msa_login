package com.example.login.global.common;

import java.nio.charset.StandardCharsets;
public final class PasswordPolicy {

    public static final int MAX_BYTES = 72;
    public static void checkLength(String password) {
        if (password == null) {
            return;
        }
        // 인코딩을 꼭 지정한다. 지정하지 않으면 OS 기본값을 써서 Windows 와 Linux 컨테이너에서 결과가 달라질 수 있다
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BusinessException(ErrorCode.PASSWORD_TOO_LONG);
        }
    }
}
