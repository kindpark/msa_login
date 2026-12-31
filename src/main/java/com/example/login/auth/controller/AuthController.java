package com.example.login.auth.controller;

import com.example.login.auth.dto.LoginRequestDto;
import com.example.login.auth.dto.TokenPair;
import com.example.login.auth.dto.find.FindIdRequestDto;
import com.example.login.auth.dto.find.FindIdResponseDto;
import com.example.login.auth.dto.reset.PasswordResetConfirmDto;
import com.example.login.auth.dto.reset.PasswordResetRequestDto;
import com.example.login.auth.dto.reset.PasswordResetResponseDto;
import com.example.login.auth.service.PasswordResetService;
import com.example.login.auth.service.AuthService;
import com.example.login.auth.dto.update.UpdatePasswordRequestDto;
import com.example.login.global.security.TokenCookieProvider;
import com.example.login.user.entity.Users;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.example.login.global.security.TokenCookieProvider.REFRESH_TOKEN_COOKIE;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final TokenCookieProvider tokenCookieProvider;
    @PostMapping("/login")
    public ResponseEntity<Void> login(
            @Valid @RequestBody LoginRequestDto request,
            HttpServletRequest httpRequest,
            HttpServletResponse response){
        // nginx가 실제 접속 IP로 덮어쓰는 헤더. 없으면 직접 접속한 것
        String clientIp = httpRequest.getHeader("X-Real-IP");
            if (clientIp == null || clientIp.isEmpty()) {
                clientIp = httpRequest.getRemoteAddr();
            }

        Users user = authService.login(request.email(), request.password(), clientIp);
        TokenPair tokenPair = authService.getTokens(user);
        ResponseCookie cookie = tokenCookieProvider.create(tokenPair.accessToken());
        ResponseCookie refreshCookie = tokenCookieProvider.createRefresh(tokenPair.refreshToken());
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        return ResponseEntity.ok().build();
    }
    //로그아웃
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name=REFRESH_TOKEN_COOKIE, required = false) String rawCookie,
            HttpServletResponse response){
        authService.logout(rawCookie);

        ResponseCookie cookie = tokenCookieProvider.expire();
        ResponseCookie refresh = tokenCookieProvider.expireRefresh();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refresh.toString());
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
        passwordResetService.confirm(requestDto.token(), requestDto.newPassword());
        return ResponseEntity.noContent().build();
    }
    //비번 직접 변경
    @PatchMapping("/password")
    public ResponseEntity<Void> updatePassword(
            @AuthenticationPrincipal Long userId, // JWT에서 사용자 PK 추출
            @Valid @RequestBody UpdatePasswordRequestDto requestDto,
            HttpServletResponse response) {

        Users user = authService.updatePassword(userId, requestDto);
        // 다른 기기는 모두 로그아웃되고, 이 기기만 새 토큰으로 이어 간다.
        // 폐기 전에 만들면 새 토큰까지 폐기되므로 반드시 updatePassword 가 끝난 뒤에 만든다
        TokenPair tokenPair = authService.getTokens(user);
        response.addHeader(HttpHeaders.SET_COOKIE, tokenCookieProvider.create(tokenPair.accessToken()).toString());
        response.addHeader(HttpHeaders.SET_COOKIE, tokenCookieProvider.createRefresh(tokenPair.refreshToken()).toString());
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
