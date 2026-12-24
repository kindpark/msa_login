package com.example.login.auth;

import com.example.login.TestcontainersConfiguration;
import com.example.login.auth.service.PasswordResetService;
import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 비밀번호 재설정 (API_SPEC §3.5, 메일 없이 이메일 + 닉네임 확인) 을 실제 MySQL · Redis 컨테이너로 확인한다.
 */
// 기능은 배포 설정에서 꺼져 있다. 로직은 계속 검증되도록 테스트에서만 켠다
@SpringBootTest(properties = "feature.password-reset.enabled=true")
@Import(TestcontainersConfiguration.class)
class PasswordResetIntegrationTest {

    static final String NICK = "재설정유저";

    @Autowired PasswordResetService passwordResetService;
    @Autowired UsersRepository usersRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired StringRedisTemplate redisTemplate;

    @BeforeEach
    void clean() {
        // 시도 횟수 키가 다른 테스트로 새지 않게 Redis 를 비운다 (테스트 전용 컨테이너라 안전)
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
        usersRepository.deleteAll();
    }

    private Users saveUser(String email) {
        return usersRepository.save(Users.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("old-password1"))
                .nickname(NICK)
                .role("USER")
                .build());
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(expected);
    }

    @Test
    void 이메일과_닉네임이_맞으면_받은_토큰으로_비밀번호를_바꾼다() {
        Users user = saveUser("reset@test.com");

        String token = passwordResetService.request("reset@test.com", NICK);
        passwordResetService.confirm(token, "new-password1");

        String hash = usersRepository.findById(user.getId()).orElseThrow().getPasswordHash();
        assertThat(passwordEncoder.matches("new-password1", hash)).isTrue();
        assertThat(passwordEncoder.matches("old-password1", hash)).isFalse();
    }

    @Test
    void 닉네임이_틀리거나_없는_이메일이면_같은_에러() {
        saveUser("wrong@test.com");

        assertError(() -> passwordResetService.request("wrong@test.com", "다른닉네임"), ErrorCode.INVALID_ACCOUNT_INFO);
        assertError(() -> passwordResetService.request("nobody@test.com", NICK), ErrorCode.INVALID_ACCOUNT_INFO);
    }

    @Test
    void 같은_이메일로_5번_넘게_시도하면_막는다() {
        saveUser("brute@test.com");
        for (int i = 0; i < 5; i++) {
            assertError(() -> passwordResetService.request("brute@test.com", "추측" ), ErrorCode.INVALID_ACCOUNT_INFO);
        }
        // 6번째는 닉네임이 맞아도 막힌다 (맞았는지 여부를 알려 주지 않으려고)
        assertError(() -> passwordResetService.request("brute@test.com", NICK), ErrorCode.TOO_MANY_RESET_ATTEMPTS);
    }

    @Test
    void 같은_토큰은_두_번_쓸_수_없다() {
        saveUser("once@test.com");
        String token = passwordResetService.request("once@test.com", NICK);

        passwordResetService.confirm(token, "new-password1");

        assertError(() -> passwordResetService.confirm(token, "another-pass1"), ErrorCode.INVALID_RESET_TOKEN);
    }

    @Test
    void 위조된_토큰은_거부한다() {
        assertError(() -> passwordResetService.confirm("made-up-token", "new-password1"), ErrorCode.INVALID_RESET_TOKEN);
    }

    @Test
    void 다시_확인받으면_이전_토큰은_무효가_된다() {
        saveUser("twice@test.com");
        String oldToken = passwordResetService.request("twice@test.com", NICK);
        String newToken = passwordResetService.request("twice@test.com", NICK);

        assertThat(newToken).isNotEqualTo(oldToken);
        assertError(() -> passwordResetService.confirm(oldToken, "new-password1"), ErrorCode.INVALID_RESET_TOKEN);
        passwordResetService.confirm(newToken, "new-password1");
    }

    @Test
    void Redis_에는_원본_토큰이_아니라_해시만_남는다() {
        saveUser("hash@test.com");
        String token = passwordResetService.request("hash@test.com", NICK);

        assertThat(redisTemplate.keys("pwreset:token:*"))
                .hasSize(1)
                .noneMatch(key -> key.contains(token));
    }
}
