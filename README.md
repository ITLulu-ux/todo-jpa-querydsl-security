## 실행 방법
1. `src/main/resources/application-example.yaml`을 복사해 `application.yaml`로 저장
2. `jwt.secret.key`에 Base64 인코딩된 32바이트 이상 키 입력
   (PowerShell 생성 예시)
   $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
3. `application-example.yaml`에서는 채팅 중계와 검색 캐시가 Redis를 사용하므로 먼저 `docker compose up -d redis`로 Redis를 실행한 뒤 앱을 실행

## 도전 기능

### 일정 검색 (QueryDSL)

`GET /todo-search?title=회의&startDate=2026-01-01T00:00:00&endDate=2026-12-31T23:59:59&managerNickname=kim&page=1&size=10`

모든 조건은 선택값입니다. 제목과 담당자 닉네임은 부분 일치하며, 날짜는 생성일(`createdAt`) 기준이고 최신순으로 반환합니다. 응답은 `id`, `title`, `managerCount`, `commentCount`만 포함합니다. `Projections.constructor`로 DTO 필드만 선택하고, 담당자 닉네임 조건은 `exists`, 담당자와 댓글 수는 상관 서브쿼리로 계산해 목록 행 중복과 불필요한 엔티티 로딩을 피합니다.

각 조건은 `TodoRepositoryImpl`의 `BooleanExpression` 반환 메서드로 분리했습니다. 제목·시작일·종료일·담당자 닉네임 조건을 목록 쿼리와 count 쿼리가 같은 메서드로 구성하므로 둘 사이에 조건이 어긋나는 일을 줄입니다. 인자가 `null` 또는 공백이면 해당 메서드가 `null`을 반환하고 QueryDSL이 그 조건을 제외합니다.

### 매니저 등록 요청 로그

매니저 등록 요청마다 `log` 테이블에 요청자, 일정, 등록 대상, 생성 시각을 남깁니다. 로그 저장 서비스는 `Propagation.REQUIRES_NEW`로 별도 트랜잭션을 열기 때문에 이후 등록 검증이나 저장이 실패해도 로그 트랜잭션은 커밋됩니다.

### 익명 실시간 채팅

STOMP WebSocket 연결 주소는 `/ws/chat`입니다. `/topic/chat`을 구독하고 `/app/chat.send`로 `{ "nickname": "익명", "content": "안녕하세요" }`를 보내면 구독자에게 메시지와 서버 생성 시각이 브로드캐스트됩니다. 닉네임을 생략하면 `익명`으로 표시되고 메시지는 최대 1,000자로 제한됩니다.

**핵심 코드: STOMP 엔드포인트와 브로커 등록** (`config/WebSocketConfig.java`)

```java
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");                 // 구독 주소: /topic/**
        registry.setApplicationDestinationPrefixes("/app");    // 발행 주소: /app/** → @MessageMapping
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/chat").setAllowedOriginPatterns("*");  // WebSocket 연결 주소
    }
}
```

**핵심 코드: 발행 메시지 처리** (`domain/chat/controller/ChatController.java`)

```java
@MessageMapping("/chat.send")   // 클라이언트가 /app/chat.send 로 보낸 메시지
public void send(@Payload ChatMessage incoming) {
    if (incoming == null || incoming.getContent() == null || incoming.getContent().isBlank()) return;
    String nickname = incoming.getNickname() == null || incoming.getNickname().isBlank()
            ? "익명" : incoming.getNickname().trim();
    String content = incoming.getContent().trim();
    if (content.length() > 1000) content = content.substring(0, 1000);
    // Redis 모드면 Redis 채널로, 로컬 모드면 바로 /topic/chat 으로 발행
    messagePublisher.publish(new ChatMessage(nickname, content, LocalDateTime.now().toString()));
}
```

