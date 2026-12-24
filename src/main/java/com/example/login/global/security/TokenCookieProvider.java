package com.example.login.global.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class TokenCookieProvider {
    @Value("${cookie.secure:false}")
    private boolean cookieSecure;
    private static final String ACCESS_COOKIE_PATH = "/";
    private static final String REFRESH_COOKIE_PATH = "/api/v1/users";
    public static final String TOKEN_COOKIE = "user_token";
    public static final String REFRESH_TOKEN_COOKIE = "refresh_token";
    public ResponseCookie create(String token) {
        return build(TOKEN_COOKIE, token, 15 * 60, ACCESS_COOKIE_PATH);
    }

    public ResponseCookie createRefresh(String token) {
        return build(REFRESH_TOKEN_COOKIE, token, 14 * 24 * 60 * 60, REFRESH_COOKIE_PATH);
    }
    public ResponseCookie expire(){
        return build(TOKEN_COOKIE,"", 0, ACCESS_COOKIE_PATH);
    }
    public ResponseCookie expireRefresh(){
        return build(REFRESH_TOKEN_COOKIE,"", 0, REFRESH_COOKIE_PATH);
    }

    private ResponseCookie build(String name, String value, long maxAge, String path) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .path(path)
                .maxAge(maxAge)
                .sameSite("Strict")
                .build();
    }
}