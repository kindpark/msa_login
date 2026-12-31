package com.example.login.auth.service;

import com.example.login.auth.repository.AuthRepository;
import com.example.login.auth.token.RefreshTokenStore;
import com.example.login.global.security.TokenVersionStore;
import com.example.login.auth.dto.GraceEntry;
import com.example.login.auth.dto.TokenPair;
import com.example.login.auth.dto.update.UpdatePasswordRequestDto;
import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.global.common.PasswordPolicy;
import com.example.login.global.event.EventMessage;
import com.example.login.global.security.JwtUtil;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import static com.example.login.auth.service.PasswordResetService.sha256;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true) //읽기 전용으로 조회 성능 향상
public class AuthService {
    private final PasswordEncoder passwordEncoder;
    private final AuthRepository authRepository;
    private final RefreshTokenStore refreshTokenStore;
    private final UsersRepository usersRepository;
    private final JwtUtil jwtUtil;
    private final TokenVersionStore tokenVersionStore;
    private final ApplicationEventPublisher eventPublisher;
    private final StringRedisTemplate redisTemplate;
    private final TransactionTemplate transactionTemplate;
    private static final String LOGIN_FAIL_EMAIL_PREFIX = "login:fail:email:";
    private static final String LOGIN_FAIL_IP_PREFIX = "login:fail:ip:";
    // 로그인한 뒤의 비밀번호 확인 (비밀번호 변경, 탈퇴)
    private static final String PASSWORD_FAIL_PREFIX = "password:fail:";
    // 개인 패스워드
    private static final Integer MAX_PERSONAL_FAIL_COUNT = 5;
    // IP
    private static final Integer MAX_IP_FAIL_COUNT = 50;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    // 아이디(이메일) 찾기
    public List<String> findEmailsByNickname(String nickname) {
        return authRepository.findByNickname(nickname).stream()
                .map(u->maskEmail(u.getEmail())).toList();
    }

    // 비밀번호 직접 변경 (마이페이지용)
    // 모든 기기의 토큰을 폐기한다. 바꾼 기기는 컨트롤러가 커밋 뒤 새 토큰을 줘서 로그인을 유지한다
    @Transactional
    public Users updatePassword(Long userId, UpdatePasswordRequestDto dto) {
        PasswordPolicy.checkLength(dto.newPassword());
        Users user = authRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        verifyCurrentPassword(user, dto.currentPassword());
        int updateCount = authRepository.updateByPassword(user.getId(), passwordEncoder.encode(dto.newPassword()),user.getPasswordHash(), LocalDateTime.now());
        if(updateCount == 0){
            throw new BusinessException(ErrorCode.LOCK_CONFLICT);
        }
        revokeTokenMessage(userId);
        return user;
    }

    // 로그인한 사용자의 현재 비밀번호 확인. 15분에 5번 틀리면 맞는 비밀번호도 막는다.
    // 로그인을 훔친 사람이 비밀번호를 계속 넣어 보는 것을 막는다.
    // - 누구인지 이미 알기 때문에 사용자 ID 로만 센다. IP 를 넣으면 IP 를 바꿔 피할 수 있다
    // - 변경과 탈퇴가 횟수를 같이 쓴다. 따로 세면 두 배로 시도할 수 있다
    public void verifyCurrentPassword(Users user, String rawPassword) {
        String key = PASSWORD_FAIL_PREFIX + user.getId();
        if (isBlocked(key, MAX_PERSONAL_FAIL_COUNT)) {
            throw new BusinessException(ErrorCode.TOO_MANY_RESET_ATTEMPTS);
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
        }
        redisTemplate.delete(key);
    }
    //로그인
    // 이메일이 없는 경우와 비밀번호가 틀린 경우를 같은 에러로 돌려준다.
    // 메시지가 다르면 어떤 이메일이 가입되어 있는지 알아낼 수 있기 때문이다.
    @Transactional
    public Users login(String email, String password, String clientIp){
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        String personalKey = LOGIN_FAIL_EMAIL_PREFIX + sha256(normalizedEmail + "|" + clientIp);
        String ipKey = LOGIN_FAIL_IP_PREFIX + clientIp;
        // 상수 두개 추가하고, 몇번 제한할건지도 보낸다.
        if (isBlocked(personalKey, MAX_PERSONAL_FAIL_COUNT) || isBlocked(ipKey, MAX_IP_FAIL_COUNT)) {
            throw new BusinessException(ErrorCode.TOO_MANY_RESET_ATTEMPTS);
        }

        // 이메일 존재 여부 검증, 비밀번호 검증
        Users user = authRepository.findByEmail(email).orElse(null);
        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

        // 로그인 성공 시 기존 실패 기록 초기화
        redisTemplate.delete(List.of(personalKey));
        redisTemplate.opsForValue().decrement(ipKey);
        return user; // 검증 통과 시 유저 객체 반환
    }
    public TokenPair getTokens(Users user){
        String token = createAccess(user);
        String refreshToken = refreshTokenStore.generate();
        // RTR(토큰 회전) 검증을 위해 DB 또는 Redis에 refreshToken 저장
        refreshTokenStore.saveRefreshToken(user.getId(), refreshToken);
        return new TokenPair(token, refreshToken);
    }
    public void logout(String rawRefresh){
        if(rawRefresh != null){
            refreshTokenStore.consume(rawRefresh);
        }
    }

