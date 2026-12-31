package com.example.login.auth.service;

import com.example.login.auth.repository.AuthRepository;
import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.global.common.PasswordPolicy;
import com.example.login.user.entity.Users;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 비밀번호 재설정 (메일 없이). API_SPEC §3.5
 *
 * 흐름
 *  1) request : 이메일 + 닉네임이 둘 다 맞으면 일회용 토큰을 만들어 "바로 응답으로" 돌려준다
 *               (Redis 에는 토큰의 해시만 15분 저장)
 *  2) 프론트가 그 토큰을 들고 새 비밀번호 화면으로 이동한다
 *  3) confirm : 토큰을 해시해 Redis 에서 꺼내면서 지우고(GETDEL), 그 사용자의 비밀번호를 바꾼다
 *
 * 왜 토큰을 한 번 거치나 (request 에서 바로 비밀번호를 바꾸지 않고)
 *  - "본인 확인"과 "비밀번호 변경"을 나눠 두면, 나중에 메일·문자 인증으로 바꿀 때 1단계만 바꾸면 된다
 *  - 확인을 통과한 화면에서만 바꿀 수 있고, 그 권한은 15분 · 1회로 끝난다
 *
 * Redis 키
 *  pwreset:token:{sha256(token)}  → userId          (TTL 15분)
 *  pwreset:user:{userId}           → sha256(token)   (TTL 15분)  새로 확인하면 옛 토큰을 지우려고
 *  pwreset:attempt:{sha256(email)} → 시도 횟수        (TTL 15분)  닉네임 맞히기 방지 (5회)
 *
 * ⚠ 보안 한계: 닉네임은 공개 정보라, 남의 이메일을 아는 사람은 비밀번호를 바꿀 수 있다.
 *   학습·개발용으로 메일 인증을 뺀 것이고, 배포 전에는 1단계를 메일/문자 인증으로 바꿔야 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final Duration TOKEN_TTL = Duration.ofMinutes(15);
    static final Duration ATTEMPT_WINDOW = Duration.ofMinutes(15);
    static final int MAX_ATTEMPTS = 5;
    static final String TOKEN_KEY = "pwreset:token:";
    static final String USER_KEY = "pwreset:user:";
    static final String ATTEMPT_KEY = "pwreset:attempt:";

    private static final SecureRandom random = new SecureRandom();
    private final AuthRepository authRepository;
    private final StringRedisTemplate redisTemplate;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    @Value("${feature.password-reset.enabled:false}")
    private boolean passwordResetEnabled;
    /** 본인 확인 후 일회용 토큰을 돌려준다. 이메일·닉네임 중 하나라도 틀리면 같은 에러 (어느 쪽이 틀렸는지 알려 주지 않는다) */
    public String request(String email, String nickname) {
        // 메일만 알면 계정 탈취가 가능하여 임시 차단
        if(!passwordResetEnabled ){
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        checkAttempts(email);

        Users user = authRepository.findByEmailAndNickname(email, nickname)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_ACCOUNT_INFO));
        Long userId = user.getId();

        String token = newToken();
        String hash = sha256(token);

        // 이전에 받은 토큰은 무효로 만든다 (가장 최근 확인만 유효)
        String oldHash = redisTemplate.opsForValue().getAndSet(USER_KEY + userId, hash);
        if (oldHash != null) {
            redisTemplate.delete(TOKEN_KEY + oldHash);
        }
        redisTemplate.expire(USER_KEY + userId, TOKEN_TTL);
        redisTemplate.opsForValue().set(TOKEN_KEY + hash, String.valueOf(userId), TOKEN_TTL);

        log.info("비밀번호 재설정 토큰 발급: userId={}", userId);
        return token;


    }

    /** 토큰으로 새 비밀번호를 설정한다. 만료·이미 사용·위조된 토큰은 모두 INVALID_RESET_TOKEN */
    @Transactional
    public void confirm(String token, String newPassword) {
        // 토큰을 꺼내 지우기 전에 검사한다. 뒤에서 막히면 토큰만 날아가서 처음부터 다시 해야 한다
        PasswordPolicy.checkLength(newPassword);
        String hash = sha256(token);
        // 꺼내면서 지운다. get → delete 로 나누면 그 사이 같은 토큰으로 두 번 바꿀 수 있다
        String userIdValue = redisTemplate.opsForValue().getAndDelete(TOKEN_KEY + hash);
        if (userIdValue == null) {
            throw new BusinessException(ErrorCode.INVALID_RESET_TOKEN);
        }
        Long userId = Long.valueOf(userIdValue);

        // 토큰 발급 뒤 탈퇴했다면 @SQLRestriction 때문에 조회되지 않는다 → 같은 에러
        Users user = authRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_RESET_TOKEN));
        int updateCount = authRepository.updateByPassword(user.getId(), passwordEncoder.encode(newPassword),user.getPasswordHash(), LocalDateTime.now());
        if(updateCount == 0){
            throw new BusinessException(ErrorCode.INVALID_RESET_TOKEN);
        }
        // 비밀번호가 실제로 바뀌는 여기서 폐기한다. 1단계(request)에서 하면 확인만 해도 주인이 로그아웃되고,
        // 그 뒤 변경 전까지 새로 만들어진 세션은 살아남는다
        authService.revokeTokenMessage(userId);

        redisTemplate.delete(USER_KEY + userId);
        log.info("비밀번호 재설정 완료: userId={}", userId);
    }

    // 이메일마다 15분에 5번까지. 맞든 틀리든 센다 (성공 횟수를 빼 주면 "맞았다"는 신호가 된다).
    // 키에 이메일 원문 대신 해시를 쓴다: Redis 를 들여다봐도 누가 시도했는지 바로 보이지 않게
    private void checkAttempts(String email) {
        String key = ATTEMPT_KEY + sha256(email.trim().toLowerCase(Locale.ROOT));
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, ATTEMPT_WINDOW);
        }
        if (count != null && count > MAX_ATTEMPTS) {
            throw new BusinessException(ErrorCode.TOO_MANY_RESET_ATTEMPTS);
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 을 찾을 수 없습니다.", e);
        }
    }
}
