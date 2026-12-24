package com.example.login.user.service;

import com.example.login.auth.repository.AuthRepository;
import com.example.login.auth.service.AuthService;
import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.global.common.PasswordPolicy;
import com.example.login.global.event.EventMessage;
import com.example.login.follow.repository.FollowRepository;
import com.example.login.user.dto.DeleteAccountRequestDto;
import com.example.login.user.dto.SignupRequestDto;
import com.example.login.user.dto.UserMeResponseDto;
import com.example.login.user.dto.UserResponseDto;
import com.example.login.user.entity.Users;
import com.example.login.user.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true) //읽기 전용으로 조회 성능 향상
public class UsersService {
    private final UsersRepository usersRepository;
    private final AuthRepository authRepository;
    private final FollowRepository followRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthService authService;
    @Transactional
    public Long signUp(SignupRequestDto request){
        PasswordPolicy.checkLength(request.password());
        if(usersRepository.existsByEmail(request.email())){
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }
        if(usersRepository.existsByHandle(request.handle())){
            throw new BusinessException(ErrorCode.DUPLICATE_HANDLE);
        }
        // 위 확인과 저장 사이에 같은 이메일로 동시에 가입하면 DB 의 unique 제약이 막고,
        // GlobalExceptionHandler 가 409 로 응답한다.
        Users user = Users.builder()
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .nickname(request.nickname())
                .handle(request.handle())
                .role("USER")
                .build();

        Users savedUser = usersRepository.save(user);
        eventPublisher.publishEvent(EventMessage.ofUserSignup(user.getId()));
        return savedUser.getId();
    }
    @Transactional
    public void deleteAccount(DeleteAccountRequestDto request, Long userId){
        // 1. 회원 조회
        Users user = usersRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));

        // 본인 확인 (일반 로그인 회원의 경우 비밀번호 검증)
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CURRENT_PASSWORD);
        }
        // 회원 상태 변경 및 개인정보 마스킹 (Soft Delete)
        user.withdraw();
        authService.revokeTokenMessage(userId);
        followRepository.deleteAllByUser(userId);

        eventPublisher.publishEvent(EventMessage.ofUserDeleted(userId));
        // (선택) 완전 삭제(Hard Delete)를 원할 경우 위 withdraw() 대신 아래 코드 사용
        //usersRepository.delete(user);
    }
    @Transactional(readOnly = true)
    public UserMeResponseDto getMyInfo(Long userId) {
        Users user = authRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        return new UserMeResponseDto(
                user.getId(),
                user.getEmail(),
                user.getNickname(),
                user.getRole()
        );
    }

    // 임시
    public boolean existsById(Long userId){
        return usersRepository.existsById(userId);
    }

    public UserResponseDto getUserByHandle(String handle){
        Users user = usersRepository.findByHandle(handle)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        return UserResponseDto.from(user);
    }

    // 프론트엔드는 100개씩 나눠서 요청한다. 그보다 많으면 한 번에 너무 큰 IN 쿼리가 나가므로 막는다.
    private static final int MAX_IDS = 100;

    // 닉네임 일괄 조회: 요청한 ID 중 존재하는 사용자만 공개 정보로 돌려준다
    @Transactional(readOnly = true)
    public List<UserResponseDto> getUsersByIds(List<Long> ids){
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > MAX_IDS) {
            throw new BusinessException(ErrorCode.TOO_MANY_IDS);
        }
        List<UserResponseDto> list = usersRepository.findAllById(ids)
                .stream()
                .map(UserResponseDto::from)
                .toList();

        return list;
    }
}
