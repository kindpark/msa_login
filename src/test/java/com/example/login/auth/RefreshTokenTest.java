package com.example.login.auth;

import com.example.login.TestcontainersConfiguration;
import com.example.login.security.TokenCookieProvider;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=create-drop")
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
    @Test
    void pastRefreshTokenUse() throws Exception{
        Cookie cookieA = extractRefreshCookie(loginAndGetResult(email, password));
        mockMvc.perform(post("/api/v1/users/refresh")
                .cookie(cookieA))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/users/refresh")
                        .cookie(cookieA))
                .andExpect(status().isUnauthorized());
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
