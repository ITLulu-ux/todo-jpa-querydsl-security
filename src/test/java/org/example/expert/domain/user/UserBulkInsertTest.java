package org.example.expert.domain.user;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.domain.PageRequest;
import org.example.expert.domain.user.repository.UserRepository;

import java.util.UUID;

/** 개인 DB에 백만 건을 넣는 수동 실습: -DgenerateMillionUsers=true 로만 실행됩니다. */
@EnabledIfSystemProperty(named = "generateMillionUsers", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:file:./build/bulk-test-${random.uuid};CACHE_SIZE=32768;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class UserBulkInsertTest {
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired UserRepository userRepository;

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
        long withoutIndex = medianSearchMicros(targetNickname);
        jdbcTemplate.execute("CREATE INDEX idx_users_nickname ON users (nickname)");
        long withIndex = medianSearchMicros(targetNickname);

        System.out.printf("Bulk search benchmark: users=%d, nickname=%s, noIndexMedianUs=%d, indexMedianUs=%d%n",
                total, targetNickname, withoutIndex, withIndex);
    }

    private long medianSearchMicros(String nickname) {
        for (int i = 0; i < 3; i++) search(nickname); // warm-up
        long[] times = new long[7];
        for (int i = 0; i < times.length; i++) {
            long startedAt = System.nanoTime();
            search(nickname);
            times[i] = (System.nanoTime() - startedAt) / 1_000;
        }
        java.util.Arrays.sort(times);
        return times[times.length / 2];
    }

    private void search(String nickname) {
        userRepository.searchByNickname(nickname, PageRequest.of(0, 20));
    }
}
