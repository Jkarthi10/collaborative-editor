package com.collabeditor.collaborative_editor.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUtilTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123";
    private static final long ONE_HOUR = 3_600_000L;

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = newJwtUtil(ONE_HOUR);
    }

    @Test
    void generatedTokenIsValidAndCarriesEmail() {
        String token = jwtUtil.generateToken("alice@example.com");

        assertThat(jwtUtil.validateAndGetEmail(token)).contains("alice@example.com");
    }

    @Test
    void expiryIsNowPlusConfiguredDuration() {
        long before = System.currentTimeMillis();
        String token = jwtUtil.generateToken("alice@example.com");

        Claims claims = Jwts.parserBuilder()
                .setSigningKey(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build().parseClaimsJws(token).getBody();

        // Regression test: expiry used to be computed as now * expiration, which overflows
        assertThat(claims.getExpiration().getTime())
                .isBetween(before + ONE_HOUR - 1000, before + ONE_HOUR + 5000);
    }

    @Test
    void expiredTokenIsRejected() {
        String token = newJwtUtil(-1000).generateToken("alice@example.com");

        assertThat(jwtUtil.validateAndGetEmail(token)).isEmpty();
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtUtil.generateToken("alice@example.com");
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");

        assertThat(jwtUtil.validateAndGetEmail(tampered)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String foreign = Jwts.builder()
                .setSubject("mallory@example.com")
                .signWith(Keys.hmacShaKeyFor("another-secret-another-secret-another".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtUtil.validateAndGetEmail(foreign)).isEmpty();
    }

    @Test
    void missingOrGarbageTokenIsRejected() {
        assertThat(jwtUtil.validateAndGetEmail(null)).isEmpty();
        assertThat(jwtUtil.validateAndGetEmail("")).isEmpty();
        assertThat(jwtUtil.validateAndGetEmail("not-a-jwt")).isEmpty();
    }

    private static JwtUtil newJwtUtil(long expiration) {
        JwtUtil util = new JwtUtil();
        ReflectionTestUtils.setField(util, "secret", SECRET);
        ReflectionTestUtils.setField(util, "expiration", expiration);
        return util;
    }
}
