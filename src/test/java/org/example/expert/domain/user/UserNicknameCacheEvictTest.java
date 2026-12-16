package org.example.expert.domain.user;

import org.example.expert.config.CacheConfig;
import org.example.expert.domain.auth.dto.request.SignupRequest;
import org.example.expert.domain.auth.service.AuthService;
import org.example.expert.domain.user.entity.User;
import org.example.expert.domain.user.enums.UserRole;
import org.example.expert.domain.user.repository.UserRepository;
import org.example.expert.domain.user.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 기본은 로컬 캐시, -DcacheType=redis 로 실행하면 Redis 캐시에서 같은 동작을 확인한다. */
@SpringBootTest(properties = "app.cache.type=${cacheType:local}")
class UserNicknameCacheEvictTest {
    @Autowired UserService userService;
    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired CacheManager cacheManager;

    @BeforeEach
    void clearCache() {
        cacheManager.getCache(CacheConfig.USER_NICKNAME_SEARCH).clear();
    }

    @Test
    void cachedResultIsReturnedUntilSignupEvictsIt() {
        String nickname = "cache_" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(userService.searchByNickname(nickname, 1, 20).getTotalElements()).isZero();

        // 캐시를 거치지 않는 저장은 검색 결과에 반영되지 않는다 = 캐시된 결과가 반환된다.
        userRepository.save(new User(nickname + "@direct.com", nickname, "pw", UserRole.USER));
        assertThat(userService.searchByNickname(nickname, 1, 20).getTotalElements()).isZero();

        // 회원가입은 커밋 후 검색 캐시를 비우므로 바로 다음 검색부터 새 결과가 보인다.
        authService.signup(new SignupRequest(nickname + "@signup.com", nickname, "Password1", "USER"));
        assertThat(userService.searchByNickname(nickname, 1, 20).getTotalElements()).isEqualTo(2);
    }
}
