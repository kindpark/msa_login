package com.example.login.integration.x.token;

import com.example.login.TestcontainersConfiguration;
import com.example.login.common.BusinessException;
import com.example.login.common.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import javax.crypto.AEADBadTagException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

@Slf4j
public class TokenCipherTest {
    private TokenCipher tokenCipher;
    private final Random r = new SecureRandom();
    @BeforeEach
    void setUp() {
        // 매 테스트마다 새 키를 가진 TokenCipher 초기화
        tokenCipher = new TokenCipher(generateRandomBase64Key());
    }

    // 32바이트(256비트) 랜덤 Base64 키 생성 헬퍼
    private String generateRandomBase64Key() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
    @Test
    void encryptToDecrypt(){
        String original = "abc";
        String encryptToken = tokenCipher.encrypt(original);
        String resultToken = tokenCipher.decrypt(encryptToken);

        assertEquals(original, resultToken);
    }

    @Test
    void doubleEncryptCompare(){
        String encryptOnce = tokenCipher.encrypt("abc");
        String encryptTwice = tokenCipher.encrypt("abc");

        // 매번 다른 IV를 쓰므로 암호문은 달라야 함
        assertNotEquals(encryptOnce, encryptTwice);
    }

    @Test
    void changeEncryptOn(){
        String encrypted = tokenCipher.encrypt("abc");

        // Base64 디코딩하여 원본 [IV + 암호문] 바이트 추출
        byte[] decodedBytes = Base64.getDecoder().decode(encrypted);

        // 랜덤한 위치의 바이트 1비트를 무조건 변경 (원래 값과 같아지는 우연 방지)
        int randomIndex = r.nextInt(decodedBytes.length);
        decodedBytes[randomIndex] ^= 1;

        // 변조된 바이트를 다시 Base64로 인코딩
        String tamperedToken = Base64.getEncoder().encodeToString(decodedBytes);

        // 변조된 암호문을 복호화할 때 예외가 터지는지 검증
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> tokenCipher.decrypt(tamperedToken)
        );
        assertInstanceOf(AEADBadTagException.class, exception.getCause());
    }

    @Test
    void anotherKeyOpen(){
        TokenCipher cipherA = new TokenCipher(generateRandomBase64Key());
        TokenCipher cipherB = new TokenCipher(generateRandomBase64Key());
        String encryptedByA = cipherA.encrypt("secret-token-123");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> cipherB.decrypt(encryptedByA)
        );

        // 실제 원인이 GCM 인증 태그 불일치(AEADBadTagException)인지까지 확인
        assertInstanceOf(AEADBadTagException.class, exception.getCause());
    }

    @Test
    void keyLengthException(){
        byte[] key = new byte[16];
        new SecureRandom().nextBytes(key);
        String keyA = Base64.getEncoder().encodeToString(key);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new TokenCipher(keyA)
        );
        assertEquals("AES-256을 위해 키 길이는 반드시 32바이트여야 합니다.", exception.getMessage());
    }

    @Test
    void testNullEncrypt(){
        //TokenCipher cipherNull = new TokenCipher(generateRandomBase64Key());
        assertNull(tokenCipher.encrypt(null));
        assertNull(tokenCipher.decrypt(null));
    }
}
