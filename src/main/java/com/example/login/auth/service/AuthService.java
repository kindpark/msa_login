package com.example.login.auth.service;

import com.example.login.auth.AuthRepository;
import com.example.login.auth.RefreshTokenStore;
import com.example.login.auth.TokenVersionStore;
import com.example.login.auth.dto.GraceEntry;
import com.example.login.auth.dto.TokenPair;
import com.example.login.auth.update.UpdatePasswordRequestDto;
import com.example.login.common.BusinessException;
import com.example.login.common.ErrorCode;
import com.example.login.event.EventMessage;
import com.example.login.security.JwtUtil;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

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
    // 아이디(이메일) 찾기
    //리스트로 받는 이유: 결과가 여러건일 수도 있다. 우리는 이것 중 정확히 하나만 찾는다.
    // 빈 닉네임은 FindIdRequestDto 의 @NotBlank 가 컨트롤러 단계에서 막는다
    public List<String> findEmailsByNickname(String nickname) {
        return authRepository.findByNickname(nickname).stream()
                .map(u->maskEmail(u.getEmail())).toList();
    }

    // 비밀번호 직접 변경 (마이페이지용)
    @Transactional
    public void updatePassword(Long userId, UpdatePasswordRequestDto dto) {
        Users user = authRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (!passwordEncoder.matches(dto.getCurrentPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
        }

        user.changePassword(passwordEncoder.encode(dto.getNewPassword()));
        revokeTokenMessage(userId);
    }
    //로그인
    // 이메일이 없는 경우와 비밀번호가 틀린 경우를 같은 에러로 돌려준다.
    // 메시지가 다르면 어떤 이메일이 가입되어 있는지 알아낼 수 있기 때문이다.
    @Transactional
    public Users login(String email, String password){
        // 1. 이메일 존재 여부 검증
        Users user = authRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        // 2. 비밀번호 일치 여부 검증 (평문 비밀번호 vs 암호화된 DB 비밀번호)
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }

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

    // 이벤트에 transaction하기에 readOnly제외
    // 예외를 던져도 롤백하지 않게 한다. 폐기 이벤트는 outbox에 남는다.
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenPair reissue(String rawRefresh){
        if(rawRefresh == null){
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            Long userId = refreshTokenStore.consume(rawRefresh);
            // userId 있음
            if (userId == null) {
                // 정상 교환된 토큰이면 같은 결과를 돌려준다.
                GraceEntry grace = refreshTokenStore.findGrace(rawRefresh);

                if (grace != null) {
                    Users user = usersRepository.findById(grace.userId())
                            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
                    String access = createAccess(user);
                    return new TokenPair(access, grace.refreshToken());
                }
                // 이미 소비된 토큰 재사용인지 확인
                Long reusedUserId = refreshTokenStore.findUserId(rawRefresh);
                if (reusedUserId != null) {
                    // 탈취·재사용 감지: 해당 유저의 모든 활성 토큰 즉시 폐기
                    revokeTokenMessage(reusedUserId);
                }
                throw new BusinessException(ErrorCode.UNAUTHORIZED);
            }

            Users user = usersRepository.findById(userId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
            TokenPair pair = getTokens(user);
            refreshTokenStore.saveGrace(rawRefresh, userId, pair.refreshToken());
            return pair;
        }catch(RedisConnectionFailureException | RedisSystemException e){
            log.warn("redis 연결 오류 {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.AUTH_STORE_UNAVAILABLE);
        }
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
    // 해당 사용자의 토큰을 전부 폐기하는 메서드
    public void revokeTokenMessage(Long userId){
        refreshTokenStore.revoke(userId);
        eventPublisher.publishEvent(EventMessage.ofRevoke(userId));
    }
}
