package com.petgrooming.pet_system.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final MovableClock clock = new MovableClock();
    private final RateLimiter limiter = new RateLimiter(clock);

    @Test
    void blocksAfterMaxAndRecoversWhenWindowPasses() {
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("a", 3, WINDOW)).isTrue();
        }
        assertThat(limiter.tryAcquire("a", 3, WINDOW)).isFalse();
        assertThat(limiter.tryAcquire("b", 3, WINDOW)).as("不同 key 各自計算").isTrue();

        clock.now = clock.now.plus(WINDOW);
        assertThat(limiter.tryAcquire("a", 3, WINDOW)).isTrue();
    }

    @Test
    void purgeDropsExpiredKeys() {
        limiter.tryAcquire("a", 3, WINDOW);
        clock.now = clock.now.plus(Duration.ofHours(1));
        limiter.tryAcquire("b", 3, WINDOW);
        limiter.purge();
        assertThat(limiter.trackedKeys()).isEqualTo(1);
    }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
