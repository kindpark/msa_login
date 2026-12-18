# user-service (msa_login) 작업 지침

## 1. 개요
- Spring Boot, 포트 8081, 패키지 `com.example.login`, DB `user_db` (MySQL 8.4 기준)
- 같이 도는 서비스: post-feed(8082), alarm(8084). 별도 저장소다. Redis, RabbitMQ는 `sns-infra` compose(git 아님)
- 이 서비스만 JWT를 **서명**한다 (ES256, 개인키). 나머지 둘은 공개키로 검증만 한다
- 이벤트는 outbox(`BEFORE_COMMIT` 기록 → 2초 발송기) 경유로 RabbitMQ `sns.events`에 낸다

## 2. 검증 명령 (수정 후 실행)
- 컴파일: `./gradlew compileJava compileTestJava`
- 테스트: `./gradlew test` (통합 테스트 포함. Testcontainers라 **Docker가 켜져 있어야 함**)
- 한 클래스만: `./gradlew test --tests "com.example.login.auth.RefreshTokenTest"`
- lint 설정은 없다. 없는 명령을 만들어 돌리지 않는다
- 실행할 수 없으면(Docker 꺼짐 등) **할 수 없었다고 밝히고 완료라고 말하지 않는다**

## 3. 코드 규칙
- 에러: `BusinessException(ErrorCode.X)` → 응답 `{code, message, status}`. 응답 래퍼 클래스는 없다. 새로 만들지 않는다
- 스키마: 지금은 `ddl-auto=update`. Flyway 도입 후에는 기존 `V*.sql`을 고치지 않고 새 버전 파일을 만든다
- N+1: 목록은 `findAllById` / `IN` 일괄 조회. Redis도 반복문 안에서 부르지 않는다
- 외부 호출(X API, 다른 서비스)은 `@Transactional` 밖에서 한다
- 로그 금지: 비밀번호, JWT, refresh token, X access/refresh token, OAuth `code`·`codeVerifier`·`state`, X 응답 본문. record를 통째로 로그에 찍지 않는다 (`toString()`이 모든 값을 출력)

## 4. 절대 금지
- 열지 않음: `application-secret.properties`, `.env*`, 개인키 파일, `login.json`, `signup.json`, `cookies.txt`
- `application.properties`는 읽어도 되지만 값이 비밀이면 키 이름만 말한다
- DB 쓰기(DDL/DML) 직접 실행 금지. 필요하면 명령을 주고 사용자가 실행한다. 읽기 쿼리는 가능
- 테스트 약화 금지: 테스트·assert 삭제, `@Disabled` 추가, 기능을 주석으로 막아 테스트를 피하기
- 새 테스트는 일부러 깨뜨려서 실패하는지 확인한다
- 승인 없이: 의존성 추가, 커밋, push, `git reset/checkout --`/브랜치 전환, `docker compose down -v`
- X 유료 API 호출 금지. `integration.x.client`는 사용자가 직접 바꾼다
- 운영 키를 CI(`ci.yml`)나 저장소에 넣지 않는다. CI 키는 테스트 전용 키 쌍

## 5. 작업 방식
- 기본은 **힌트만** 준다 (전역 지침). "구현해줘", "직접 해줘"라고 맡겼을 때만 코드를 쓴다
- 3개 이상 파일, 인증·스키마를 건드릴 때는 코드 전에 계획과 영향 범위(다른 두 서비스 포함)를 먼저 보여 준다
- 힌트를 우회하여 sudo 코드 형태로 주지 않는다.
- JWT 클레임·이벤트 형식을 바꾸면 post-feed, alarm도 같이 바뀌어야 하는지 확인한다
