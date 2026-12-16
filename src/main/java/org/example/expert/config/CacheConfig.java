package org.example.expert.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;

/**
 * app.cache.type=local 이면 서버마다 따로 갖는 Caffeine 캐시, redis 이면 모든 서버가 공유하는 Redis 캐시를 사용한다.
 * 두 경우 모두 TransactionAwareCacheManagerProxy 로 감싸, @CacheEvict 가 트랜잭션 커밋 이후에 실행되도록 한다.
 */
@Configuration
@EnableCaching
public class CacheConfig {
    public static final String USER_NICKNAME_SEARCH = "userNicknameSearch";
    private static final Duration TTL = Duration.ofSeconds(30);

    @Bean
    @ConditionalOnProperty(name = "app.cache.type", havingValue = "local", matchIfMissing = true)
    public CacheManager localCacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager(USER_NICKNAME_SEARCH);
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(TTL)
                .recordStats());
        return new TransactionAwareCacheManagerProxy(cacheManager);
    }

    @Bean
    @ConditionalOnProperty(name = "app.cache.type", havingValue = "redis")
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory) {
        // allEntries 삭제 시 Redis 전체를 막는 KEYS 대신 SCAN 으로 나눠서 지운다.
        RedisCacheWriter cacheWriter = RedisCacheWriter.nonLockingRedisCacheWriter(
                connectionFactory, BatchStrategies.scan(1000));
        RedisCacheConfiguration configuration = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(TTL)
                .disableCachingNullValues();
        RedisCacheManager cacheManager = RedisCacheManager.builder(cacheWriter)
                .cacheDefaults(configuration)
                .initialCacheNames(java.util.Set.of(USER_NICKNAME_SEARCH))
                .build();
        cacheManager.afterPropertiesSet();
        return new TransactionAwareCacheManagerProxy(cacheManager);
    }
}
