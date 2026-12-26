package com.petgrooming.pet_system.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 滑動時間窗的次數限制，紀錄存在記憶體（目前只跑一個執行個體，重新部署會歸零）。
 * 同一個 key 在 window 內最多 max 次。
 */
@Component
public class RateLimiter {

    /** 某個 key 的使用時間與它自己的時間窗，清理時各用各的。 */
    private record Hits(Deque<Instant> times, Duration window) {
    }

    private final Map<String, Hits> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    public RateLimiter() {
        this(Clock.systemUTC());
    }

    RateLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean tryAcquire(String key, int max, Duration window) {
        Instant now = clock.instant();
        boolean[] allowed = new boolean[1];
        // compute 對同一個 key 是原子操作，不會跟 purge 互相覆蓋
        hits.compute(key, (k, existing) -> {
            Deque<Instant> queue = existing == null ? new ArrayDeque<>() : existing.times();
            dropBefore(queue, now.minus(window));
            if (queue.size() < max) {
                queue.addLast(now);
                allowed[0] = true;
            }
            return new Hits(queue, window);
        });
        return allowed[0];
    }

    public void reset(String key) {
        hits.remove(key);
    }

    /** 清掉過期的 key，避免大量不同 IP 讓記憶體一直增加。 */
    @Scheduled(fixedDelay = 600_000)
    public void purge() {
        Instant now = clock.instant();
        hits.keySet().forEach(key -> hits.computeIfPresent(key, (k, entry) -> {
            dropBefore(entry.times(), now.minus(entry.window()));
            return entry.times().isEmpty() ? null : entry;
        }));
    }

    int trackedKeys() {
        return hits.size();
    }

    private static void dropBefore(Deque<Instant> queue, Instant cutoff) {
        while (!queue.isEmpty() && !queue.peekFirst().isAfter(cutoff)) {
            queue.pollFirst();
        }
    }
}
