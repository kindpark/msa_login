package com.example.login.auth.token;

import com.example.login.auth.dto.GraceEntry;
import com.example.login.global.security.TokenVersionStore;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RefreshTokenStore {
    private final StringRedisTemplate redisTemplate;
    private final TokenVersionStore tokenVersionStore;
    public static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(14);
    private static final String PREFIX = "RT:";
    private static final String USER_SET_PREFIX = "RT:user:";
    private static final String USED_PREFIX = "RT:used:";
    private static final String GRACE = "RT:grace:";
    // 교환
    private static final String EXCHANGING_PREFIX = "RT:exchanging:";
    // 교환 지연 시간
    private static final Duration EXCHANGING_TTL = Duration.ofSeconds(3);
    // 동시 탭 유예. 이 시간 안에 같은 옛 토큰이 다시 오면 재사용으로 보지 않고 같은 새 토큰을 돌려준다
    private static final Duration GRACE_TTL = Duration.ofSeconds(30);
    // 스레드 안전, 인스턴스 하나 재사용
    private static final SecureRandom RANDOM = new SecureRandom();

    // 무작위 32바이트(256bit) → Base64Url(패딩 없음, 43자). 쿠키에 그대로 넣어도 안전한 문자만 나옴
    public String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // 교환 중 키 남기기 (없을 때만 생성 -> true면 내가 선점, false면 이미 다른 요청이 교환 중)
    public boolean markExchanging(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        String key = EXCHANGING_PREFIX + hash(rawToken);
        return Boolean.TRUE.equals(
                redisTemplate.opsForValue().setIfAbsent(key, "1", EXCHANGING_TTL)
        );
    }
    // 교환 중 키 지우기
    public void clearExchanging(String rawToken){
        if(rawToken == null || rawToken.isBlank()){
            return;
        }
        redisTemplate.delete(EXCHANGING_PREFIX + hash(rawToken));
    }
    // 교환 중 키 있는지 보기
    public boolean isExchanging(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }
        // 이 키가 있는가?
        return Boolean.TRUE.equals(
                redisTemplate.hasKey(EXCHANGING_PREFIX + hash(rawToken))
        );
    }
    public void saveRefreshToken(Long userId, String refreshToken){
        String hash = hash(refreshToken);
        String tokenKey = PREFIX + hash;
        String userTokenKey = USER_SET_PREFIX + userId;
        // SET이 성공한 직후 앱이 죽거나 Redis 연결이 끊기면, 토큰 키는 있는데 사용자 Set에는 그 해시가 없는 상태가 됩니다.
        // 그러면 이 토큰은 정상적으로 쓸 수 있는데 revoke가 찾지 못합니다. 비밀번호를 재설정해도 그 토큰 하나는 TTL(최대 14일)까지 살아남습니다.
        // MULTI/EXEC 트랜잭션을 거는 방법으로 막습니다.
        redisTemplate.execute(new SessionCallback<List<Object>>(){
            // 잘못써도 컴파일이 통과하고, 실행중에 터지는 문제를 타입을 명시하여 컴파일할때 잡히도록 설정
            @Override
            @SuppressWarnings("unchecked")
            public <K,V> List<Object> execute(RedisOperations<K, V> operations) throws DataAccessException{
                RedisOperations<String, String> stringOps = (RedisOperations<String, String>) operations;

                stringOps.multi();
                stringOps.opsForValue().set(tokenKey, String.valueOf(userId), REFRESH_TOKEN_TTL);
                stringOps.opsForSet().add(userTokenKey, hash);
                stringOps.expire(userTokenKey, REFRESH_TOKEN_TTL);
                return stringOps.exec();
            }
        });
    }
    // 토큰 1회성 소모
    public Long consume(String rawToken){
        if(rawToken == null || rawToken.isBlank()){
            return null;
        }
        String hash = hash(rawToken);
        String tokenKey = PREFIX + hash;

        // Redis 6.2+ GETDEL 명령어 실행 (조회와 삭제를 한 번에 처리)
        String userIdStr = redisTemplate.opsForValue().getAndDelete(tokenKey);
        if(userIdStr == null){
            return null;
        }
        Long userId = Long.parseLong(userIdStr);
        redisTemplate.opsForSet().remove(USER_SET_PREFIX + userId, hash);
        // 이미 사용된 토큰임을 추적하기 위해 used 해시 -> used를 남긴다
        redisTemplate.opsForValue().set(USED_PREFIX + hash, userIdStr, REFRESH_TOKEN_TTL);

        return userId;
    }
    // 이미 소비됐으면 해당 유저의 userId 반환
    public Long findUserId(String raw){
        // raw가 비었는가, 없는가
        if(raw == null || raw.isBlank()){
            return null;
        }
        String hash = hash(raw);
        String userIdStr = redisTemplate.opsForValue().get(USED_PREFIX + hash);
        return (userIdStr != null) ? Long.parseLong(userIdStr) : null;
    }

    // 특정 사용자의 모든 기기의 토큰을 무효화한다.
    // refresh 전부 삭제 + access 버전 +1. 이미 나간 access 도 다음 요청부터 필터에서 401
    // 부르는 곳: 비번 변경, 비번 재설정, 탈퇴, refresh 재사용 탐지
    public void revoke(Long userId){
        tokenVersionStore.bump(userId);
        String userSetKey = USER_SET_PREFIX + userId;
        Set<String> hashes = redisTemplate.opsForSet().members(userSetKey);
        // 해시의 값이 있다면
        if(hashes != null && !hashes.isEmpty()){
            //token에 키를 리스트형태로 넣는다.
            List<String> tokenKeys = hashes.stream()
                    .map(h-> PREFIX + h)
                    .toList();
            // 지운다.
            redisTemplate.delete(tokenKeys);
        }

        redisTemplate.delete(userSetKey);
    }

    public void saveGrace(String oldRaw, Long userId, String refresh){
        String hash = hash(oldRaw);
        String key = GRACE + hash;
        redisTemplate.opsForValue().set(key, userId + ":" + refresh, GRACE_TTL);
    }

    public GraceEntry findGrace(String raw){
        String hash = hash(raw);
        String key = GRACE + hash;
        String v = redisTemplate.opsForValue().get(key);
        if(v == null){
            return null;
        }
        String[] parts = v.split(":", 2);
        if(parts.length != 2){
            return null;
        }
        Long userId = Long.parseLong(parts[0]);
        String newRefresh = parts[1];

        Boolean isRtValid = redisTemplate.hasKey(PREFIX + hash(newRefresh));
        if(Boolean.FALSE.equals(isRtValid)){
            return null;
        }
        return new GraceEntry(userId, newRefresh);
    }

    /**
     * SHA-256 + Base64Url (패딩 제거) 해싱
     */
    private String hash(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashedBytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashedBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 알고리즘을 사용할 수 없습니다.", e);
        }
    }

}