여러 애플리케이션 인스턴스 사이의 메시지 중계에는 Redis Pub/Sub을 사용합니다. 메시지를 받은 인스턴스가 `chat:messages` 채널에 JSON을 발행하고, 각 인스턴스의 Redis listener가 이를 받아 해당 인스턴스의 STOMP `/topic/chat` 브로커로 전달합니다. Redis를 띄우려면 `docker compose up -d redis`를 실행하세요. `application-example.yaml`은 Redis 모드를 켭니다. 테스트 설정은 Redis 없이 동작하는 로컬 브로커 모드입니다.

```
[클라이언트] --/app/chat.send--> [서버 A ChatController]
                                   │ RedisChatMessagePublisher
                                   ▼
                     Redis 채널 "chat:messages"
                     ┌─────────────┴─────────────┐
                     ▼                           ▼
        [서버 A RedisChatMessageListener]  [서버 B RedisChatMessageListener]
                     │ /topic/chat               │ /topic/chat
                     ▼                           ▼
            서버 A의 구독자들              서버 B의 구독자들
```

**핵심 코드: Redis 채널로 발행** (`domain/chat/service/RedisChatMessagePublisher.java`)

```java
@Component
@ConditionalOnProperty(name = "chat.redis.enabled", havingValue = "true")
public class RedisChatMessagePublisher implements ChatMessagePublisher {
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public void publish(ChatMessage message) {
        try {
            // STOMP 로 바로 보내지 않고 모든 서버가 구독 중인 Redis 채널에 JSON 으로 발행
            redisTemplate.convertAndSend(ChatRedisConfig.CHAT_CHANNEL, objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Chat message could not be encoded", exception);
        }
    }
}
```

**핵심 코드: Redis에서 받아 STOMP 브로커로 전달** (`domain/chat/service/RedisChatMessageListener.java`)

```java
public class RedisChatMessageListener implements MessageListener {
    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            ChatMessage chatMessage = objectMapper.readValue(message.getBody(), ChatMessage.class);
            // 각 서버가 자기 STOMP 브로커의 /topic/chat 구독자에게 전달
            messagingTemplate.convertAndSend("/topic/chat", chatMessage);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Redis chat message could not be decoded", exception);
        }
    }
}
```

**핵심 코드: 채널 구독 등록** (`config/ChatRedisConfig.java`)

```java
@Configuration
@ConditionalOnProperty(name = "chat.redis.enabled", havingValue = "true")
public class ChatRedisConfig {
    public static final String CHAT_CHANNEL = "chat:messages";

    @Bean
    public RedisMessageListenerContainer chatRedisListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisChatMessageListener chatMessageListener,
            ChannelTopic chatTopic) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(chatMessageListener, chatTopic);  // chat:messages 채널 구독
        return container;
    }
}
```

`chat.redis.enabled=false`(테스트 설정)이면 위 Redis 빈 대신 `LocalChatMessagePublisher`가 등록되어 `SimpMessagingTemplate`으로 바로 `/topic/chat`에 보냅니다.

다중 인스턴스 동작은 Redis를 띄운 뒤 같은 설정을 사용하는 앱을 포트만 바꿔 두 개 실행해 확인할 수 있습니다. 예를 들어 `--server.port=8081`과 `--server.port=8082`로 띄우고 각각의 `/ws/chat`에 연결합니다. 한쪽에서 보낸 메시지가 두 인스턴스의 `/topic/chat` 구독자에게 도착하면 서버 간 중계가 된 것입니다.

2026-12-16에 Redis(`docker compose up -d redis`)를 띄우고 앱을 8081·8082 두 포트로 실행해 확인했습니다. 두 인스턴스의 `/ws/chat`에 각각 STOMP로 접속해 `/topic/chat`을 구독한 뒤, 8081에서 `/app/chat.send`로 메시지 1건을 보냈습니다. 8081 구독자와 8082 구독자가 같은 메시지(같은 `sentAt`)를 각각 정확히 1번씩 받았고 중복 수신은 없었습니다.

### 대용량 유저 실습

