package com.example.login.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class TokenCookieProvider {
    @Value("${cookie.secure:false}")
    private boolean cookieSecure;
    public static final String TOKEN_COOKIE = "user_token";
    public static final String REFRESH_TOKEN_COOKIE = "refresh_token";
    public ResponseCookie create(String token) {
        return build(TOKEN_COOKIE, token, 15 * 60);
    }

    public ResponseCookie createRefresh(String token) {
        return build(REFRESH_TOKEN_COOKIE, token, 14 * 24 * 60 * 60);
    }
    public ResponseCookie expire(){
        return build(TOKEN_COOKIE,"", 0);
    }
    public ResponseCookie expireRefresh(){
        return build(REFRESH_TOKEN_COOKIE,"", 0);
    }

    private ResponseCookie build(String name, String value, long maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .path("/api/v1/users")
                .maxAge(maxAge)
                .sameSite("Strict")
                .build();
    }
}