package org.app.f1.service;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.entities.Session;
import org.app.f1.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.*;
import java.util.stream.Collectors;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ScheduledTask {

    private final JdbcTemplate jdbc;
    private final SessionService sessionService;
    private final DriverService driverService;
    private final LapService lapService;
    private final StintService stintService;
    private final ResultService resultService;

    @Value("${start.year}")
    private Integer start;
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration CURRENT_YEAR_REFRESH = Duration.ofHours(1);

    private final Set<Integer> years = new HashSet<>();
    private final HashMap<Integer, ArrayDeque<Session>> yearSessionMap = new HashMap<>();

    private final HashMap<Integer, Integer> retries = new HashMap<>();
    private final HashMap<Integer, Set<Integer>> gaveUp = new HashMap<>();

    private boolean initialized = false;
    private Instant lastCurrentYearLoad = Instant.EPOCH;

    @Scheduled(fixedDelay = 10_000, initialDelay = 10_000)
    public void task() {
        try {
            if (!initialized) {
                initScheduler();
                initialized = true;
            }
            refreshYears();
            refreshCurrentYear();
            processSession();
        } catch (Exception e) {
            log.error("[Scheduler] scheduled sync tick failed", e);
        }
    }

    private void initScheduler() {
        loadYears();
        List<SyncYear> storedYear = jdbc.query("select * from synced_year order by year", mapYear);
        List<Integer> completedYears = storedYear.stream().filter(syncYear -> syncYear.completed_at != null)
                .map(SyncYear::year).toList();
        List<Integer> yearsToProcess = years.stream().filter(i -> !completedYears.contains(i)).toList();
        insertYears(yearsToProcess);

        List<SyncSession> storedSessions = jdbc.query(
                "select * from synced_session where completed_at is not null", mapSession);
        Map<Integer, Set<Integer>> m = new HashMap<>();
        for (SyncSession ss : storedSessions) {
            m.computeIfAbsent(ss.year, k -> new HashSet<>()).add(ss.session_key);
        }

        for (int year : yearsToProcess) {
            loadYear(year, m.getOrDefault(year, Collections.emptySet()));
        }
    }

    private void loadYear(int year, Set<Integer> syncedKeys) {
        try {
            Instant now = Instant.now();
            Set<Integer> skipped = gaveUp.getOrDefault(year, Collections.emptySet());

            ArrayDeque<Session> sessions = sessionService.getSessionsByYear(year).stream()
                    .filter(s -> s.hasSettled(now))
                    .filter(s -> !syncedKeys.contains(s.getSessionKey()))
                    .filter(s -> !skipped.contains(s.getSessionKey()))
                    .sorted(Comparator.comparing(Session::getDateEnd, Comparator.nullsLast(Comparator.naturalOrder())))
                    .collect(Collectors.toCollection(ArrayDeque::new));

            yearSessionMap.put(year, sessions);
            if (year == Year.now().getValue()) {
                lastCurrentYearLoad = now;
            }
            log.info("[Scheduler] year: {} loaded, {} sessions to sync", year, sessions.size());
        } catch (Exception e) {
            log.warn("[Scheduler] could not load sessions for year={}", year, e);
        }
    }

    private void processSession() {
        if (yearSessionMap.isEmpty()) return;

        int maxKey = Collections.max(yearSessionMap.keySet());
        ArrayDeque<Session> sessions = yearSessionMap.get(maxKey);

        if (sessions.isEmpty()) {
            yearSessionMap.remove(maxKey);
            boolean pastYear = maxKey < Year.now().getValue();
            if (pastYear && gaveUp.getOrDefault(maxKey, Collections.emptySet()).isEmpty()) {
                setYearCompletedTrue(maxKey);
            }
            return;
        }

        Session s = sessions.pollFirst();

        try {
            handleSession(s);
            setSessionCompletedTrue(s.getSessionKey(), maxKey);
            retries.remove(s.getSessionKey());
        } catch (Exception e) {
            int retry = retries.merge(s.getSessionKey(), 1, Integer::sum);
            if (retry >= MAX_ATTEMPTS) {
                log.error("[Scheduler] failed to load session={} after {} attempts, giving up", s.getSessionKey(), MAX_ATTEMPTS, e);
                retries.remove(s.getSessionKey());
                gaveUp.computeIfAbsent(maxKey, k -> new HashSet<>()).add(s.getSessionKey());
            } else {
                log.warn("[Scheduler] session={} attempt {}/{} failed, will retry", s.getSessionKey(), retry, MAX_ATTEMPTS, e);
                sessions.addLast(s);
            }
        }
    }

    private void handleSession(Session s) {
        int key = s.getSessionKey();
        step("drivers", key, () -> driverService.getDrivers(key));
        step("laps", key, () -> lapService.getAllLaps(key));
        step("results", key, () -> resultService.findAllBySession(key));
        step("stints", key, () -> stintService.findAllStints(key));
    }

    private void step(String name, int sessionKey, Runnable action) {
        try {
            action.run();
        } catch (ResourceNotFoundException e) {
            log.debug("[Scheduler] session={} has no {}: {}", sessionKey, name, e.getMessage());
        }
    }

    private void loadYears() {
        int year = Year.now().getValue();
        while (start <= year) {
            years.add(year);
            year--;
        }
    }

    private void refreshYears() {
        int year = Year.now().getValue();
        if (!years.contains(year)) {
            initScheduler();
        }
    }

    private void refreshCurrentYear() {
        int year = Year.now().getValue();
        ArrayDeque<Session> current = yearSessionMap.get(year);
        boolean idle = current == null || current.isEmpty();
        if (idle && Instant.now().isAfter(lastCurrentYearLoad.plus(CURRENT_YEAR_REFRESH))) {
            Set<Integer> synced = new HashSet<>(jdbc.queryForList(
                    "select session_key from synced_session where year = ? and completed_at is not null",
                    Integer.class, year));
            loadYear(year, synced);
            lastCurrentYearLoad = Instant.now();
        }
    }

    private void setYearCompletedTrue(int year) {
        String sql = "update synced_year set completed_at=? where year=?";
        jdbc.update(sql, Timestamp.from(Instant.now()), year);
        log.info("[Scheduler] year: {} completed", year);
    }

    private void setSessionCompletedTrue(int sessionKey, int year) {
        String sql = """
                insert into synced_session (session_key, year, completed_at) values (?, ?, ?)
                on conflict (session_key) do update set completed_at = excluded.completed_at""";
        jdbc.update(sql, sessionKey, year, Timestamp.from(Instant.now()));
        log.info("[Scheduler] session: {} completed", sessionKey);
    }

    private void insertYears(Collection<Integer> toInsert) {
        String sql = "insert into synced_year (year, completed_at) values (?, ?) on conflict do nothing";
        jdbc.batchUpdate(sql, toInsert, toInsert.size(), (ps, year) -> {
            ps.setInt(1, year);
            ps.setNull(2, Types.TIMESTAMP);
        });
    }

    private record SyncYear(int year, Instant completed_at) {}

    private record SyncSession(int session_key, int year, Instant completed_at) {}

    private final RowMapper<SyncYear> mapYear = (rs, row) -> new SyncYear(
            rs.getInt("year"),
            Optional.ofNullable(rs.getTimestamp("completed_at"))
                    .map(Timestamp::toInstant)
                    .orElse(null)
    );

    private final RowMapper<SyncSession> mapSession = (rs, row) -> new SyncSession(
            rs.getInt("session_key"),
            rs.getInt("year"),
            Optional.ofNullable(rs.getTimestamp("completed_at"))
                    .map(Timestamp::toInstant)
                    .orElse(null)
    );
}
