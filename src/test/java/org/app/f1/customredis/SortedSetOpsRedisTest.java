package org.app.f1.customredis;

import org.app.f1.dto.response.CarDataResponse;
import org.app.f1.dto.response.LapResponse;
import org.app.f1.service.CustomRedisService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.app.f1.customredis.RedisTestSupport.newService;
import static org.app.f1.customredis.RedisTestSupport.redisReachable;
import static org.app.f1.customredis.RedisTestSupport.skipMessage;
import static org.app.f1.customredis.RedisTestSupport.uniqueKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Round-trips the sorted-set caches (car_data, locations, laps) through a real Redis. */
class SortedSetOpsRedisTest {

    private static CustomRedisService service;

    @BeforeAll
    static void setUp() {
        assumeTrue(redisReachable(), skipMessage());
        service = newService();
    }

    @AfterAll
    static void tearDown() {
        if (service != null) {
            service.close();
        }
    }

    private static SortedSetOps<CarDataResponse> carDataOps() {
        return new SortedSetOps<>(service, CarDataResponse.class, response -> response.date().toEpochMilli());
    }

    private static CarDataResponse carData(int secondsOffset, int speed) {
        return CarDataResponse.builder()
                .id((long) speed)
                .sessionId(9159L)
                .driverNumber(55)
                .date(Instant.ofEpochSecond(1_700_000_000L + secondsOffset))
                .brake(speed < 100)
                .speed(speed)
                .gear(speed / 50)
                .throttle(speed)
                .drs(0)
                .build();
    }

    @Test
    void missReturnsNull() {
        assertThat(carDataOps().get(uniqueKey("car_data"))).isNull();
    }

    @Test
    void roundTripsTheDeclaredType() {
        String key = uniqueKey("car_data");
        List<CarDataResponse> stored = List.of(carData(0, 80), carData(1, 150), carData(2, 300));

        carDataOps().put(key, stored);
        Cache.ValueWrapper found = carDataOps().get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }

    @Test
    void readsBackInScoreOrderRegardlessOfInsertionOrder() {
        String key = uniqueKey("car_data");
        List<CarDataResponse> shuffled = List.of(carData(2, 300), carData(0, 80), carData(1, 150));

        carDataOps().put(key, shuffled);
        Cache.ValueWrapper found = carDataOps().get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(List.of(carData(0, 80), carData(1, 150), carData(2, 300)));
    }

    @Test
    void handlesPayloadsLargerThanOneCommandChunk() {
        String key = uniqueKey("car_data");
        List<CarDataResponse> stored = new ArrayList<>();
        for (int i = 0; i < 2500; i++) {
            stored.add(carData(i, 100 + i));
        }

        // Well past the 16 KB chunk limit, so this spans many ZADD commands.
        carDataOps().put(key, stored);
        Cache.ValueWrapper found = carDataOps().get(key);

        assertThat(found).isNotNull();
        assertThat((List<?>) found.get()).hasSize(stored.size()).isEqualTo(stored);
    }

    @Test
    void evictDropsTheWholeEntry() {
        String key = uniqueKey("car_data");
        carDataOps().put(key, List.of(carData(0, 80), carData(1, 150)));
        assertThat(carDataOps().get(key)).isNotNull();

        carDataOps().evict(key);

        assertThat(carDataOps().get(key)).isNull();
    }

    @Test
    void roundTripsLapResponsesWithRenamedBooleanFields() {
        // is_pit_lap / outlier are renamed by @JsonProperty: a mismatch would silently
        // flip the flags the frontend filters on.
        SortedSetOps<LapResponse> ops = new SortedSetOps<>(service, LapResponse.class, LapResponse::lapNumber);
        String key = uniqueKey("laps");
        List<LapResponse> stored = List.of(
                LapResponse.builder()
                        .id(1L).sessionId(9159L).driverNumber(55)
                        .lapStart(Instant.ofEpochSecond(1_700_000_000L))
                        .lapNumber(1).duration(93.5)
                        .sectors(List.of(30.1, 31.2, 32.2))
                        .isPitLap(true).isOutlier(false)
                        .avgSpeed(210).topSpeed(320)
                        .build(),
                LapResponse.builder()
                        .id(2L).sessionId(9159L).driverNumber(55)
                        .lapStart(Instant.ofEpochSecond(1_700_000_094L))
                        .lapNumber(2).duration(91.2)
                        .sectors(List.of(29.9, 30.8, 30.5))
                        .isPitLap(false).isOutlier(true)
                        .avgSpeed(215).topSpeed(325)
                        .build());

        ops.put(key, stored);
        Cache.ValueWrapper found = ops.get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }
}