    // 다른 탭의 교환을 최대 200ms 기다리므로 트랜잭션 없이 돈다 (기다리는 동안 DB 커넥션을 쥐지 않게).
    // 폐기 이벤트만 아래 transactionTemplate 으로 따로 커밋한다
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public TokenPair reissue(String rawRefresh){
        if(rawRefresh == null || rawRefresh.isBlank()){
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            GraceEntry grace = refreshTokenStore.findGrace(rawRefresh);
            if(grace != null){
                return buildGrace(grace);
            }
            // 교환중 키 남기기
            if(refreshTokenStore.markExchanging(rawRefresh)){
                try{
                    Long userId = refreshTokenStore.consume(rawRefresh);
                    // 토큰 소비 성공
                    if (userId == null) {
                        //직전에 막 끝난 경우
                        GraceEntry lateGrace = refreshTokenStore.findGrace(rawRefresh);
                        if(lateGrace != null){
                            return buildGrace(lateGrace);
                        }
                        // 이미 소비된 토큰 재사용인지 확인
                        Long reusedUserId = refreshTokenStore.findUserId(rawRefresh);
                        if (reusedUserId != null) {
                            // 탈취·재사용 감지: 해당 유저의 모든 활성 토큰 즉시 폐기
                            // 같은 클래스 안 호출이라 @Transactional 이 안 걸린다. 커밋해야 outbox 행이 남는다
                            transactionTemplate.executeWithoutResult(status -> revokeTokenMessage(reusedUserId));
                        }
                        throw new BusinessException(ErrorCode.UNAUTHORIZED);
                    }
                    Users user = usersRepository.findById(userId)
                            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
                    TokenPair pair = getTokens(user);
                    refreshTokenStore.saveGrace(rawRefresh, userId, pair.refreshToken());
                    return pair;
                }finally {
                    // 예외 발생 시에도 교환 중 키 정리
                    refreshTokenStore.clearExchanging(rawRefresh);
                }
            }
            // grace는 없지만 교환중 키 있음 -> 10ms 간격으로 20번 확인
            for(int i = 0; i < 20; i++){
                Thread.sleep(10);
                grace = refreshTokenStore.findGrace(rawRefresh);
                if(grace != null){
                    return buildGrace(grace);
                }
                if (!refreshTokenStore.isExchanging(rawRefresh)) {
                    break;
                }
            }
            // 마지막으로 한번 더 확인.
            // 위에서 grace를 못 본 직후에 다른 탭이 grace 저장->교환중 키 삭제까지 끝내면
            // 교환이 성공해도 여기로 오는 문제 때문에
            grace = refreshTokenStore.findGrace(rawRefresh);
            if(grace != null){
                return buildGrace(grace);
            }
            // 끝까지 없다면
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }catch(RedisConnectionFailureException | RedisSystemException e){
            log.warn("redis 연결 오류 {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.AUTH_STORE_UNAVAILABLE);
        }
    }
    // 해당 사용자의 토큰을 전부 폐기하는 메서드
    @Transactional
    public void revokeTokenMessage(Long userId){
        refreshTokenStore.revoke(userId);
        eventPublisher.publishEvent(EventMessage.ofRevoke(userId));
    }

    /**
     * 유틸 메서드들
     */
    private boolean isBlocked(String key, Integer maxFailCount) {
        long count = redisTemplate.opsForValue().increment(key);
        Long expire = redisTemplate.getExpire(key);
        if (expire != null && expire == -1L) {
            redisTemplate.expire(key, LOCK_DURATION); // 만료가 없으면 15분 시간제한을 건다.
        }
        return count > maxFailCount;
    }
    private TokenPair buildGrace(GraceEntry grace){
        Users user = usersRepository.findById(grace.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        String access = createAccess(user);
        return new TokenPair(access, grace.refreshToken());
    }
    //이메일 마스킹 유틸 메서드
    private String maskEmail(String email) {
        int atIndex = email.indexOf("@");
        if (atIndex <= 3) {
            return email.substring(0, 1) + "***" + email.substring(atIndex);
        }
        return email.substring(0, 3) + "***" + email.substring(atIndex);
    }
    private String createAccess(Users user){
        // 지금 버전을 박아 둔다. 나중에 revoke 로 버전이 오르면 이 토큰은 필터에서 거부된다
        long version = tokenVersionStore.current(user.getId());
        return jwtUtil.generateToken(user.getId(), user.getNickname(), user.getRole(), version);
    }
}
