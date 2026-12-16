package org.example.expert.domain.user;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.PageRequest;
import org.example.expert.domain.user.repository.UserRepository;
import org.example.expert.domain.user.service.UserService;
import org.springframework.cache.CacheManager;

import java.util.UUID;

/** 개인 DB에 백만 건을 넣는 수동 실습: -DgenerateMillionUsers=true 로만 실행됩니다. */
@EnabledIfSystemProperty(named = "generateMillionUsers", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:file:./build/bulk-test-${random.uuid};CACHE_SIZE=32768;QUERY_CACHE_SIZE=0;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.cache.type=${cacheType:local}"
})
class UserBulkInsertTest {
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired UserRepository userRepository;
    @Autowired UserService userService;
    @Autowired CacheManager cacheManager;

    @Test
    void insertOneMillionUsersWithJdbcBatch() {
        String randomPrefix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String sql = "INSERT INTO users (email, nickname, password, user_role) VALUES (?, ?, ?, ?)";
        int total = 1_000_000;
        int batchSize = 5_000;
        for (int start = 0; start < total; start += batchSize) {
            int from = start;
            int to = Math.min(start + batchSize, total);
            jdbcTemplate.batchUpdate(sql, new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                @Override public void setValues(java.sql.PreparedStatement ps, int i) throws java.sql.SQLException {
                    int sequence = from + i;
                    ps.setString(1, "load_" + randomPrefix + "_" + sequence + "@example.test");
                    ps.setString(2, "load_" + randomPrefix + "_" + sequence);
                    ps.setString(3, "bulk-test-placeholder");
                    ps.setString(4, "USER");
                }
                @Override public int getBatchSize() { return to - from; }
            });
        }

        String targetNickname = "load_" + randomPrefix + "_999999";
        jdbcTemplate.execute("DROP INDEX IF EXISTS idx_users_nickname");
        String noIndexContentPlan = explain("SELECT id, nickname FROM users WHERE nickname = ?", targetNickname);
        String noIndexCountPlan = explain("SELECT COUNT(*) FROM users WHERE nickname = ?", targetNickname);
        long withoutIndex = medianRepositorySearchMicros(targetNickname);
        jdbcTemplate.execute("CREATE INDEX idx_users_nickname ON users (nickname)");
        String indexContentPlan = explain("SELECT id, nickname FROM users WHERE nickname = ?", targetNickname);
        String indexCountPlan = explain("SELECT COUNT(*) FROM users WHERE nickname = ?", targetNickname);
        assertPlanUsesIndex(noIndexContentPlan, false);
        assertPlanUsesIndex(noIndexCountPlan, false);
        assertPlanUsesIndex(indexContentPlan, true);
        assertPlanUsesIndex(indexCountPlan, true);
        long withIndex = medianRepositorySearchMicros(targetNickname);

        cacheManager.getCache(org.example.expert.config.CacheConfig.USER_NICKNAME_SEARCH).clear();
        userService.searchByNickname(targetNickname, 1, 20); // cache population
        long withCache = medianCachedSearchMicros(targetNickname);

        System.out.printf("Bulk search benchmark: cacheType=%s, users=%d, nickname=%s, noIndexMedianUs=%d, indexMedianUs=%d, " +
                        "cacheHitMedianUs=%d, noIndexContentPlan=[%s], noIndexCountPlan=[%s], " +
                        "indexContentPlan=[%s], indexCountPlan=[%s]%n",
                System.getProperty("cacheType", "local"), total, targetNickname, withoutIndex, withIndex, withCache,
                noIndexContentPlan, noIndexCountPlan, indexContentPlan, indexCountPlan);
    }

    private long medianRepositorySearchMicros(String nickname) {
        for (int i = 0; i < 3; i++) search(nickname); // warm-up
        return measureSearchMicros(() -> search(nickname));
    }

    private long medianCachedSearchMicros(String nickname) {
        for (int i = 0; i < 3; i++) cachedSearch(nickname); // warm-up and cache hit
        return measureSearchMicros(() -> cachedSearch(nickname));
    }

    private long measureSearchMicros(Runnable search) {
        long[] times = new long[7];
        for (int i = 0; i < times.length; i++) {
            long startedAt = System.nanoTime();
            search.run();
            times[i] = (System.nanoTime() - startedAt) / 1_000;
        }
        java.util.Arrays.sort(times);
        return times[times.length / 2];
    }

    private String explain(String sql, String nickname) {
        return jdbcTemplate.queryForObject("EXPLAIN " + sql, String.class, nickname);
    }

    private void assertPlanUsesIndex(String plan, boolean expected) {
        boolean usesIndex = plan.toUpperCase(java.util.Locale.ROOT).contains("IDX_USERS_NICKNAME");
        if (usesIndex != expected) {
            throw new AssertionError("Expected nickname index usage=" + expected + ", actual plan: " + plan);
        }
    }

    private void search(String nickname) {
        userRepository.searchByNickname(nickname, PageRequest.of(0, 20));
    }

    private void cachedSearch(String nickname) {
        userService.searchByNickname(nickname, 1, 20);
    }
}
