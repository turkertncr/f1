package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.DriverLap;
import org.app.f1.dto.response.CarDataResponse;
import org.app.f1.dto.response.DeltaResponse;
import org.app.f1.dto.response.DriverResponse;
import org.app.f1.dto.response.LapResponse;
import org.app.f1.dto.response.PaceResponse;
import org.app.f1.entities.*;
import org.app.f1.exception.ResourceNotFoundException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;

import static java.lang.Math.ceil;

@Service
@RequiredArgsConstructor
@Slf4j
public class LapStatsService {

    private final LapService lapService;
    private final CarDataService carDataService;
    private final DriverService driverService;
    private final SessionService sessionService;

    @Cacheable(value = "laps", key = "#sessionKey + '-' + #driverNumber", unless = "#result.isEmpty()")
    public List<LapResponse> getLapResponses(int sessionKey, int driverNumber) {
        var carDataMap = carDataService.getCarDataFromDb(sessionKey, driverNumber);
        return lapService.getLaps(sessionKey, driverNumber).stream()
                .map(lap -> {
                    var lapList = carDataMap.getOrDefault(lap.getLapNumber(), List.of());
                    return getLapResponse(lap, lapList);
                })
                .toList();
    }

    @Cacheable(value = "paces", key = "#sessionKey", unless = "#result.isEmpty()")
    public List<PaceResponse> buildPaceResponse(int sessionKey) {
        List<PaceResponse> paces = new ArrayList<>();

        Session session = sessionService.fetchSession(sessionKey);
        var sessionDrivers = session.getDrivers();
        if (sessionDrivers.isEmpty()) {

            sessionDrivers = driverService.fetchAndSaveDrivers(session, session.getMeeting().getYear());
            if (sessionDrivers.isEmpty())
                throw new ResourceNotFoundException("No drivers found for session: " + sessionKey);
        }

        var map = getPaces(sessionKey);

        for (Driver driver : sessionDrivers) {
            var entry = driverService.getDriverEntry(driver, session.getMeeting().getYear());
            Double pace = map.get(entry.getDriverNumber());
            if (pace == null) {
                continue;
            }

            paces.add(new  PaceResponse(DriverResponse.fromEntity(driver, entry), pace));
        }
        return paces;
    }

    public LapResponse getLapAsResponse(int sessionKey, int driverNumber, int lapNumber) {
        var lap = lapService.getLap(sessionKey, driverNumber, lapNumber);
        List<CarData> carData = lap.timeWindow().isPresent()
                ? carDataService.loadCarDataByLap(sessionKey, driverNumber, lapNumber)
                : List.of();
        return getLapResponse(lap, carData);
    }

    private IntSummaryStatistics getStats(Stream<CarData> stream) {
        return stream
                .filter(Objects::nonNull)
                .map(CarData::getSpeed)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .summaryStatistics();
    }

    private LapResponse getLapResponse(Lap lap, List<CarData> lapList) {
        var stats = getStats(lapList.stream());
        int avgSpeed = stats.getCount() > 0 ? (int) stats.getAverage() : 0;
        int topSpeed = stats.getCount() > 0 ? stats.getMax() : 0;
        return LapResponse.fromEntity(lap, avgSpeed, topSpeed);
    }

    private Map<Integer, Double> getPaces(int sessionKey) {
        var list = lapService.getAllLaps(sessionKey);
        Map<Integer, List<Lap>> map = new HashMap<>();

        for (Lap lap : list) {
            map.computeIfAbsent(lap.getDriverNumber(), k -> new ArrayList<>()).add(lap);
        }

        Map<Integer, Double> paces = new HashMap<>();

        map.forEach((k, v) -> {
            DoubleSummaryStatistics stats = v.stream()
                    .filter(Objects::nonNull)
                    .filter(lap -> !lap.isOutlier() && !lap.isPitLap())
                    .map(Lap::getDuration)
                    .filter(Objects::nonNull)
                    .mapToDouble(Double::doubleValue)
                    .summaryStatistics();

            if (stats.getCount() == 0) {
                return;
            }
            paces.put(k, stats.getAverage());
        });
        return paces;
    }

    @Cacheable(value = "delta",
            key = "#sessionKey + ':' + T(String).join(',', #laps.![driverNumber() + '-' + lapNumber()])",
            unless = "#result.comparisons().isEmpty()")
    public DeltaResponse getDelta(int sessionKey, List<DriverLap> laps) {

        DriverLap refLap = laps.get(0);
        PreparedLap ref = prepareLap(sessionKey, refLap.driverNumber(), refLap.lapNumber());

        var comparisons = new ArrayList<DeltaResponse.Comparison>();
        for (DriverLap other : laps.subList(1, laps.size())) {
            List<Double> deltas = compareDrivers(ref, prepareLap(sessionKey, other.driverNumber(), other.lapNumber()));
            comparisons.add(new DeltaResponse.Comparison(other.driverNumber(), other.lapNumber(), deltas));
        }
        return new DeltaResponse(sessionKey, refLap, STEP, comparisons);
    }

    private static final int STEP = 8;

    private record PreparedLap(Instant start, List<Instant> marks, double rest, double total, double[] bounds) {}