유저 검색 API: `GET /users/search?nickname=load_xxx_25&page=1&size=20` (닉네임 정확히 일치). `users.nickname` 인덱스와 결과 DTO, 페이지 크기 제한을 적용했습니다.

백만 유저 삽입과 인덱스 전후 검색 측정은 `src/test/java/org/example/expert/domain/user/UserBulkInsertTest.java`에 있습니다. 반드시 개인 환경에서만 실행하세요. 기본 테스트에는 포함되지 않습니다. OOM을 줄이기 위해 테스트 전용 H2 파일 DB를 `build/` 아래에 만들고, 같은 실행 중 API가 사용하는 저장소 검색을 측정합니다. 테스트 종료 시 테이블은 삭제되며 DB 파일은 `build/`에 남습니다. 실행 로그의 결과를 아래 표에 기록하세요.

```shell
./gradlew test --tests '*UserBulkInsertTest' -DgenerateMillionUsers=true
```

배치 크기는 5,000이며 JDBC `batchUpdate`를 사용합니다. 임의 UUID 접두사와 순번을 닉네임에 결합해 중복을 방지합니다. 삽입 완료 후 같은 닉네임의 페이징 검색을 인덱스 제거/적용 상태로 각각 3회 예열, 7회 측정해 중앙값(마이크로초)을 출력합니다. `EXPLAIN` 결과도 함께 남기고 테스트는 인덱스가 없을 때 table scan, 적용 뒤 `idx_users_nickname`을 타는지 확인합니다. 마지막으로 캐시 hit 시간을 측정하며, `-DcacheType=local`(기본, Caffeine) 또는 `-DcacheType=redis`로 캐시 저장소를 고릅니다. Redis 측정은 먼저 `docker compose up -d redis`가 필요합니다. Gradle 콘솔에 결과가 보이지 않으면 `build/test-results/test/TEST-org.example.expert.domain.user.UserBulkInsertTest.xml`에서 `Bulk search benchmark`를 찾으세요.

```shell
./gradlew test --tests '*UserBulkInsertTest' -DgenerateMillionUsers=true -DcacheType=redis
```

| 단계 | 방식 | 중앙값 조회 시간 (μs) | 실행 계획 확인 |
|---|---|---:|---|
| 기준 | 인덱스 없음, DTO 페이징 검색 | 1,673,468 | `PUBLIC.USERS.tableScan` |
| 개선 1 | 닉네임 인덱스, 같은 DTO 페이징 검색 | 1,549 | `PUBLIC.IDX_USERS_NICKNAME` 사용 |
| 개선 2 | 로컬 캐시(Caffeine) hit | 84 | DB 쿼리 생략, 서버별 메모리 |
| 개선 3 | Redis 캐시 hit | 3,756 | DB 쿼리 생략, 서버 공유 저장소 |

2026-12-16 H2 파일 DB에 백만 행을 넣고 측정했습니다. 기준~개선 2는 `-DcacheType=local` 실행, 개선 3은 `-DcacheType=redis` 실행의 값입니다. Redis 실행에서도 인덱스 없음 1,767,450μs, 인덱스 1,543μs로 DB 구간은 같은 수준이었습니다.

**측정 방법 수정:** 이전 측정에서는 인덱스가 있든 없든 약 1ms로 비슷했고, 인덱스가 더 느리게 나온 적도 있었습니다. 원인은 H2의 쿼리 결과 캐시였습니다. 같은 SQL과 같은 파라미터를 반복하면 H2가 테이블을 다시 읽지 않고 이전 결과를 돌려주기 때문에, 인덱스 없는 측정도 실제로는 table scan 시간이 아니었습니다. 벤치마크 DB URL에 `QUERY_CACHE_SIZE=0`을 넣어 이 캐시를 끄자 table scan은 약 1.67초, 인덱스 검색은 약 1.5ms로 약 1,000배 차이가 났습니다.

