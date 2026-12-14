## 실행 방법
1. `src/main/resources/application-example.yaml`을 복사해 `application.yaml`로 저장
2. `jwt.secret.key`에 Base64 인코딩된 32바이트 이상 키 입력
   (PowerShell 생성 예시)
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
3. 실행

## 도전 기능

### 일정 검색 (QueryDSL)

`GET /todo-search?title=회의&startDate=2026-01-01T00:00:00&endDate=2026-12-31T23:59:59&managerNickname=kim&page=1&size=10`

모든 조건은 선택값입니다. 제목과 담당자 닉네임은 부분 일치하며, 날짜는 생성일(`createdAt`) 기준이고 최신순으로 반환합니다. 응답은 `id`, `title`, `managerCount`, `commentCount`만 포함합니다. `Projections.constructor`로 DTO 필드만 선택하고, 담당자 닉네임 조건은 `exists`, 담당자와 댓글 수는 상관 서브쿼리로 계산해 목록 행 중복과 불필요한 엔티티 로딩을 피합니다.

### 매니저 등록 요청 로그

매니저 등록 요청마다 `log` 테이블에 요청자, 일정, 등록 대상, 생성 시각을 남깁니다. 로그 저장 서비스는 `Propagation.REQUIRES_NEW`로 별도 트랜잭션을 열기 때문에 이후 등록 검증이나 저장이 실패해도 로그 트랜잭션은 커밋됩니다.

### 익명 실시간 채팅

STOMP WebSocket 연결 주소는 `/ws/chat`입니다. `/topic/chat`을 구독하고 `/app/chat.send`로 `{ "nickname": "익명", "content": "안녕하세요" }`를 보내면 전체 구독자에게 메시지와 서버 생성 시각이 브로드캐스트됩니다. 닉네임을 생략하면 `익명`으로 표시되고 메시지는 최대 1,000자로 제한됩니다.

### 대용량 유저 실습

유저 검색 API: `GET /users/search?nickname=load_xxx_25&page=1&size=20` (닉네임 정확히 일치). `users.nickname` 인덱스와 결과 DTO, 페이지 크기 제한을 적용했습니다.

백만 유저 삽입과 인덱스 전후 검색 측정은 `src/test/java/org/example/expert/domain/user/UserBulkInsertTest.java`에 있습니다. 반드시 개인 환경에서만 실행하세요. 기본 테스트에는 포함되지 않습니다. OOM을 줄이기 위해 테스트 전용 H2 파일 DB를 `build/` 아래에 만들고, 같은 실행 중 API가 사용하는 저장소 검색을 측정합니다. 테스트 종료 시 테이블은 삭제되며 DB 파일은 `build/`에 남습니다. 실행 로그의 결과를 아래 표에 기록하세요.

```shell
./gradlew test --tests '*UserBulkInsertTest' -DgenerateMillionUsers=true
```

배치 크기는 5,000이며 JDBC `batchUpdate`를 사용합니다. 임의 UUID 접두사와 순번을 닉네임에 결합해 중복을 방지합니다. 삽입 완료 후 같은 닉네임의 페이징 검색을 인덱스 제거/적용 상태로 각각 3회 예열, 7회 측정해 중앙값(마이크로초)을 출력합니다. 검색 API는 DTO 프로젝션과 페이징을 사용하고 닉네임 정확 일치 조건에 `users.nickname` 인덱스를 적용합니다. Gradle 콘솔에 측정값이 보이지 않으면 `build/test-results/test/TEST-org.example.expert.domain.user.UserBulkInsertTest.xml`에서 `Bulk search benchmark`를 찾아 README 표에 기록하세요.

| 단계 | 방식 | 중앙값 조회 시간 (μs) | 환경/건수 |
|---|---|---:|---|
| 기준 | 닉네임 정확 검색, 인덱스 없음 | 1,169 | H2 파일 DB, 1,000,000건 |
| 개선 | 같은 DTO 페이징 검색 + `users.nickname` 인덱스 | 2,233 | H2 파일 DB, 1,000,000건 |

이번 단일 실행에서는 인덱스 적용 후 측정값이 더 크게 나왔습니다. 인덱스 외의 검색 조건과 DTO 페이징은 동일하게 유지했습니다. JVM/H2 캐시와 실행 환경의 영향을 받으므로, 이 값을 인덱스가 항상 느리다는 결론으로 일반화하지 말고 반복 실행 결과와 함께 해석하세요.
