package org.example.expert.config;

import org.example.expert.domain.user.enums.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class JwtFilterTest {
    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String OTHER_SECRET = "ZmVkY2JhOTg3NjU0MzIxMGZlZGNiYTk4NzY1NDMyMTA=";

    private JwtUtil jwtUtil;
    private JwtFilter jwtFilter;

    @BeforeEach
    void setUp() {
        jwtUtil = jwtUtil(SECRET);
        jwtFilter = new JwtFilter(jwtUtil);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validTokenAuthenticatesAndContinues() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = filter(jwtUtil.createToken(1L, "a@a.com", "nick", UserRole.USER), chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void tamperedSignatureReturns401() throws Exception {
        String token = jwtUtil.createToken(1L, "a@a.com", "nick", UserRole.USER);
        // 서명 가운데 글자를 바꾼다. 마지막 글자는 Base64 패딩 비트 때문에 바꿔도 같은 서명이 될 수 있다.
        int index = token.length() - 10;
        char original = token.charAt(index);
        String tampered = token.substring(0, index) + (original == 'A' ? 'B' : 'A') + token.substring(index + 1);

        assertUnauthorized(tampered);
    }

    @Test
    void tokenSignedWithAnotherKeyReturns401() throws Exception {
        assertUnauthorized(jwtUtil(OTHER_SECRET).createToken(1L, "a@a.com", "nick", UserRole.ADMIN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-bearer-token", "Bearer ", "Bearer abc.def", "Basic dXNlcjpwYXNz"})
    void malformedHeaderReturns401(String header) throws Exception {
        assertUnauthorized(header);
    }

    private void assertUnauthorized(String header) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = filter(header, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).as("필터 체인을 더 진행하지 않아야 한다").isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private MockHttpServletResponse filter(String authorization, MockFilterChain chain) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/todos");
        request.addHeader("Authorization", authorization);
        MockHttpServletResponse response = new MockHttpServletResponse();
        jwtFilter.doFilter(request, response, chain);
        return response;
    }

    private static JwtUtil jwtUtil(String secret) {
        JwtUtil util = new JwtUtil();
        ReflectionTestUtils.setField(util, "secretKey", secret);
        util.init();
        return util;
    }
}
