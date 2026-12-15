package com.miroir.infrastructure.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class JwtLifetimeTest {
    @Test
    void matchesStringDurationSemanticsUsedByExistingNodeConfiguration() {
        assertEquals(604800, JwtLifetime.seconds("7d"));
        assertEquals(5400, JwtLifetime.seconds("1.5 hours"));
        assertEquals(120, JwtLifetime.seconds("120000"));
        assertEquals(0, JwtLifetime.seconds("120"));
        assertEquals(1, JwtLifetime.seconds("1500ms"));
        assertEquals(604800, JwtLifetime.seconds("1week"));
        assertEquals(-2, JwtLifetime.seconds("-1500ms"));
        assertThrows(IllegalArgumentException.class, () -> JwtLifetime.seconds("seven days"));
    }
}
