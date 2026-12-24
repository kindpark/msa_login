package com.example.login.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;


 // access 토큰 버전. Redis 키 TV:{userId} → 숫자.
 // access 는 JWT 라서 서버가 한번 발급하면 만료(15분)까지 막을 방법이 없다.
 // 그래서 발급할 때 지금 버전을 ver 클레임에 넣고, 필터가 요청마다 Redis 의 버전과 비교한다.
 //비밀번호 변경 등에서 버전을 +1 하면 그 전에 발급된 access 는 ver 가 작아서 전부 거부된다.

 // - 키가 없으면 0. 한 번도 무효화된 적 없는 사용자
 // - TTL 없음. 지우면 0으로 돌아가서 옛 토큰(ver=0)이 다시 살아난다
 // - post-feed, alarm 필터도 같은 키를 읽는다. 키 이름을 바꾸면 세 서비스를 같이 바꿔야 한다
@Component
@RequiredArgsConstructor
public class TokenVersionStore {
    public static final String PREFIX = "TV:";
    private final StringRedisTemplate redisTemplate;

    public long current(Long userId) {
        String v = redisTemplate.opsForValue().get(PREFIX + userId);
        return v == null ? 0L : Long.parseLong(v);
    }

    // INCR 은 원자적이라 동시에 두 번 불려도 둘 다 반영된다
    public void bump(Long userId) {
        redisTemplate.opsForValue().increment(PREFIX + userId);
    }
}
