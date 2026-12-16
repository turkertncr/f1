package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.response.*;
import org.app.f1.entities.*;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.DriverEntryRepo;
import org.app.f1.repositories.DriverStandingsRepo;
import org.app.f1.repositories.StandingsRepo;
import org.app.f1.repositories.TeamRepo;
import org.app.f1.repositories.TeamStandingsRepo;
import org.app.f1.service.external.OpenF1Client;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StandingsService {

    private final SessionService sessionService;
    private final DataImportService dataImportService;
    private final TeamStandingsRepo teamStandingsRepo;

    private final OpenF1Client openF1Client;
    private final DriverStandingsRepo driverStandingsRepo;

    private final TeamRepo teamRepo;
    private final DriverEntryRepo driverEntryRepo;
    private final DriverService driverService;

    @Cacheable(value = "teams_standings", key = "#year", sync = true)
    public List<TeamStandingsResponse> getTeamStandings(int year) {

        int sessionKey = sessionService.getLastSessionKeyByYear(year);
        List<TeamStandings> standings = loadStandings(
                teamStandingsRepo, sessionKey, "team", () -> openF1Client.getTeamsStandings(sessionKey));

        Map<String, Team> teamMap = teamRepo.getTeamMap();

        boolean missingTeams = standings.stream()
                .anyMatch(std -> !teamMap.containsKey(std.getTeamName()));
        Map<String, Team> resolvedTeams = missingTeams
                ? warmDriversAndReloadTeams(sessionKey)
                : teamMap;

        return standings.stream()
                .map(std -> TeamStandingsResponse.fromEntity(std, resolvedTeams.get(std.getTeamName())))
                .toList();
    }

    @Cacheable(value = "drivers_standings", key = "#year", sync = true)
    public List<DriverStandingsResponse> getDriverStandings(int year) {

        int sessionKey = sessionService.getLastSessionKeyByYear(year);
        List<DriverStandings> standings = loadStandings(
                driverStandingsRepo, sessionKey, "driver",
                () -> openF1Client.getDriversStandings(sessionKey));

        Map<Integer, Driver> driverMap = getDriverMap(year);

        boolean missingDrivers = standings.stream()
                .anyMatch(std -> !driverMap.containsKey(std.getDriverNumber()));
        Map<Integer, Driver> resolvedDrivers = missingDrivers
                ? warmDriversAndReloadDrivers(sessionKey, year)
                : driverMap;

        Map<Integer, String> teamColours = new HashMap<>();
        driverService.buildDriverResponses(new HashSet<>(resolvedDrivers.values()), year)
                .forEach(r -> teamColours.putIfAbsent(r.driverNumber(), r.teamColour()));

        return standings.stream()
                .map(std -> DriverStandingsResponse.fromEntity(
                        std,
                        resolvedDrivers.get(std.getDriverNumber()),
                        teamColours.get(std.getDriverNumber())))
                .toList();
    }

    private Map<Integer, List<DriverStandings>> loadRaceStandings(List<Integer> raceKeys) {
        int min = Collections.min(raceKeys);
        int max = Collections.max(raceKeys);

        Map<Integer, List<DriverStandings>> bySession = getStandingsBetween(min, max);
        Set<Integer> missing = raceKeys.stream()
                .filter(k -> !bySession.containsKey(k))
                .collect(Collectors.toSet());
        if (missing.isEmpty()) {
            return bySession;
        }

        List<DriverStandings> fetched = openF1Client.getDriversStandingsByRange(min, max).stream()
                .filter(s -> missing.contains(s.getSessionKey()))
                .distinct()
                .toList();
        dataImportService.saveAllDriverStandings(fetched);

        return getStandingsBetween(min, max);
    }

    public Map<Integer, List<DriverStandings>> getStandingsBetween(int minSessionKey, int maxSessionKey) {
        var standings = driverStandingsRepo.findBySessionKeyBetween(minSessionKey, maxSessionKey);
        var map = new HashMap<Integer, List<DriverStandings>>();

        standings.forEach(
                std -> map.computeIfAbsent(std.getSessionKey(), k -> new ArrayList<>()).add(std)
        );
        return map;
    }

    @Cacheable(value = "title_progression", key = "#year", sync = true)
    public List<ProgressionResponse> getTitleProgression(int year) {
        List<Session> sessions = sessionService.getRaceSessionsByYear(year);
        Map<Integer, Driver> driverMap = new HashMap<>(getDriverMap(year));

        var raceStandings = loadRaceStandings(sessions.stream()
                .filter(s -> !s.isCancelled())
                .map(Session::getSessionKey).toList());

        List<ProgressionResponse> responses = new ArrayList<>(sessions.size());
        for (int i = 0; i < sessions.size(); i++) {
            var session = sessions.get(i);
            int sessionKey = session.getSessionKey();

            List<DriverStandings> standings = raceStandings.get(sessionKey);
            if (standings == null || standings.isEmpty()) {
                // fails for not held sessions (e.g. 2026 Saudi GP)
                // so skip them
                continue;
            }

            if (standings.stream().anyMatch(s ->
                    !driverMap.containsKey(s.getDriverNumber()))) {
                driverMap.putAll(warmDriversAndReloadDrivers(sessionKey, year));
            }

            List<DriverStandingsResponse> drivers = standings.stream()
                    .map(s -> DriverStandingsResponse.fromEntity(
                            s,
                            driverMap.get(s.getDriverNumber()),
                            ""))
                    .toList();

            responses.add(ProgressionResponse.fromEntity(i + 1, session, drivers));
        }
        return responses;
    }

    private <T extends Standings> List<T> loadStandings(StandingsRepo<T> repo, int sessionKey, String label, Supplier<List<T>> fetch) {
        List<T> standings = repo.findBySessionKey(sessionKey);
        if (!standings.isEmpty()) {
            return standings;
        }

        List<T> fetched = fetch.get();
        if (fetched.isEmpty()) {
            throw new ResourceNotFoundException("No " + label + " standings found for session key " + sessionKey);
        }

        List<T> distinct = new ArrayList<>(new LinkedHashSet<>(fetched));
        try {
            return repo.saveAll(distinct);
        } catch (DataIntegrityViolationException e) {
            List<T> persisted = repo.findBySessionKey(sessionKey);
            if (persisted.isEmpty()) {
                throw e;
            }
            log.debug("Concurrent write of {} standings for session {} won the race, using persisted rows",
                    label, sessionKey);
            return persisted;
        }
    }

    private Map<String, Team> warmDriversAndReloadTeams(int sessionKey) {
        driverService.getDrivers(sessionKey);
        return teamRepo.getTeamMap();
    }

    private Map<Integer, Driver> warmDriversAndReloadDrivers(int sessionKey, int year) {
        driverService.getDrivers(sessionKey);
        return getDriverMap(year);
    }

    private Map<Integer, Driver> getDriverMap(int year) {
        return driverEntryRepo.findBySeason(year).stream()
                .collect(Collectors.toMap(DriverEntry::getDriverNumber, DriverEntry::getDriver, (first, second) -> first));
    }
}
