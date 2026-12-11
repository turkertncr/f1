package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.request.LapRequest;
import org.app.f1.entities.*;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.LapRepo;
import org.app.f1.repositories.SessionRepo;
import org.app.f1.service.external.OpenF1Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Slf4j
public class LapService {

    private final OpenF1Client openF1Client;
    private final SessionService sessionService;
    private final DataImportService dataImportService;
    private final LapRepo lapRepo;
    private final SessionRepo sessionRepo;
    private final FlightService flightService;
    private final PlatformTransactionManager txManager;

    @Value("${outlier_threshold}")
    private double OUTLIER_THRESHOLD;

    @Transactional
    public List<Lap> getLaps(int sessionKey, int driverNumber) {
        Session session = sessionService.fetchSession(sessionKey);

        if (!session.lapsComplete()) {
            if (session.hasSettled(Instant.now())) {
                // Finished session: one full import covers every driver and marks the session complete.
                importAllLaps(session);
                log.info("validating laps");
            } else {
                // Live session: keep pulling this driver's laps; upserts fill in the new ones.
                String key = "laps:%d:%d".formatted(sessionKey, driverNumber);
                flightService.run(key, () -> {
                    List<LapRequest> requests = openF1Client.getLaps(sessionKey, driverNumber);
                    saveLapsAndSectors(session, requests,
                            () -> lapRepo.getAllBySessionKeyAndDriverNumber(sessionKey, driverNumber));
                    return null;
                });
            }
        }

        return lapRepo.findAllBySessionKeyAndDriverNumber(sessionKey, driverNumber);
    }

    @Transactional
    public Lap getLap(int sessionKey, int driverNumber, int lapNumber) {
        return lapRepo.findBySessionKeyAndDriverNumberAndLapNumber(sessionKey, driverNumber, lapNumber)
                .orElseGet(() -> getLaps(sessionKey, driverNumber).stream()
                        .filter(l -> l.getLapNumber() == lapNumber)
                        .findFirst()
                        .orElseThrow(() -> new ResourceNotFoundException(
                                "Lap " + lapNumber + " not found for driver " + driverNumber)));
    }

    @Transactional
    public List<Lap> getAllLaps(int sessionKey) {
        Session session = sessionService.fetchSession(sessionKey);
        if (!session.lapsComplete()) {
            importAllLaps(session);
        }
        return lapRepo.getAllBySessionKey(sessionKey);
    }

    private <T> T inNewTx(Supplier<T> work) {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx.execute(status -> work.get());
    }

    private void importAllLaps(Session session) {
        int sessionKey = session.getSessionKey();
        flightService.run("laps:all:" + sessionKey, () -> inNewTx(() -> {
            List<LapRequest> requests = openF1Client.getAllLaps(sessionKey);
            if (!requests.isEmpty()) {
                saveLapsAndSectors(session, requests, () ->
                        lapRepo.getAllBySessionKey(sessionKey));
                sessionRepo.markLapsLoaded(sessionKey, Instant.now());
            }
            return null;
        }));
    }

    private void saveLapsAndSectors(Session session, List<LapRequest> requests, Supplier<List<Lap>> reloadLaps) {
        if (requests.isEmpty()) {
            return;
        }
        double median = computeMedian(requests);
        dataImportService.saveAllLaps(filterOutlier(requests, session, median));
        saveSectors(reloadLaps.get(), requests);
    }

    private void saveSectors(List<Lap> savedLaps, List<LapRequest> requests) {
        Map<String, Lap> byDriverAndLapNumber = savedLaps.stream()
                .collect(Collectors.toMap(l -> l.getDriverNumber() + "-" + l.getLapNumber(), l -> l));

        List<Sector> sectors = requests.stream()
                .flatMap(request -> {
                    Lap lap = byDriverAndLapNumber.get(request.driverNumber() + "-" + request.lapNumber());
                    if (lap == null) {
                        return Stream.empty();
                    }
                    return Stream.of(
                            buildSector(lap, 1, request.sectorDuration1(), request.sectorSegments1()),
                            buildSector(lap, 2, request.sectorDuration2(), request.sectorSegments2()),
                            buildSector(lap, 3, request.sectorDuration3(), request.sectorSegments3()));
                })
                .toList();

        if (!sectors.isEmpty()) {
            dataImportService.saveAllSectors(sectors);
        }
    }

    private List<Lap> filterOutlier(List<LapRequest> laps, Session session, double median) {
        return laps.stream()
                .map(request -> {
                    boolean isOutlier = request.duration() != null
                            && request.duration() > median * OUTLIER_THRESHOLD;
                    return request.buildEntity(session, isOutlier);
                })
                .toList();
    }

    private double computeMedian(List<LapRequest> requests) {
        List<Double> durations = requests.stream()
                .filter(r -> r.duration() != null && (r.isPitLap() == null || !r.isPitLap()))
                .map(LapRequest::duration)
                .sorted()
                .toList();
        if (durations.isEmpty()) return Double.MAX_VALUE;
        return durations.get(durations.size() / 2);
    }

    private Sector buildSector(Lap lap, int order, Double duration, List<Integer> segments) {
        return Sector.builder()
                .lap(lap)
                .sector(order)
                .time(duration)
                .segments(segments)
                .build();
    }
}
