package com.example.login.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Date;

@Component
public class JwtUtil {
    @Value("${jwt.public-key}")
    private String publicKeyString;
    @Value("${jwt.private-key}")
    private String privateKeyString;

    private PublicKey publicKey;
    private PrivateKey privateKey;

    // 32자 검증
    @PostConstruct
    public void init() {
        try{
            byte[] publicBytes = decodePemToBytes(publicKeyString);
            byte[] privateBytes = decodePemToBytes(privateKeyString);

            this.publicKey = getPublicKey(publicBytes);
            this.privateKey = getPrivateKey(privateBytes);
        }catch(Exception e){
            throw new IllegalStateException("JWT 키 초기화에 실패했습니다.", e);
        }
    }
        //사용자 이메일 주입받아 JWT ACCESS TOKEN 생성
    // version: 발급 시점의 토큰 버전(TokenVersionStore). 필터가 Redis 값과 비교한다
    public String generateToken(Long id, String nickname, String role, long version){
            Date now = new Date();
        // Access Token: 15분. 만료되면 프론트가 /users/refresh 로 한 번 재발급받는다
        Date validity = new Date(now.getTime() + 1000L * 60 * 15);

            return Jwts.builder()
                    .subject(String.valueOf(id))
                    .claim("nickname", nickname)
                    .claim("role", role)
                    .claim("ver", version)
                    .issuedAt(now)
                    .expiration(validity)
                    .signWith(privateKey)
                    .compact();
    }
    /*
    public String refreshToken(Long id){
        Date now = new Date();
        // Refresh Token: 14일
        Date validity = new Date(now.getTime() + 1000L * 60 * 60 * 24 * 14);
        return Jwts.builder()
                .subject(String.valueOf(id))
                .claim("type", "refresh")
                .issuedAt(now)
                .expiration(validity)
                .signWith(privateKey)
                .compact();
    }
     */
    public String getEmailFromToken(String token) {
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }

    /**
     * 토큰 유효성 및 만료 여부 검증
     */
    public boolean validateToken(String token) {
        try {
            Jwts.parser().verifyWith(publicKey).build().parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }
    // 토큰에서 사용자 ID 추출
    public Long getUserIdFromToken(String token){
        String subject = Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
        return Long.valueOf(subject);
    }
    // 토큰에서 닉네임 추출
    public String getNicknameFromToken(String token){
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .get("nickname", String.class);
    }
    // 토큰에서 버전 추출. ver 가 없는 옛 토큰(이 기능 전에 발급)은 0으로 본다
    public long getVersionFromToken(String token){
        // JSON 숫자는 작으면 Integer 로 읽히므로 Number 로 받아 long 으로 바꾼다
        Object ver = Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .get("ver");
        return ver instanceof Number n ? n.longValue() : 0L;
    }
    // 토큰에서 역할 추출
    public String getRoleFromToken(String token) {
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .get("role", String.class);
    }
    // PEM 형식 문자열(또는 순수 Base64 문자열)을 byte[]로 디코딩
    private byte[] decodePemToBytes(String keyString) {
        String cleanBase64 = keyString
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", ""); // 줄바꿈(\n, \r) 및 공백 제거
        return Base64.getDecoder().decode(cleanBase64);
    }
    // 퍼블릭 키 변환
    private PublicKey getPublicKey(byte[] keyBytes) throws Exception{
        // x509스펙으로 래핑
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        //  key factory를 통해 publickey 객체 생성
        KeyFactory keyFactory = KeyFactory.getInstance("EC");
        return keyFactory.generatePublic(spec);
    }
    // 개인 키 변환
    private PrivateKey getPrivateKey(byte[] keyBytes) throws Exception{
        // pkcs#8 스펙으로 래핑
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);

        // keyFactory를 통해 privatekey 객체 생성(RSA 방식 알고리즘 사용)
        KeyFactory keyFactory = KeyFactory.getInstance("EC");
        return keyFactory.generatePrivate(spec);
    }
}
