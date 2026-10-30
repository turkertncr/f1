package org.app.f1.config;

import org.app.f1.customredis.RedisCacheOps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.support.SimpleValueWrapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Spring's Cache contract as implemented by CustomRedisCache, exercised against an
 * in-memory ops stub — no Redis involved.
 */
class CustomRedisCacheTest {

    /** Records what the cache asks of the ops layer. */
    private static final class RecordingOps implements RedisCacheOps<Object> {

        private final Map<String, Object> store = new LinkedHashMap<>();
        private final List<String> reads = new ArrayList<>();
        private final List<String> writes = new ArrayList<>();
        private final List<String> evictions = new ArrayList<>();

        @Override
        public void put(String realKey, Object value) {
            writes.add(realKey);
            store.put(realKey, value);
        }

        @Override
        public Cache.ValueWrapper get(String realKey) {
            reads.add(realKey);
            Object value = store.get(realKey);
            return value == null ? null : new SimpleValueWrapper(value);
        }

        @Override
        public void evict(String realKey) {
            evictions.add(realKey);
            store.remove(realKey);
        }
    }

    private RecordingOps ops;
    private CustomRedisCache<Object, Object> cache;

    @BeforeEach
    void setUp() {
        ops = new RecordingOps();
        cache = new CustomRedisCache<>("drivers", ops);
    }

    @Test
    void exposesItsName() {
        assertThat(cache.getName()).isEqualTo("drivers");
    }

    @Test
    void namespacesKeysWithTheCacheName() {
        cache.put(9159, List.of("a"));

        // Two caches sharing a key must not collide in Redis.
        assertThat(ops.writes).containsExactly("drivers:9159");
    }

    @Test
    void readsUseTheSameNamespacedKeyAsWrites() {
        cache.put(9159, List.of("a"));
        Cache.ValueWrapper found = cache.get(9159);

        assertThat(ops.reads).containsExactly("drivers:9159");
        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(List.of("a"));
    }

    @Test
    void compositeKeysSurviveNamespacing() {
        cache.put("9159:25:55", List.of("a"));

        assertThat(ops.writes).containsExactly("drivers:9159:25:55");
    }

    @Test
    void missReturnsNull() {
        assertThat(cache.get("absent")).isNull();
    }

    @Test
    void typedGetReturnsTheCachedValue() {
        cache.put(1, List.of("a"));

        assertThat(cache.get(1, List.class)).isEqualTo(List.of("a"));
    }

    @Test
    void typedGetOnMissReturnsNull() {
        assertThat(cache.get(1, List.class)).isNull();
    }

    @Test
    void typedGetRejectsAWrongType() {
        cache.put(1, List.of("a"));

        assertThatThrownBy(() -> cache.get(1, String.class))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void loaderGetServesAHitWithoutCallingTheLoader() {
        cache.put(2026, List.of("cached"));
        AtomicInteger calls = new AtomicInteger();

        Object value = cache.get(2026, () -> {
            calls.incrementAndGet();
            return List.of("loaded");
        });

        // sync = true (StandingsService) routes through this method: a hit must not recompute.
        assertThat(value).isEqualTo(List.of("cached"));
        assertThat(calls).hasValue(0);
    }

    @Test
    void loaderGetPopulatesTheCacheOnAMiss() {
        AtomicInteger calls = new AtomicInteger();

        Object first = cache.get(2026, () -> {
            calls.incrementAndGet();
            return List.of("loaded");
        });
        Object second = cache.get(2026, () -> {
            calls.incrementAndGet();
            return List.of("loaded again");
        });

        assertThat(first).isEqualTo(List.of("loaded"));
        assertThat(second).isEqualTo(List.of("loaded"));
        assertThat(calls).hasValue(1);
        assertThat(ops.writes).containsExactly("drivers:2026");
    }

    @Test
    void loaderGetDoesNotCacheNull() {
        Object value = cache.get(2026, () -> null);

        assertThat(value).isNull();
        assertThat(ops.writes).isEmpty();
    }

    @Test
    void loaderGetWrapsLoaderFailures() {
        IllegalStateException boom = new IllegalStateException("upstream down");

        assertThatThrownBy(() -> cache.get(2026, () -> { throw boom; }))
                .isInstanceOf(Cache.ValueRetrievalException.class)
                .hasRootCause(boom);
        assertThat(ops.writes).isEmpty();
    }

    @Test
    void evictDelegatesWithTheNamespacedKey() {
        cache.put(9159, List.of("a"));

        cache.evict(9159);

        assertThat(ops.evictions).containsExactly("drivers:9159");
        assertThat(cache.get(9159)).isNull();
    }
}
