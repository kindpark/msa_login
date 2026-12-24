package com.example.login.integration.x;

import com.example.login.integration.x.dto.XConnectionStatusResponseDto;
import com.example.login.integration.x.entity.ExternalAccount;
import com.example.login.integration.x.repository.ExternalAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "integration.x.client",
        havingValue = "fake",
        matchIfMissing = true)
@RequiredArgsConstructor
public class FakeXConnector implements XConnector{
    private final ExternalAccountRepository externalAccountRepository;

    @Override
    public ConnectResult connect(Long userId) {
        XConnectionStatusResponseDto status =  externalAccountRepository.findByUserIdAndProvider(userId, Provider.X.getProvider())
                .map(account -> new XConnectionStatusResponseDto(true, account.getUsername()))
                .orElseGet(() -> {
                    try {
                        ExternalAccount saved = externalAccountRepository.save(ExternalAccount.createFakeX(userId));
                        return new XConnectionStatusResponseDto(true, saved.getUsername());
                    } catch (DataIntegrityViolationException e) {
                        // 동시 요청으로 이미 생성된 경우 재조회하여 정상 응답
                        ExternalAccount existing = externalAccountRepository.findByUserIdAndProvider(userId, Provider.X.getProvider())
                                .orElseThrow();
                        return new XConnectionStatusResponseDto(true, existing.getUsername());
                    }
                });
        return new ConnectResult(status, null);
    }

    // fake 는 X 로 보내지 않으므로 콜백이 올 일이 없다 -> 와도 실패로 처리
    @Override
    public boolean complete(String code, String state, String browserToken) {
        return false;

    }

    // fake 행에는 X 토큰이 없다 -> X 에 알릴 것도 없다
    @Override
    public void revoke(Long userId) {
    }
}
