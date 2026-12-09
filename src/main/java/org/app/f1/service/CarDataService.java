package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.request.CarDataRequest;
import org.app.f1.dto.response.CarDataResponse;
import org.app.f1.entities.CarData;
import org.app.f1.entities.Lap;
import org.app.f1.entities.Session;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.CarDataRepo;
import org.app.f1.service.external.OpenF1Client;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class CarDataService implements SingleFlightLoader<CarData> {

    private final CarDataRepo carDataRepo;
    private final SessionService sessionService;
    private final LapService lapService;
    private final OpenF1Client openF1Client;
    private final DataImportService dataImportService;
    private final ConcurrentHashMap<String, CompletableFuture<List<CarData>>> inFlight = new ConcurrentHashMap<>();

    @Cacheable(value = "car_data", key = "#sessionKey + ':' + #driverNumber + ':' + #lapNumber", unless = "#result.isEmpty()")
    public List<CarData> loadCarDataByLap(int sessionKey, int driverNumber, int lapNumber) {
        return loadData(sessionKey, driverNumber, lapNumber, inFlight);
    }

    public List<CarData> doLoadCarDataByLap(int sessionKey, int driverNumber, int lapNumber) {
        Lap lap = lapService.getLap(sessionKey, driverNumber, lapNumber);
        Lap.TimeWindow window = lap.timeWindow().orElseThrow(() -> new ResourceNotFoundException(
                "Lap " + lapNumber + " of driver " + driverNumber + " has no start time or duration, "
                        + "so its car data cannot be located"));

        long durationMs = Math.round(lap.getDuration() * 1000);
        Instant lapEnd = nextLapStart(sessionKey, driverNumber, lapNumber)
                .orElse(lap.getLapStart().plusMillis(durationMs));
        Instant lapStart = lapEnd.minusMillis(durationMs);

        Instant from = lapStart.minus(EDGE_PADDING);
        Instant to = lapEnd.plus(EDGE_PADDING);

        var data = carDataRepo.loadCarData(sessionKey, driverNumber, from, to);
        if (window.isCoveredBy(data.stream().map(CarData::getDate).toList()) && coversBounds(data, lapStart, lapEnd)) {
            return interpolateCarData(data, lapStart, lapEnd);
        }

        Session session = sessionService.fetchSession(sessionKey);
        List<CarDataRequest> requests = openF1Client.getCarData(sessionKey, driverNumber, from, to);
        List<CarData> carData = requests.stream().map(rq -> rq.buildEntity(session, lapNumber)).toList();

        dataImportService.saveAllCarData(carData);
        return interpolateCarData(carData, lapStart, lapEnd);
    }

    @Override
    public List<CarData> doFlightTask(int sessionKey, int driverNumber, int lapNumber) {
        return doLoadCarDataByLap(sessionKey, driverNumber, lapNumber);
    }

    private static final Duration EDGE_PADDING = Duration.ofSeconds(1);

    private java.util.Optional<Instant> nextLapStart(int sessionKey, int driverNumber, int lapNumber) {
        try {
            return java.util.Optional.ofNullable(lapService.getLap(sessionKey, driverNumber, lapNumber + 1).getLapStart());
        } catch (ResourceNotFoundException e) {
            return java.util.Optional.empty();
        }
    }

    private static boolean coversBounds(List<CarData> data, Instant start, Instant end) {
        return !data.isEmpty()
                && !data.get(0).getDate().isAfter(start)
                && !data.get(data.size() - 1).getDate().isBefore(end);
    }

    @Cacheable(value = "car_data", key = "#sessionKey + ':' + #driverNumber + ':' + #lapNumber", unless = "#result.isEmpty()")
    public List<CarDataResponse> getCarDataResponse(int sessionKey, int driverNumber, int lapNumber) {
        return loadCarDataByLap(sessionKey, driverNumber, lapNumber)
                .stream()
                .map(CarDataResponse::fromEntity).toList();
    }

    public Map<Integer, List<CarData>> getCarDataFromDb(int sessionKey, int driverNumber) {
        return carDataRepo.getAllBySessionAndDriverNumber(sessionKey, driverNumber)
                .stream()
                .collect(Collectors.groupingBy(CarData::getLapNumber));
    }

    public List<CarData> interpolateCarData(List<CarData> data, Instant start, Instant end) {

        if (data == null || data.size() < 2) {
            return data;
        }

        CarData first = data.get(0);
        CarData second = data.get(1);

        long startMs = start.toEpochMilli();
        long lst = end.toEpochMilli(); // last time
        long curr = startMs - 50; // current time

        Integer driverNumber = first.getDriverNumber();
        Session session = first.getSession();
        Integer lapNumber = first.getLapNumber();

        List<CarData> processed = new ArrayList<>();

        int idx = 2;
        while (curr < lst) {
            curr = Math.min(curr + 50, lst);

            long t1 = second.getDate().toEpochMilli();

            while (curr > t1 && idx < data.size()) {
                first = second;
                second = data.get(idx++);
                t1 = second.getDate().toEpochMilli();
            }

            long t0 = first.getDate().toEpochMilli();

            long dx1 = t1 - curr;
            long dx0 = curr - t0;
            long dx10 = t1 - t0;

            if (dx10 == 0) continue;

            int speed = (int) Math.round((first.getSpeed() * dx1 + second.getSpeed() * dx0) / (double) dx10);
            int throttle = (int) Math.round((first.getThrottle() * dx1 + second.getThrottle() * dx0) / (double) dx10);

            boolean brake = dx1 > dx0 ? first.getBrake() : second.getBrake();
            int gear = dx1 > dx0 ? first.getGear() : second.getGear();
            Integer drs = dx1 > dx0 ? first.getDrs() : second.getDrs();
            if (drs == null) { drs = 0; }

            CarData cd = CarData.builder()
                    .driverNumber(driverNumber)
                    .lapNumber(lapNumber)
                    .session(session)
                    .date(Instant.ofEpochMilli(curr))
                    .speed(speed)
                    .throttle(throttle)
                    .brake(brake)
                    .gear(gear)
                    .drs(drs)
                    .build();

            processed.add(cd);
        }

        return processed;
    }
}
