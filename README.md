## 실행 방법
1. `src/main/resources/application-example.yaml`을 복사해 `application.yaml`로 저장
2. `jwt.secret.key`에 Base64 인코딩된 32바이트 이상 키 입력
   (PowerShell 생성 예시)
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
3. `application-example.yaml`에서는 채팅 Redis 모드가 켜져 있으므로 먼저 `docker compose up -d redis`로 Redis를 실행한 뒤 앱을 실행

## 도전 기능

### 일정 검색 (QueryDSL)

`GET /todo-search?title=회의&startDate=2026-01-01T00:00:00&endDate=2026-12-31T23:59:59&managerNickname=kim&page=1&size=10`

모든 조건은 선택값입니다. 제목과 담당자 닉네임은 부분 일치하며, 날짜는 생성일(`createdAt`) 기준이고 최신순으로 반환합니다. 응답은 `id`, `title`, `managerCount`, `commentCount`만 포함합니다. `Projections.constructor`로 DTO 필드만 선택하고, 담당자 닉네임 조건은 `exists`, 담당자와 댓글 수는 상관 서브쿼리로 계산해 목록 행 중복과 불필요한 엔티티 로딩을 피합니다.

각 조건은 `TodoRepositoryImpl`의 `BooleanExpression` 반환 메서드로 분리했습니다. 제목·시작일·종료일·담당자 닉네임 조건을 목록 쿼리와 count 쿼리가 같은 메서드로 구성하므로 둘 사이에 조건이 어긋나는 일을 줄입니다. 인자가 `null` 또는 공백이면 해당 메서드가 `null`을 반환하고 QueryDSL이 그 조건을 제외합니다.

### 매니저 등록 요청 로그

매니저 등록 요청마다 `log` 테이블에 요청자, 일정, 등록 대상, 생성 시각을 남깁니다. 로그 저장 서비스는 `Propagation.REQUIRES_NEW`로 별도 트랜잭션을 열기 때문에 이후 등록 검증이나 저장이 실패해도 로그 트랜잭션은 커밋됩니다.

### 익명 실시간 채팅

STOMP WebSocket 연결 주소는 `/ws/chat`입니다. `/topic/chat`을 구독하고 `/app/chat.send`로 `{ "nickname": "익명", "content": "안녕하세요" }`를 보내면 구독자에게 메시지와 서버 생성 시각이 브로드캐스트됩니다. 닉네임을 생략하면 `익명`으로 표시되고 메시지는 최대 1,000자로 제한됩니다.

여러 애플리케이션 인스턴스 사이의 메시지 중계에는 Redis Pub/Sub을 사용합니다. 메시지를 받은 인스턴스가 `chat:messages` 채널에 JSON을 발행하고, 각 인스턴스의 Redis listener가 이를 받아 해당 인스턴스의 STOMP `/topic/chat` 브로커로 전달합니다. Redis를 띄우려면 `docker compose up -d redis`를 실행하세요. `application-example.yaml`은 Redis 모드를 켭니다. 테스트 설정은 Redis 없이 동작하는 로컬 브로커 모드입니다.

다중 인스턴스 동작은 Redis를 띄운 뒤 같은 설정을 사용하는 앱을 포트만 바꿔 두 개 실행해 확인할 수 있습니다. 예를 들어 `--server.port=8081`과 `--server.port=8082`로 띄우고 각각의 `/ws/chat`에 연결합니다. 한쪽에서 보낸 메시지가 두 인스턴스의 `/topic/chat` 구독자에게 도착하면 서버 간 중계가 된 것입니다.

2026-12-16에 Redis(`docker compose up -d redis`)를 띄우고 앱을 8081·8082 두 포트로 실행해 확인했습니다. 두 인스턴스의 `/ws/chat`에 각각 STOMP로 접속해 `/topic/chat`을 구독한 뒤, 8081에서 `/app/chat.send`로 메시지 1건을 보냈습니다. 8081 구독자와 8082 구독자가 같은 메시지(같은 `sentAt`)를 각각 정확히 1번씩 받았고 중복 수신은 없었습니다.

### 대용량 유저 실습

유저 검색 API: `GET /users/search?nickname=load_xxx_25&page=1&size=20` (닉네임 정확히 일치). `users.nickname` 인덱스와 결과 DTO, 페이지 크기 제한을 적용했습니다.

백만 유저 삽입과 인덱스 전후 검색 측정은 `src/test/java/org/example/expert/domain/user/UserBulkInsertTest.java`에 있습니다. 반드시 개인 환경에서만 실행하세요. 기본 테스트에는 포함되지 않습니다. OOM을 줄이기 위해 테스트 전용 H2 파일 DB를 `build/` 아래에 만들고, 같은 실행 중 API가 사용하는 저장소 검색을 측정합니다. 테스트 종료 시 테이블은 삭제되며 DB 파일은 `build/`에 남습니다. 실행 로그의 결과를 아래 표에 기록하세요.

```shell
./gradlew test --tests '*UserBulkInsertTest' -DgenerateMillionUsers=true
```

배치 크기는 5,000이며 JDBC `batchUpdate`를 사용합니다. 임의 UUID 접두사와 순번을 닉네임에 결합해 중복을 방지합니다. 삽입 완료 후 같은 닉네임의 페이징 검색을 인덱스 제거/적용 상태로 각각 3회 예열, 7회 측정해 중앙값(마이크로초)을 출력합니다. `EXPLAIN` 결과도 함께 남기고 테스트는 인덱스가 없을 때 table scan, 적용 뒤 `idx_users_nickname`을 타는지 확인합니다. 추가로 Caffeine 캐시 hit 시간을 측정합니다. 캐시는 닉네임·페이지·크기 조합으로 키를 만들고 30초 후 만료됩니다. Gradle 콘솔에 결과가 보이지 않으면 `build/test-results/test/TEST-org.example.expert.domain.user.UserBulkInsertTest.xml`에서 `Bulk search benchmark`를 찾으세요.

| 단계 | 방식 | 중앙값 조회 시간 (μs) | 실행 계획 확인 |
|---|---|---:|---|
| 기준 | 인덱스 없음, DTO 페이징 검색 | 1,575 | `PUBLIC.USERS.tableScan` |
| 개선 1 | 닉네임 인덱스, 같은 DTO 페이징 검색 | 1,226 | `PUBLIC.IDX_USERS_NICKNAME` 사용 |
| 개선 2 | Caffeine 캐시 hit | 241 | DB 쿼리 생략 |

2026-12-16 H2 파일 DB에서 백만 행을 넣고, 각 DB 검색을 3회 예열한 다음 7회 측정한 중앙값입니다. 이번에는 `EXPLAIN`으로 인덱스 전 `tableScan`, 인덱스 후 콘텐츠 조회와 count 조회 모두 `IDX_USERS_NICKNAME` 사용을 확인했습니다. 이 실행에서는 인덱스 검색이 table scan보다 약 22% 빨랐고 캐시 hit은 인덱스 검색보다 약 5.1배 빨랐습니다. 앞선 실행에서는 인덱스가 더 느렸으므로 JVM·파일 캐시·측정 변동을 고려해, 이 한 번의 결과를 다른 DB나 운영 환경에 일반화하지 않습니다.
