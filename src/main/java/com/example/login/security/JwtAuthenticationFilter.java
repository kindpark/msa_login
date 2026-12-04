package com.example.login.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.example.login.auth.TokenVersionStore;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.antlr.v4.runtime.Token;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
// AI 참고했는데, 추후 어떤 역할을 하는지 공부하기
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final TokenVersionStore tokenVersionStore;
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {
            String token = null;

            // 요청에서 user_token 쿠키 찾기
            if(request.getCookies() != null){
                for(Cookie cookie : request.getCookies()){
                    if(TokenCookieProvider.TOKEN_COOKIE.equals(cookie.getName())){
                        token = cookie.getValue();
                        break;
                    }
                }
            }

            // 토큰 검증 및 securitycontext에 인증 정보 등록
            if (token != null && jwtUtil.validateToken(token)){
                Long userId = jwtUtil.getUserIdFromToken(token);
                // 서명·만료는 통과했어도, 비번 변경 등으로 버전이 올랐으면 옛 토큰이다.
                // 인증을 안 세우고 넘기면 보호된 주소는 EntryPoint 가 401 로 답한다
                if (!isCurrentVersion(userId, token)) {
                    filterChain.doFilter(request, response);
                    return;
                }
                String role = jwtUtil.getRoleFromToken(token);

                String authoritiyCode = role.startsWith("ROLE_") ? role : "ROLE_" + role;
                List<SimpleGrantedAuthority> authorities = Collections.singletonList(new SimpleGrantedAuthority(authoritiyCode));

                // Principal 위치에 유저 PK(Id) 또는 커스텀 유저 객체를 세팅.
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(userId, null, authorities);

                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
            filterChain.doFilter(request, response);
    }

    // user-service 는 fail-closed: Redis 를 못 읽으면 옛 토큰인지 알 수 없으니 거부한다.
    // 비번·탈퇴를 다루는 서비스라서 장애 때 열어 두는 것보다 막는 쪽이 안전하다
    private boolean isCurrentVersion(Long userId, String token) {
        try {
            return jwtUtil.getVersionFromToken(token) >= tokenVersionStore.current(userId);
        } catch (DataAccessException e) {
            return false;
        }
    }
}
