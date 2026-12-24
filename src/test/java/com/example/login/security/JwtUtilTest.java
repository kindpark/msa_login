package com.example.login.security;

import com.example.login.global.security.JwtUtil;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUtilTest {
    JwtUtil jwtUtil;
    KeyPair keys;

    @BeforeEach
    void setUp() throws Exception {
        keys = newKeys();
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "publicKeyString", Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));
        ReflectionTestUtils.setField(jwtUtil, "privateKeyString", Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()));
        jwtUtil.init();
    }

    private static KeyPair newKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    @Test
    void 발급한_토큰에서_값을_꺼낸다() {
        String token = jwtUtil.generateToken(7L, "닉", "USER", 3L);
        assertThat(jwtUtil.parse(token)).contains(new JwtUtil.AccessToken(7L, "USER", 3L));
    }

    @Test
    void ver_가_없는_옛_토큰은_0으로_본다() {
        String token = Jwts.builder().subject("7").claim("role", "USER").signWith(keys.getPrivate()).compact();
        assertThat(jwtUtil.parse(token)).contains(new JwtUtil.AccessToken(7L, "USER", 0L));
    }

    @Test
    void 만료_위조_깨진_토큰은_예외가_아니라_empty() throws Exception {
        String expired = Jwts.builder().subject("7").expiration(new Date(0)).signWith(keys.getPrivate()).compact();
        String forged = Jwts.builder().subject("7").signWith(newKeys().getPrivate()).compact();
        assertThat(jwtUtil.parse(expired)).isEmpty();
        assertThat(jwtUtil.parse(forged)).isEmpty();
        assertThat(jwtUtil.parse("garbage")).isEmpty();
        assertThat(jwtUtil.parse("")).isEmpty();
    }
}
