package com.example.login.common;

import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.global.common.PasswordPolicy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spring 없이 도는 단위 테스트 (Docker 필요 없음) */
class PasswordPolicyTest {

    @Test
    void 영문_72자는_통과하고_73자는_막는다() {
        assertThatCode(() -> PasswordPolicy.checkLength("a".repeat(72))).doesNotThrowAnyException();
        assertTooLong("a".repeat(73));
    }

    @Test
    void 한글은_바이트로_센다_24자_통과_25자_막음() {
        // 한글 한 글자 = UTF-8 3바이트. 24자 = 72바이트, 25자 = 75바이트
        assertThatCode(() -> PasswordPolicy.checkLength("가".repeat(24))).doesNotThrowAnyException();
        assertTooLong("가".repeat(25));
    }

    @Test
    void 글자_수로는_짧아도_바이트가_넘으면_막는다() {
        // 30자지만 90바이트. @Size(max = 72) 같은 글자 수 검사로는 못 막는 경우
        assertTooLong("가".repeat(30));
    }

    @Test
    void null_은_길이_검사에서_통과시킨다() {
        assertThatCode(() -> PasswordPolicy.checkLength(null)).doesNotThrowAnyException();
    }

    private void assertTooLong(String password) {
        assertThatThrownBy(() -> PasswordPolicy.checkLength(password))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PASSWORD_TOO_LONG);
    }
}
