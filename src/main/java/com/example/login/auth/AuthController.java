package com.example.login.auth;

import com.example.login.auth.find.FindIdRequestDto;
import com.example.login.auth.find.FindIdResponseDto;
import com.example.login.auth.reset.PasswordResetConfirmDto;
import com.example.login.auth.reset.PasswordResetRequestDto;
import com.example.login.auth.reset.PasswordResetResponseDto;
import com.example.login.auth.reset.PasswordResetService;
import com.example.login.auth.update.UpdatePasswordRequestDto;
import com.example.login.security.JwtUtil;
import com.example.login.security.TokenCookieProvider;
import com.example.login.user.entity.Users;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.example.login.security.TokenCookieProvider.REFRESH_TOKEN_COOKIE;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final JwtUtil jwtUtil;
    private final RefreshTokenStore refreshTokenStore;
    private final TokenCookieProvider tokenCookieProvider;
    @PostMapping("/login")
    public ResponseEntity<Void> login(
            @Valid @RequestBody LoginRequestDto request,
            HttpServletResponse response){
        Users user = authService.login(request.getEmail(), request.getPassword());
        String token = jwtUtil.generateToken(
                        user.getId(),
                        user.getNickname(),
                        user.getRole());
        String refreshToken = refreshTokenStore.generate();
        // RTR(토큰 회전) 검증을 위해 DB 또는 Redis에 refreshToken 저장
        refreshTokenStore.saveRefreshToken(user.getId(), refreshToken);

        ResponseCookie cookie = tokenCookieProvider.create(token);
        ResponseCookie refreshCookie = tokenCookieProvider.createRefresh(refreshToken);

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        return ResponseEntity.ok().build();
    }
    //로그아웃
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletResponse response){
        ResponseCookie cookie = tokenCookieProvider.expire();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return ResponseEntity.ok().build();
    }
    // 아이디(이메일) 찾기
    @PostMapping("/find-id")
    public ResponseEntity<FindIdResponseDto> findEmailsByNickname(@Valid @RequestBody FindIdRequestDto requestDto) {
        List<String> emails = authService.
                findEmailsByNickname(requestDto.getNickname());
        return ResponseEntity.ok(
                new FindIdResponseDto(emails));
    }
    // 비밀번호 재설정 1단계: 이메일 + 닉네임으로 본인 확인 → 일회용 토큰 (API_SPEC §3.5)
    // 틀리면 400 INVALID_ACCOUNT_INFO, 이메일당 15분에 5번 넘으면 429 TOO_MANY_RESET_ATTEMPTS
    @PostMapping("/password-reset")
    public ResponseEntity<PasswordResetResponseDto> requestPasswordReset(@Valid @RequestBody PasswordResetRequestDto requestDto) {
        String token = passwordResetService.request(requestDto.getEmail(), requestDto.getNickname());
        return ResponseEntity.ok(new PasswordResetResponseDto(token));
    }

    // 2단계: 토큰으로 새 비밀번호 설정. 만료·사용된 토큰은 400 INVALID_RESET_TOKEN
    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmDto requestDto) {
        passwordResetService.confirm(requestDto.getToken(), requestDto.getNewPassword());
        return ResponseEntity.noContent().build();
    }
    //비번 직접 변경
    @PatchMapping("/password")
    public ResponseEntity<Void> updatePassword(
            @AuthenticationPrincipal Long userId, // JWT에서 사용자 PK 추출
            @Valid @RequestBody UpdatePasswordRequestDto requestDto) {

        authService.updatePassword(userId, requestDto);
        return ResponseEntity.ok().build();
    }
    @PostMapping("/refresh")
    public ResponseEntity<Void> refreshToken(
            @CookieValue(name=REFRESH_TOKEN_COOKIE, required = false) String rawRefresh,
            HttpServletResponse response
    ){
        TokenPair tokenPair = authService.reissue(rawRefresh);
        ResponseCookie refreshCookie = tokenCookieProvider.createRefresh(tokenPair.refreshToken());
        ResponseCookie accessCookie = tokenCookieProvider.create(tokenPair.accessToken());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        return ResponseEntity.ok().build();
    }
}