    private PreparedLap prepareLap(int sessionKey, int driverNumber, int lapNumber) {
        Lap lap = lapService.getLap(sessionKey, driverNumber, lapNumber);

        Instant end = lapEnd(lap, sessionKey, driverNumber);
        Instant start = end.minusMillis(Math.round(lap.getDuration() * 1000));

        List<CarDataResponse> data = trimToLapEnd(
                carDataService.getCarDataResponse(sessionKey, driverNumber, lapNumber), end);

        var p = findIntervals(data, start);
        var marks = p.getValue();
        double total = (marks.size() - 2) * STEP + p.getKey();
        double[] bounds = sectorBounds(marks, start, lap.getSectors()
                .stream()
                .map(Sector::getTime)
                .toList(), total);
        return new PreparedLap(start, marks, p.getKey(), total, bounds);
    }

    private List<Double> compareDrivers(PreparedLap ref, PreparedLap other) {
        var t1 = other.marks();
        var t2 = ref.marks();

        List<Double> stream = new ArrayList<>();
        for (int i = 0; i < t1.size(); i++) {
            var refDist = mapDistance(Math.min(i * STEP, other.total()), other.bounds(), ref.bounds());
            int lastMark = t2.size() - 2;
            var idx = refDist / STEP;
            if (refDist > lastMark * STEP) {
                idx = lastMark + (refDist - lastMark * STEP) / ref.rest();
            }
            Instant oi = getAt(t2, idx);
            long elapsed1 = ChronoUnit.MILLIS.between(other.start(), t1.get(i));
            long elapsed2 = ChronoUnit.MILLIS.between(ref.start(), oi);
            stream.add((double) (elapsed1 - elapsed2) / 1000);
        }
        return stream;
    }

    private Instant getAt(List<Instant> times, double idx) {
        int x1 = (int) idx;
        int x2 = (int) ceil(idx);
        if (x2 > times.size() - 1) x2 = times.size() - 1;
        Instant y1 = times.get(x1);
        if (x1 == x2) return y1;
        Instant y2 = times.get(x2);
        long d = ChronoUnit.MILLIS.between(y1, y2);
        return y1.plusMillis((long) (((idx - x1) * (d)) / (x2 - x1)));
    }

    private Map.Entry<Double, List<Instant>> findIntervals(List<CarDataResponse> carData, Instant lapStart) {
        List<Instant> intervals = new ArrayList<>();
        intervals.add(lapStart);
        double dist = 0;
        double prevSpeed = carData.get(0).speed();
        Instant prevTime = lapStart;
        for (var cd : carData) {
            if (!cd.date().isAfter(prevTime)) continue;
            double avgSpeed = (cd.speed() + prevSpeed) / 2;
            double delta = (double) (ChronoUnit.MILLIS.between(prevTime, cd.date())) / 1000;
            dist += toMs(avgSpeed) * delta;

            while (dist >= STEP) {
                dist -= STEP;
                double time = delta - dist / toMs(avgSpeed);
                intervals.add(prevTime.plusNanos((long) (time * 1_000_000_000)));
            }

            prevTime = cd.date();
            prevSpeed = cd.speed();
        }
        if (dist > 0) intervals.add(prevTime);

        return Map.entry(dist, intervals);
    }

    private Instant lapEnd(Lap lap, int sessionKey, int driverNumber) {
        try {
            var next = lapService.getLap(sessionKey, driverNumber, lap.getLapNumber() + 1);
            return next.getLapStart();
        } catch (ResourceNotFoundException ignored) {
        }
        return lap.getLapStart().plusMillis(Math.round(lap.getDuration() * 1000));
    }

    private List<CarDataResponse> trimToLapEnd(List<CarDataResponse> data, Instant end) {
        List<CarDataResponse> trimmed = new ArrayList<>(data);
        trimmed.removeIf(cd -> cd.date().isAfter(end));
        trimmed.add(getLast(trimmed.get(trimmed.size() - 1), end));
        return trimmed;
    }

    private double[] sectorBounds(List<Instant> marks, Instant start, List<Double> sectors, double total) {
        double[] bounds = {0, 0, 0, total};
        double sectorEnd = 0;
        for (int s = 0; s < 2; s++) {
            sectorEnd += sectors.get(s);
            for (int j = 1; j < marks.size(); j++) {
                double tPrev = ChronoUnit.MILLIS.between(start, marks.get(j - 1)) / 1000.0;
                double tCurr = ChronoUnit.MILLIS.between(start, marks.get(j)) / 1000.0;
                if (tCurr >= sectorEnd) {
                    bounds[s + 1] = (j - 1 + (sectorEnd - tPrev) / (tCurr - tPrev)) * STEP;
                    break;
                }
            }
        }
        return bounds;
    }

    private double mapDistance(double d, double[] from, double[] to) {
        int k = d < from[1] ? 0 : d < from[2] ? 1 : 2;
        double f = (d - from[k]) / (from[k + 1] - from[k]);
        return to[k] + f * (to[k + 1] - to[k]);
    }

    private CarDataResponse getLast(CarDataResponse data, Instant date) {
        return data.toBuilder()
                .date(date)
                .build();
    }

    private double toMs(double speed) {
        return speed * 10 / 36;
    }
}
