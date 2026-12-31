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

        if (isExpired(account)) {
            String refer = account.getRefreshToken();
            if (refer == null) {
                throw new BusinessException(ErrorCode.X_TOKEN_EXPIRED);
            }
            // 토큰을 복호화한다.
            String decryptToken = tokenCipher.decrypt(refer);
            XTokenResponse newToken;
            try {
                // 새로운 토큰을 받는다. 나는 토큰을 그대로 줘버려서 새로운 토큰을 받을수가 없었다.
                newToken = xTokenClient.refresh(decryptToken);
            }catch(BusinessException e){
                if(e.getErrorCode() != ErrorCode.X_TOKEN_EXPIRED){
                    throw e;
                }
                // 200ms 간격으로 15번 DB를 다시 읽는다.
                for (int i = 0; i < 15; i++) {
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new BusinessException(ErrorCode.X_UNAVAILABLE);
                    }
                    // 새로운걸 DB로 부터 읽어온다
                    ExternalAccount freshAccount = externalAccountRepository.findByUserIdAndProvider(userId, Provider.X.getProvider())
                            .orElseThrow(() -> new BusinessException(ErrorCode.X_NOT_CONNECTED));

                    if(!isExpired(freshAccount)){
                        return tokenCipher.decrypt(freshAccount.getAccessToken());
                    }
                }
                // 없다면 예외
                throw e;
            }
            xAccountService.updateTokens(userId, newToken);
            accessToken = newToken.accessToken();
        }else{
            accessToken = tokenCipher.decrypt(account.getAccessToken());
        }
        return accessToken;
    }
    // 만료되었는가 알리는 메서드
    private boolean isExpired(ExternalAccount account){
        return account.getTokenExpiresAt() != null && account.getTokenExpiresAt().isBefore(LocalDateTime.now());
    }
}
