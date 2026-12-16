package com.example.login.auth;

import com.example.login.TestcontainersConfiguration;
import com.example.login.auth.dto.LoginRequestDto;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 로그인 시도 제한을 실제 Redis 로, 컨트롤러부터 확인한다. 구현 방식(클래스·키 이름)에는 기대지 않는다 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LoginAttemptLimitTest {
    // 한도를 다르게 정했으면 여기만 바꾼다
    static final int MAX_PER_ACCOUNT = 5; // 한 IP 에서 한 이메일로
    static final int MAX_PER_IP = 50;     // 한 IP 에서 이메일을 바꿔 가며

    static final String EMAIL = "owner@test.com";
    static final String PASSWORD = "right-password1";
    static final String WRONG = "wrong-password1";
    static final String HOME = "203.0.113.1";
    static final String ATTACKER = "203.0.113.99";

    @Autowired MockMvc mockMvc;
    @Autowired UsersRepository usersRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired ObjectMapper objectMapper;

    @BeforeEach
    void clean() {
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
        usersRepository.deleteAll();
        usersRepository.save(Users.builder().email(EMAIL).passwordHash(passwordEncoder.encode(PASSWORD))
                .nickname("주인").role("USER").build());
    }

    private int login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/v1/users/login")
                        .header("X-Real-IP", ip)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequestDto(email, password))))
                .andReturn().getResponse().getStatus();
    }

    private void fail(String email, String ip, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            assertThat(login(email, WRONG, ip)).isEqualTo(401);
        }
    }

    @Test
    void 첫_로그인은_기록이_없어도_성공한다() throws Exception {
        assertThat(login(EMAIL, PASSWORD, HOME)).isEqualTo(200);
    }

    @Test
    void 한도만큼_틀리면_맞는_비밀번호도_막힌다() throws Exception {
        fail(EMAIL, HOME, MAX_PER_ACCOUNT);
        assertThat(login(EMAIL, WRONG, HOME)).isEqualTo(429);
        assertThat(login(EMAIL, PASSWORD, HOME)).isEqualTo(429);
    }

    @Test
    void 없는_이메일도_똑같이_막힌다() throws Exception {
        fail("nobody@test.com", HOME, MAX_PER_ACCOUNT);
        assertThat(login("nobody@test.com", WRONG, HOME)).isEqualTo(429);
    }

    @Test
    void 이메일_대소문자를_바꿔도_우회하지_못한다() throws Exception {
        fail(EMAIL, HOME, MAX_PER_ACCOUNT);
        assertThat(login("OWNER@test.com", WRONG, HOME)).isEqualTo(429);
    }

    @Test
    void 남이_막혀도_주인은_다른_IP에서_로그인할_수_있다() throws Exception {
        fail(EMAIL, ATTACKER, MAX_PER_ACCOUNT);
        assertThat(login(EMAIL, PASSWORD, ATTACKER)).isEqualTo(429);
        assertThat(login(EMAIL, PASSWORD, HOME)).isEqualTo(200);
    }

    @Test
    void 성공하면_계정_횟수가_초기화된다() throws Exception {
        fail(EMAIL, HOME, MAX_PER_ACCOUNT - 1);
        assertThat(login(EMAIL, PASSWORD, HOME)).isEqualTo(200);
        fail(EMAIL, HOME, MAX_PER_ACCOUNT);
    }

    @Test
    void 한_IP에서_계정을_바꿔_가며_계속_틀리면_막힌다() throws Exception {
        for (int i = 0; i < MAX_PER_IP; i++) {
            fail("user" + i + "@test.com", ATTACKER, 1);
        }
        assertThat(login("another@test.com", WRONG, ATTACKER)).isEqualTo(429);
    }

    @Test
    void 자기_계정으로_로그인해도_IP_횟수는_초기화되지_않는다() throws Exception {
        for (int i = 0; i < MAX_PER_IP - 1; i++) {
            fail("victim" + i + "@test.com", ATTACKER, 1);
        }
        assertThat(login(EMAIL, PASSWORD, ATTACKER)).isEqualTo(200);
        fail("last@test.com", ATTACKER, 1);
        assertThat(login("another@test.com", WRONG, ATTACKER)).isEqualTo(429);
    }

    @Test
    void 키에는_만료가_있고_이메일과_비밀번호_원문이_없다() throws Exception {
        fail(EMAIL, HOME, 1);

        Set<String> keys = redisTemplate.keys("*");
        assertThat(keys).isNotEmpty().noneMatch(k -> k.contains(EMAIL) || k.contains(WRONG));
        assertThat(keys).allSatisfy(k ->
                assertThat(redisTemplate.getExpire(k, TimeUnit.SECONDS)).isPositive());
    }
}
