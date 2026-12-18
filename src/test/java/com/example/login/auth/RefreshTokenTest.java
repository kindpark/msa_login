package com.example.login.auth;

import com.example.login.TestcontainersConfiguration;
import com.example.login.auth.dto.LoginRequestDto;
import com.example.login.auth.service.AuthService;
import com.example.login.security.TokenCookieProvider;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
@SpringBootTest(properites=)
@AutoConfigureMockMvc // 이 어노테이션이 없으면 @Autowired MockMvc에서 빨간 줄 발생
@Import(TestcontainersConfiguration.class)
public class RefreshTokenTest {

    @Autowired
    private MockMvc mockMvc; // 필드 선언 및 @Autowired 확인
    @Autowired
    UsersRepository usersRepository;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    StringRedisTemplate redisTemplate;
    @Autowired
    ObjectMapper objectMapper;
    @Autowired
    AuthService authService;

    private static final String email = "1@1";
    private static final String password = "22222222";

    // 로그인 헬퍼 메서드: MvcResult를 반환하고 쿠키 존재 여부를 명확히 검증
    private MvcResult loginAndGetResult(String email, String password) throws Exception {
        // given
        LoginRequestDto request = new LoginRequestDto(email, password);

        return mockMvc.perform(post("/api/v1/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                // 쿠키가 아직 구현되지 않았을 때 NPE 대신 명확한 테스트 실패 지점 제공
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();
    }

    // 편의용 쿠키 추출 메서드
    private Cookie extractRefreshCookie(MvcResult result) {
        // when
        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    @Test
    @DisplayName("1번: 로그인 성공 시 accessToken과 refreshToken 쿠키를 발급한다")
    void login_success() throws Exception {
        // when
        MvcResult result = loginAndGetResult(email, password);

        Cookie responseBody = result.getResponse().getCookie(TokenCookieProvider.TOKEN_COOKIE);
        assertThat(responseBody).isNotNull();
        String accessToken = responseBody.getValue();
        // then
        assertThat(accessToken).isNotBlank();
    }

    @Test
    @DisplayName("2번: 유효한 refreshToken으로 재발급 시 새로운 토큰으로 로테이션된다")
    void reissue_rotation_success() throws Exception {
        //when
        Cookie cookieA = extractRefreshCookie(loginAndGetResult(email, password));

        MvcResult reissueResult = mockMvc.perform(post("/api/v1/users/refresh")
                        .cookie(cookieA))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("refresh_token"))
                .andReturn();

        // 새 토큰 발급 및 기존 토큰과 다른 값인지 검증 (로테이션 확인)
        Cookie cookieB = extractRefreshCookie(reissueResult);
        assertThat(cookieB.getValue()).isNotBlank();
        assertThat(cookieB.getValue()).isNotEqualTo(cookieA.getValue());
    }
    // refresh 요청 하나 보내고 결과를 돌려준다. 상태 코드 검사는 부르는 쪽에서
    private MvcResult refresh(Cookie refreshCookie) throws Exception {
        return mockMvc.perform(post("/api/v1/users/refresh").cookie(refreshCookie)).andReturn();
    }

    // grace(30초)가 지난 상황을 흉내 낸다. 테스트에서 30초를 실제로 기다리지 않으려고 키를 직접 지운다
    private void expireGrace() {
        Set<String> keys = redisTemplate.keys("RT:grace:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    @Test
    @DisplayName("3번: 교환 직후(30초 안) 같은 토큰이 또 오면 동시 탭으로 보고 같은 새 토큰을 돌려준다")
    void reuseWithinGrace_returnsSamePair() throws Exception {
        Cookie cookieA = extractRefreshCookie(loginAndGetResult(email, password));

        MvcResult first = refresh(cookieA);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        Cookie cookieB = extractRefreshCookie(first);

        // 늦게 온 탭: 같은 A로 바로 다시
        MvcResult second = refresh(cookieA);
        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        Cookie cookieB2 = extractRefreshCookie(second);
        assertThat(cookieB2.getValue()).isEqualTo(cookieB.getValue());

        // 두 탭이 받은 B는 살아 있어야 한다 (revoke 안 됨)
        assertThat(refresh(cookieB).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("4번: grace가 지난 뒤 옛 토큰이 오면 탈취로 보고 401, 그 사용자 refresh 전부 폐기")
    void reuseAfterGrace_revokesAll() throws Exception {
        Cookie cookieA = extractRefreshCookie(loginAndGetResult(email, password));
        Cookie cookieB = extractRefreshCookie(refresh(cookieA));

        expireGrace();

        // 옛 A 재사용 → 401
        assertThat(refresh(cookieA).getResponse().getStatus()).isEqualTo(401);
        // 정상 쪽이 들고 있던 B도 같이 죽어야 한다
        assertThat(refresh(cookieB).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("5번: 교환된 적 없는 토큰(만료·위조)은 401만, 다른 토큰은 안 건드린다")
    void unknownToken_onlyUnauthorized() throws Exception {
        Cookie cookieA = extractRefreshCookie(loginAndGetResult(email, password));

        Cookie forged = new Cookie("refresh_token", "not-a-real-token");
        assertThat(refresh(forged).getResponse().getStatus()).isEqualTo(401);

        // 재사용이 아니라서 revoke가 걸리면 안 됨
        assertThat(refresh(cookieA).getResponse().getStatus()).isEqualTo(200);
    }
    @Test
    @DisplayName("6번: 비번 변경하면 이미 나간 access 도 401, 새로 로그인한 access 는 200")
    void accessInvalidatedAfterPasswordChange() throws Exception {
        Cookie oldAccess = loginAndGetResult(email, password).getResponse().getCookie(TokenCookieProvider.TOKEN_COOKIE);
        mockMvc.perform(get("/api/v1/users/me").cookie(oldAccess)).andExpect(status().isOk());

        String newPassword = "33333333";
        mockMvc.perform(patch("/api/v1/users/password").cookie(oldAccess)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + password + "\",\"newPassword\":\"" + newPassword + "\"}"))
                .andExpect(status().is2xxSuccessful());

        // 서명·만료는 아직 멀쩡하지만 버전이 낮아서 거부
        mockMvc.perform(get("/api/v1/users/me").cookie(oldAccess)).andExpect(status().isUnauthorized());

        // 같은 초 안에 다시 로그인해도 새 토큰은 새 버전이라 통과
        Cookie newAccess = loginAndGetResult(email, newPassword).getResponse().getCookie(TokenCookieProvider.TOKEN_COOKIE);
        mockMvc.perform(get("/api/v1/users/me").cookie(newAccess)).andExpect(status().isOk());
    }

    @Test
    @Disabled("password-reset 플래그 켜진 뒤")
    void passwordRefactorTest(){}

    @BeforeEach
    void clean(){
        // 시도 횟수가 다른 테스트로 새지 않게 redis를 바꾼다.
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushAll();

        usersRepository.deleteAll();
        saveUser(email);
    }
    private Users saveUser(String email){
        return usersRepository.save(Users.builder()
                        .email(email)
                        .passwordHash(passwordEncoder.encode(password))
                        .nickname("nick")
                        .role("USER")
                        .build()
                );
    }
}


 */