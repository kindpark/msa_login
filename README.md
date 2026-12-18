# 회원/인증 서비스 (user-service)

> **MSA 기반 SNS · 피드 시스템**의 회원/인증 서비스입니다.
> 전체 구조, 설계, 장애 실험, 실행 방법은 중심 저장소 **[msa_post_feed](https://github.com/kindpark/msa_post_feed)** 에 정리되어 있습니다.

## 하는 일

- 회원가입, 로그인, 로그아웃, 회원 탈퇴
- JWT 발급 (ES256 개인키로 서명, 다른 서비스는 공개키로 검증만)
- refresh 토큰 로테이션과 재사용 감지 (해시만 Redis에 저장)
- 비밀번호 변경·탈퇴 시 기존 access 토큰 무효화 (토큰 버전 `TV:{userId}`)
- 로그인 시도 횟수 제한 (계정 기준 + IP 기준)
- 비밀번호 재설정
- 프로필, 팔로우 (피드·채팅 서비스에 팔로우 정보 제공)
- X 계정 연동 (OAuth, 토큰은 AES-256-GCM으로 암호화해 저장)
- 회원 탈퇴 등 이벤트를 Outbox로 RabbitMQ에 발행

## 실행

- 포트: `8081`
- DB: `user_db`
- 필요한 환경 변수: `DB_PASSWORD`, `RABBITMQ_PASSWORD`, `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`, `X_TOKEN_KEY`

```bash
./gradlew bootRun
./gradlew test   # Testcontainers 사용, Docker 필요
```

## 관련 문서

- [JWT 무효화 정리](https://miniature-maple-90d.notion.site/12-42af13bfc3e88004a80dfee7f5b0dc37)
- [API 명세](https://miniature-maple-90d.notion.site/API-420f13bfc3e8814eb76dc7a60ed0bb94)
