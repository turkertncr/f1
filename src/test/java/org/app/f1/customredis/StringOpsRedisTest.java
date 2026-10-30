package org.app.f1.customredis;

import org.app.f1.dto.response.CarDataResponse;
import org.app.f1.dto.response.LapResponse;
import org.app.f1.dto.response.MeetingResponse;
import org.app.f1.dto.response.TeamStandingsResponse;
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

/**
 * Round-trips the whole-list caches through a real Redis. These are the cases that
 * pushed them off sorted sets: insertion order, duplicates and null fields.
 */
class StringOpsRedisTest {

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

    private static StringOps<MeetingResponse> meetingOps() {
        return new StringOps<>(service, MeetingResponse.class);
    }

    private static MeetingResponse meeting(int key, long epochSecond) {
        return MeetingResponse.builder()
                .meetingKey(key)
                .meetingName("Round " + key)
                .countryName("Country " + key)
                .location("City " + key)
                .date(Instant.ofEpochSecond(epochSecond))
                .build();
    }

    @Test
    void missReturnsNull() {
        assertThat(meetingOps().get(uniqueKey("meeting_responses"))).isNull();
    }

    @Test
    void roundTripsTheDeclaredType() {
        String key = uniqueKey("meeting_responses");
        List<MeetingResponse> stored = List.of(meeting(1, 1_700_000_000L), meeting(2, 1_700_600_000L));

        meetingOps().put(key, stored);
        Cache.ValueWrapper found = meetingOps().get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }

    @Test
    void preservesInsertionOrder() {
        String key = uniqueKey("meeting_responses");
        // Deliberately not in date or key order: a string cache must not reorder.
        List<MeetingResponse> stored = List.of(
                meeting(3, 1_701_200_000L), meeting(1, 1_700_000_000L), meeting(2, 1_700_600_000L));

        meetingOps().put(key, stored);
        Cache.ValueWrapper found = meetingOps().get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }

    @Test
    void preservesDuplicateElements() {
        String key = uniqueKey("teams_standings");
        StringOps<TeamStandingsResponse> ops = new StringOps<>(service, TeamStandingsResponse.class);
        TeamStandingsResponse tied = TeamStandingsResponse.builder()
                .teamName("Equal Points GP").points(42.0).teamColour("FF0000").build();
        List<TeamStandingsResponse> stored = List.of(tied, tied);

        ops.put(key, stored);
        Cache.ValueWrapper found = ops.get(key);

        // A sorted set would collapse these into one member; a string must keep both.
        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }

    @Test
    void roundTripsNullFields() {
        String key = uniqueKey("teams_standings");
        StringOps<TeamStandingsResponse> ops = new StringOps<>(service, TeamStandingsResponse.class);
        // teamColour is null when the team is unknown, points when upstream omits it —
        // neither can be a sorted-set score.
        List<TeamStandingsResponse> stored = List.of(
                TeamStandingsResponse.builder().teamName("Unknown").points(null).teamColour(null).build());

        ops.put(key, stored);
        Cache.ValueWrapper found = ops.get(key);

        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(stored);
    }

    @Test
    void overwritingAKeyReplacesTheWholeList() {
        String key = uniqueKey("meeting_responses");
        meetingOps().put(key, List.of(meeting(1, 1_700_000_000L), meeting(2, 1_700_600_000L)));

        meetingOps().put(key, List.of(meeting(9, 1_702_000_000L)));
        Cache.ValueWrapper found = meetingOps().get(key);

        // SET replaces; a sorted set would have merged the two writes.
        assertThat(found).isNotNull();
        assertThat(found.get()).isEqualTo(List.of(meeting(9, 1_702_000_000L)));
    }

    @Test
    void roundTripsLapResponsesWithRenamedBooleanFields() {
        // is_pit_lap / outlier are renamed by @JsonProperty: a mismatch would silently
        // flip the flags the frontend filters on.
        StringOps<LapResponse> ops = new StringOps<>(service, LapResponse.class);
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

    @Test
    void handlesAFullLapOfTelemetryInOneValue() {
        // An interpolated lap is ~2000 samples at 50 ms, so this is the largest value
        // the cache carries: one SET and one GET of a few hundred KB.
        StringOps<CarDataResponse> ops = new StringOps<>(service, CarDataResponse.class);
        String key = uniqueKey("car_data");
        List<CarDataResponse> stored = new ArrayList<>();
        for (int i = 0; i < 2500; i++) {
            stored.add(CarDataResponse.builder()
                    .id((long) i)
                    .sessionId(9159L)
                    .driverNumber(55)
                    .date(Instant.ofEpochSecond(1_700_000_000L).plusMillis(i * 50L))
                    .brake(i % 7 == 0)
                    .speed(100 + i % 220)
                    .gear(1 + i % 8)
                    .throttle(i % 101)
                    .drs(i % 2)
                    .build());
        }

        ops.put(key, stored);
        Cache.ValueWrapper found = ops.get(key);

        assertThat(found).isNotNull();
        assertThat((List<?>) found.get()).hasSize(2500).isEqualTo(stored);
    }

    @Test
    void evictDropsTheWholeEntry() {
        String key = uniqueKey("meeting_responses");
        meetingOps().put(key, List.of(meeting(1, 1_700_000_000L)));
        assertThat(meetingOps().get(key)).isNotNull();

        meetingOps().evict(key);

        assertThat(meetingOps().get(key)).isNull();
    }
}
