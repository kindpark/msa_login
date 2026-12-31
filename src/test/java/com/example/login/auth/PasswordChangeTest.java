package com.example.login.auth;

import com.example.login.TestcontainersConfiguration;
import com.example.login.auth.dto.LoginRequestDto;
import com.example.login.auth.dto.update.UpdatePasswordRequestDto;
import com.example.login.global.security.TokenCookieProvider;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 비밀번호 변경: 바꾼 기기만 로그인 유지 + 현재 비밀번호 확인 횟수 제한 (탈퇴와 같이 센다) */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PasswordChangeTest {
    static final int MAX_FAIL = 5;
    static final String EMAIL = "password-change@test.com";
    static final String PASSWORD = "right-password1";
    static final String NEW_PASSWORD = "changed-password1";
    static final String WRONG = "wrong-password1";

    @Autowired MockMvc mockMvc;
    @Autowired UsersRepository usersRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired ObjectMapper objectMapper;

    record Device(Cookie access, Cookie refresh) {}

    @BeforeEach
    void clean() {
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();
        usersRepository.deleteAll();
        usersRepository.save(Users.builder().email(EMAIL).passwordHash(passwordEncoder.encode(PASSWORD))
                .nickname("주인").role("USER").build());
    }

    private Device device(MockHttpServletResponse response) {
        Cookie access = response.getCookie(TokenCookieProvider.TOKEN_COOKIE);
        Cookie refresh = response.getCookie("refresh_token");
        assertThat(access).isNotNull();
        assertThat(refresh).isNotNull();
        return new Device(access, refresh);
    }

    private MockHttpServletResponse login(String password) throws Exception {
        return mockMvc.perform(post("/api/v1/users/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequestDto(EMAIL, password))))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse change(Device device, String current) throws Exception {
        return mockMvc.perform(patch("/api/v1/users/password").cookie(device.access())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new UpdatePasswordRequestDto(current, NEW_PASSWORD))))
                .andReturn().getResponse();
    }

    private int withdraw(Device device, String password) throws Exception {
        return mockMvc.perform(delete("/api/v1/users/me").cookie(device.access())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("password", password))))
                .andReturn().getResponse().getStatus();
    }

    private int me(Device device) throws Exception {
        return mockMvc.perform(get("/api/v1/users/me").cookie(device.access())).andReturn().getResponse().getStatus();
    }

    private int refresh(Device device) throws Exception {
        return mockMvc.perform(post("/api/v1/users/refresh").cookie(device.refresh())).andReturn().getResponse().getStatus();
    }

    @Test
    void 바꾼_기기는_새_토큰으로_이어_쓰고_다른_기기는_모두_로그아웃된다() throws Exception {
        Device mine = device(login(PASSWORD));
        Device other = device(login(PASSWORD));
        assertThat(me(other)).isEqualTo(200);

        MockHttpServletResponse response = change(mine, PASSWORD);
        assertThat(response.getStatus()).isEqualTo(200);
        Device renewed = device(response);

        // 다른 기기, 그리고 바꾼 기기의 옛 토큰은 모두 못 쓴다
        assertThat(me(other)).isEqualTo(401);
        assertThat(refresh(other)).isEqualTo(401);
        assertThat(me(mine)).isEqualTo(401);
        assertThat(refresh(mine)).isEqualTo(401);
        // 다른 기기가 옛 토큰으로 갱신을 시도한 뒤에도 바꾼 기기는 살아 있다
        assertThat(me(renewed)).isEqualTo(200);
        assertThat(refresh(renewed)).isEqualTo(200);

        assertThat(login(PASSWORD).getStatus()).isEqualTo(401);
        assertThat(login(NEW_PASSWORD).getStatus()).isEqualTo(200);
    }

    @Test
    void 현재_비밀번호가_틀리면_아무_기기도_로그아웃되지_않는다() throws Exception {
        Device mine = device(login(PASSWORD));

        MockHttpServletResponse response = change(mine, WRONG);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getCookie(TokenCookieProvider.TOKEN_COOKIE)).isNull();
        assertThat(me(mine)).isEqualTo(200);
        assertThat(login(PASSWORD).getStatus()).isEqualTo(200);
    }

    @Test
    void 한도만큼_틀리면_맞는_비밀번호로도_변경과_탈퇴를_못_한다() throws Exception {
        Device mine = device(login(PASSWORD));
        for (int i = 0; i < MAX_FAIL; i++) {
            assertThat(change(mine, WRONG).getStatus()).isEqualTo(400);
        }

        assertThat(change(mine, PASSWORD).getStatus()).isEqualTo(429);
        assertThat(withdraw(mine, PASSWORD)).isEqualTo(429);
        assertThat(me(mine)).isEqualTo(200);
    }

    @Test
    void 변경과_탈퇴는_틀린_횟수를_같이_센다() throws Exception {
        Device mine = device(login(PASSWORD));
        for (int i = 0; i < MAX_FAIL - 1; i++) {
            assertThat(withdraw(mine, WRONG)).isEqualTo(400);
        }
        assertThat(change(mine, WRONG).getStatus()).isEqualTo(400);

        assertThat(withdraw(mine, PASSWORD)).isEqualTo(429);
    }

    @Test
    void 맞히면_틀린_횟수가_초기화된다() throws Exception {
        Device mine = device(login(PASSWORD));
        for (int i = 0; i < MAX_FAIL - 1; i++) {
            assertThat(change(mine, WRONG).getStatus()).isEqualTo(400);
        }
        MockHttpServletResponse response = change(mine, PASSWORD);
        assertThat(response.getStatus()).isEqualTo(200);
        Device renewed = device(response);

        for (int i = 0; i < MAX_FAIL; i++) {
            assertThat(change(renewed, WRONG).getStatus()).isEqualTo(400);
        }
    }

    @Test
    void 횟수_기록에는_만료가_있다() throws Exception {
        change(device(login(PASSWORD)), WRONG);

        Set<String> keys = redisTemplate.keys("password:fail:*");
        assertThat(keys).hasSize(1).allSatisfy(k ->
                assertThat(redisTemplate.getExpire(k, TimeUnit.SECONDS)).isBetween(1L, 900L));
    }
}