**해석**
- 인덱스는 백만 행 전체를 읽던 검색을 인덱스 탐색으로 바꿔 가장 큰 개선을 만듭니다.
- 로컬 캐시는 같은 JVM 메모리에서 꺼내므로 인덱스 검색보다 약 18배 빠릅니다.
- Redis 캐시는 이 환경에서 인덱스 검색보다 약 2.4배 느렸습니다. H2는 앱과 같은 프로세스 안에서 돌아 네트워크 왕복이 없지만, Redis 조회는 Docker로 띄운 Redis까지 네트워크 왕복과 직렬화/역직렬화를 거치기 때문입니다. 같은 환경에서 Redis `PING` 왕복만 약 0.6~2.4ms였습니다. 별도 서버의 MySQL처럼 DB도 네트워크 너머에 있고 쿼리가 무거운 운영 환경이라면 결과가 달라질 수 있습니다.
- 그래서 Redis 캐시를 쓰는 이유는 속도보다 **여러 서버가 같은 캐시를 본다는 일관성**입니다. 로컬 캐시는 서버마다 내용이 달라지고, 한 서버에서 캐시를 비워도 다른 서버에는 반영되지 않습니다. Redis 캐시는 한 번 비우면 모든 서버에 바로 반영됩니다.

### 닉네임 검색 캐시

캐시 저장소는 `app.cache.type`으로 고릅니다. `local`은 서버마다 따로 갖는 Caffeine 캐시이고, `redis`는 모든 서버가 공유하는 Redis 캐시입니다. `application-example.yaml`은 여러 서버 환경을 기준으로 `redis`를 사용하고, 테스트 설정은 Redis 없이 도는 `local`을 사용합니다. 캐시 키는 `닉네임:페이지:크기`이고 두 저장소 모두 30초 뒤 만료됩니다.

**무효화 기준: `@CacheEvict` + 만료 시간(30초) 함께 사용**

- 현재 닉네임 검색 결과가 바뀌는 경로는 회원가입뿐입니다. 닉네임 변경 API는 없습니다. 그래서 `AuthService.signup`에 `@CacheEvict(allEntries = true)`를 붙여, 가입이 일어나면 검색 캐시를 비웁니다. 만료 시간에만 맡기면 가입 직후 최대 30초 동안 새 유저가 검색되지 않습니다.
- 캐시 키에 페이지와 크기가 들어 있어 특정 닉네임의 키만 골라 지우기 어렵습니다. 그래서 캐시 전체를 비웁니다. 가입은 검색보다 훨씬 드물어서 전체 삭제로 인한 캐시 미스 증가는 작다고 판단했습니다. Redis에서는 전체 삭제가 Redis를 멈추게 하는 `KEYS` 대신 `SCAN`으로 나눠 지우도록 설정했습니다.
- 캐시 매니저를 `TransactionAwareCacheManagerProxy`로 감싸, 캐시 삭제가 가입 트랜잭션 **커밋 이후**에 실행되게 했습니다. 커밋 전에 지우면, 그 사이에 들어온 검색이 아직 커밋되지 않은 예전 결과를 다시 캐시에 넣을 수 있기 때문입니다.
- 30초 만료는 안전장치로 남겼습니다. 백만 건 JDBC 삽입처럼 서비스 메서드를 거치지 않는 변경, 그리고 `local` 모드에서 다른 서버의 캐시는 `@CacheEvict`로 지워지지 않기 때문입니다. `redis` 모드에서는 삭제가 모든 서버에 공유되므로 만료 시간은 마지막 안전장치 역할만 합니다.
- `UserNicknameCacheEvictTest`로 확인합니다. 캐시를 거치지 않고 저장한 유저는 캐시 때문에 검색되지 않고, 회원가입 직후에는 캐시가 비워져 새 결과가 보이는지 검사합니다. `-DcacheType=redis`로 실행하면 Redis 캐시에서 같은 동작을 확인합니다.
