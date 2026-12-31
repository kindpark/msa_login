package com.example.login.integration.x.token;

import com.example.login.global.common.BusinessException;
import com.example.login.global.common.ErrorCode;
import com.example.login.integration.x.Provider;
import com.example.login.integration.x.client.XTokenClient;
import com.example.login.integration.x.dto.XTokenResponse;
import com.example.login.integration.x.entity.ExternalAccount;
import com.example.login.integration.x.repository.ExternalAccountRepository;
import com.example.login.integration.x.service.XAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "integration.x.client", havingValue = "official")
public class XTokenProvider {
    private final TokenCipher tokenCipher;
    private final XTokenClient xTokenClient;
    private final XAccountService xAccountService;
    private final ExternalAccountRepository externalAccountRepository;

    public String getAccessToken(Long userId){
        String accessToken;
        ExternalAccount account = externalAccountRepository.findByUserIdAndProvider(userId, Provider.X.getProvider())
                .orElseThrow(() -> new BusinessException(ErrorCode.X_NOT_CONNECTED));

        if (account.getTokenExpiresAt() != null && account.getTokenExpiresAt().isBefore(LocalDateTime.now())) {
            String refer = account.getRefreshToken();
            if (refer == null) {
                throw new BusinessException(ErrorCode.X_TOKEN_EXPIRED);
            }
            // 토큰을 복호화한다.
            String decryptToken = tokenCipher.decrypt(refer);
            // 새로운 토큰을 받는다. 나는 토큰을 그대로 줘버려서 새로운 토큰을 받을수가 없었다.
            XTokenResponse newToken = xTokenClient.refresh(decryptToken);
            xAccountService.updateTokens(userId, newToken);
            accessToken = newToken.accessToken();
        }else{
            accessToken = tokenCipher.decrypt(account.getAccessToken());
        }
        return accessToken;
    }
}
