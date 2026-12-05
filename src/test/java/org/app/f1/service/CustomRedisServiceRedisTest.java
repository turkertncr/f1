package org.app.f1.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ToDoubleFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The raw command layer: chunking, score ranges, DEL and socket recovery. */
class CustomRedisServiceRedisTest {

    private static final String HOST = "127.0.0.1";
    private static final int PORT = 6379;

    private CustomRedisService service;

    @BeforeAll
    static void requireRedis() {
        assumeTrue(reachable(), "no redis at " + HOST + ":" + PORT
                + " — start it to run the cache integration tests");
    }

    private static boolean reachable() {
        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress(HOST, PORT), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @BeforeEach
    void setUp() {
        service = new CustomRedisService(true, HOST, PORT, 2000, "").expireAfter(60, TimeUnit.SECONDS);
    }

    @AfterEach
    void tearDown() {
        service.close();
    }

    private static String key() {
        return "f1-test:service:" + UUID.randomUUID();
    }

    private static List<Object> flatten(List<Object> replies) {
        List<Object> members = new ArrayList<>();
        for (Object reply : replies) {
            if (reply instanceof List<?> list) {
                members.addAll(list);
            }
        }
        return members;
    }

    @Test
    void stringSetThenGetReturnsTheStoredJson() {
        String key = key();

        service.redisStringSet(key, List.of("a", "b"));

        assertThat(service.redisStringGet(key)).containsExactly("[\"a\",\"b\"]");
    }

    @Test
    void stringGetOnAMissingKeyRepliesWithNull() {
        // StringOps reads this single null element as a cache miss.
        assertThat(service.redisStringGet(key())).containsExactly((Object) null);
    }

    @Test
    void delRemovesAString() {
        String key = key();
        service.redisStringSet(key, List.of("a"));

        service.redisDel(key);

        assertThat(service.redisStringGet(key)).containsExactly((Object) null);
    }

    @Test
    void delRemovesASortedSet() {
        String key = key();
        service.redisSortedSetAdd(List.of(1, 2, 3), key, Integer::doubleValue);

        service.redisDel(key);

        assertThat(flatten(service.redisSortedSetRangeBy(key, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)))
                .isEmpty();
    }

    @Test
    void sortedSetRangeFiltersByScore() {
        String key = key();
        ToDoubleFunction<Integer> score = Integer::doubleValue;
        service.redisSortedSetAdd(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9), key, score);

        List<Object> window = flatten(service.redisSortedSetRangeBy(key, 3, 5));

        assertThat(window).containsExactly("3", "4", "5");
    }

    @Test
    void sortedSetRangeReturnsEverythingForTheInfiniteRange() {
        String key = key();
        service.redisSortedSetAdd(List.of(10, 20, 30), key, Integer::doubleValue);

        List<Object> all = flatten(
                service.redisSortedSetRangeBy(key, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY));

        assertThat(all).containsExactly("10", "20", "30");
    }

    @Test
    void sortedSetAddSplitsBatchesAcrossCommands() {
        String key = key();
        List<String> members = new ArrayList<>();
        for (int i = 0; i < 3000; i++) {
            // ~40 bytes each, so this is far beyond the 16 KB per-command budget.
            members.add("member-%04d-padding-padding-padding".formatted(i));
        }

        AtomicInteger score = new AtomicInteger();
        service.redisSortedSetAdd(members, key, member -> score.getAndIncrement());

        assertThat(flatten(service.redisSortedSetRangeBy(key, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)))
                .hasSize(3000);
    }

    @Test
    void recoversAfterTheSocketIsClosed() {
        String key = key();
        service.redisStringSet(key, List.of("before"));

        service.close();
        service.redisStringSet(key, List.of("after"));

        // A dropped connection must reconnect rather than lose writes.
        assertThat(service.redisStringGet(key)).containsExactly("[\"after\"]");
    }
}
