package org.app.f1.service.external;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.request.*;
import org.app.f1.entities.*;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.exception.ServiceUnavailableException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings("unused")
public class OpenF1Client {

    private static final String RETRY_NAME = "openF1Retry";
    private static final String RATE_LIMITER_NAME = "openF1RateLimiter";
    private static final String CIRCUIT_BREAKER_NAME = "openF1CircuitBreaker";

    @Qualifier("openF1RestClient")
    private final RestClient restClient;

    private final Cache<String, Instant> attempts = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(3)).build();

    @Retry(name = RETRY_NAME, fallbackMethod = "getMeetingsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getMeetingsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getMeetingsFallback")
    public List<Meeting> getMeetings(int year) {
        log.debug("Fetching meetings for year: {}", year);
        return fetchAndMap(
                Endpoints.meetings,
                Map.of("year", year),
                new ParameterizedTypeReference<>() {
                },
                MeetingRequest::buildEntity
        );
    }

    private List<Meeting> getMeetingsFallback(int year, Throwable t) {
        log.error("Fallback triggered for getMeetings(year={}): {}", year, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getMeetingFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getMeetingFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getMeetingFallback")
    public MeetingRequest getMeeting(int meetingKey) {
        log.debug("Fetching meeting for key: {}", meetingKey);
        return retrieveSingle(
                Endpoints.meetings,
                Map.of("meeting_key", meetingKey),
                new ParameterizedTypeReference<>() {
                },
                "Meeting not found with key: " + meetingKey
        );
    }

    private MeetingRequest getMeetingFallback(int meetingKey, Throwable t) {
        log.error("Fallback triggered for getMeeting(meetingKey={}): {}", meetingKey, t.getMessage());
        throwIfApiUnavailable(t);
        throw new ResourceNotFoundException("Meeting not found with key: " + meetingKey);
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getSessionsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getSessionsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getSessionsFallback")
    public List<Session> getSessions(Meeting meeting) {
        log.debug("Fetching sessions for meeting: {} (key: {})", meeting.getName(), meeting.getMeetingKey());
        return fetchAndMap(
                Endpoints.sessions,
                Map.of("meeting_key", meeting.getMeetingKey()),
                new ParameterizedTypeReference<List<SessionRequest>>() {
                },
                dto -> dto.buildEntity(meeting)
        );
    }

    private List<Session> getSessionsFallback(Meeting meeting, Throwable t) {
        log.error("Fallback triggered for getSessions(meetingKey={}): {}", meeting.getMeetingKey(), t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getSessionsByYearFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getSessionsByYearFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getSessionsByYearFallback")
    public List<Session> getSessionsByYear(int year, Map<Integer, Meeting> meetingsByKey) {
        log.debug("Fetching sessions for year: {}", year);
        List<SessionRequest> requests = retrieveList(
                Endpoints.sessions,
                Map.of("year", year),
                new ParameterizedTypeReference<>() {
                }
        );
        return requests.stream()
                .filter(dto -> meetingsByKey.containsKey(dto.meetingKey()))
                .map(dto -> dto.buildEntity(meetingsByKey.get(dto.meetingKey())))
                .toList();
    }

    private List<Session> getSessionsByYearFallback(int year, Map<Integer, Meeting> meetingsByKey, Throwable t) {
        log.error("Fallback triggered for getSessionsByYear(year={}): {}", year, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getResultsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getResultsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getResultsFallback")
    public List<Result> getResults(Session session) {
        log.debug("Fetching results for session: {} (key: {})", session.getSessionName(), session.getSessionKey());
        return fetchAndMap(
                Endpoints.result,
                Map.of("session_key", session.getSessionKey()),
                new ParameterizedTypeReference<>() {
                },
                ResultRequest::buildEntity
        );
    }

    private List<Result> getResultsFallback(Session session, Throwable t) {
        log.error("Fallback triggered for getResults(sessionKey={}): {}", session.getSessionKey(), t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getDriversFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getDriversFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getDriversFallback")
    public List<Driver> getDrivers(Session session) {
        log.debug("Fetching drivers for session: {}", session.getSessionKey());
        return fetchAndMap(
                Endpoints.drivers,
                Map.of("session_key", session.getSessionKey()),
                new ParameterizedTypeReference<>() {
                },
                DriverRequest::buildEntity
        );
    }

    private List<Driver> getDriversFallback(Session session, Throwable t) {
        log.error("Fallback triggered for getDrivers(sessionKey={}): {}", session.getSessionKey(), t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getStintsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getStintsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getStintsFallback")
    public List<Stint> getStints(Session session, int driverNumber) {
        log.debug("Fetching stint requests for session: {}, driver: {}", session.getSessionKey(), driverNumber);
        return fetchAndMap(
                Endpoints.stints,
                Map.of("session_key", session.getSessionKey(), "driver_number", driverNumber),
                new ParameterizedTypeReference<List<StintRequest>>() {
                },
                dto -> dto.buildEntity(session.getMeeting(), session)
        );
    }

    private List<Stint> getStintsFallback(Session session, int driverNumber, Throwable t) {
        log.error("Fallback triggered for getStints(sessionKey={}, driverNumber={}): {}", session.getSessionKey(), driverNumber, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getAllStintsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getAllStintsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getAllStintsFallback")
    public List<Stint> getAllStints(Session session) {
        log.debug("Fetching stint requests for session: {}", session.getSessionKey());
        return fetchAndMap(
                Endpoints.stints,
                Map.of("session_key", session.getSessionKey()),
                new ParameterizedTypeReference<List<StintRequest>>() {
                },
                dto -> dto.buildEntity(session.getMeeting(), session)
        );
    }

    private List<Stint> getAllStintsFallback(Session session, Throwable t) {
        log.error("Fallback triggered for getAllStints(sessionKey={}): {}", session.getSessionKey(), t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getDriverRequestsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getDriverRequestsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getDriverRequestsFallback")
    public List<DriverRequest> getDriverRequests(Session session) {
        log.debug("Fetching driver requests for session: {}", session.getSessionKey());
        return retrieveList(
                Endpoints.drivers,
                Map.of("session_key", session.getSessionKey()),
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private List<DriverRequest> getDriverRequestsFallback(Session session, Throwable t) {
        log.error("Fallback triggered for getDriverRequests(sessionKey={}): {}", session.getSessionKey(), t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getSessionFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getSessionFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getSessionFallback")
    public SessionRequest getSession(int sessionKey) {
        log.debug("Fetching session for key: {}", sessionKey);
        return retrieveSingle(
                Endpoints.sessions,
                Map.of("session_key", sessionKey),
                new ParameterizedTypeReference<>() {
                },
                "Session not found with key: " + sessionKey
        );
    }

    private SessionRequest getSessionFallback(int sessionKey, Throwable t) {
        log.error("Fallback triggered for getSession(sessionKey={}): {}", sessionKey, t.getMessage());
        throwIfApiUnavailable(t);
        throw new ResourceNotFoundException("Session not found with key: " + sessionKey);
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getLapsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getLapsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getLapsFallback")
    public List<LapRequest> getLaps(int sessionKey, int driverNumber) {
        log.debug("Fetching lap requests for session: {}, driver: {}", sessionKey, driverNumber);
        return retrieveList(
                Endpoints.laps,
                Map.of("session_key", sessionKey, "driver_number", driverNumber),
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private List<LapRequest> getLapsFallback(int sessionKey, int driverNumber, Throwable t) {
        log.error("Fallback triggered for getLaps(sessionKey={}, driverNumber={}): {}", sessionKey, driverNumber, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getAllLapsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getAllLapsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getAllLapsFallback")
    public List<LapRequest> getAllLaps(int sessionKey) {
        log.debug("Fetching lap requests for session: {}", sessionKey);
        return retrieveList(
                Endpoints.laps,
                Map.of("session_key", sessionKey),
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private List<LapRequest> getAllLapsFallback(int sessionKey, Throwable t) {
        log.error("Fallback triggered for getLaps(sessionKey={}): {}", sessionKey, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getCarDataFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getCarDataFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getCarDataFallback")
    public List<CarDataRequest> getCarData(int sessionKey, int driverNumber, Instant lapStart, Instant lapEnd) {
        log.debug("Fetching car data for session: {}, driver: {}", sessionKey, driverNumber);
        Map<String, Object> params = new HashMap<>();
        params.put("session_key", sessionKey);
        params.put("driver_number", driverNumber);
        params.put("date>", lapStart);
        params.put("date<", lapEnd);
        return retrieveList(
                Endpoints.car_data,
                params,
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private List<CarDataRequest> getCarDataFallback(int sessionKey, int driverNumber, Instant lapStart, Instant lapEnd, Throwable t) {
        log.error("Fallback triggered for getCarData(sessionKey={}, driverNumber={}): {}", sessionKey, driverNumber, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getAllCarDataFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getAllCarDataFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getAllCarDataFallback")
    public List<CarDataRequest> getAllCarData(int sessionKey, int driverNumber) {
        log.debug("Fetching all car data for session: {}, driver: {}", sessionKey, driverNumber);
        return retrieveList(
                Endpoints.car_data,
                Map.of("session_key", sessionKey, "driver_number", driverNumber),
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private List<CarDataRequest> getAllCarDataFallback(int sessionKey, int driverNumber, Throwable t) {
        log.error("Fallback triggered for getAllCarData(sessionKey={}, driverNumber={}): {}", sessionKey, driverNumber, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getLocationsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getLocationsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getLocationsFallback")
    public List<LocationRequest> getLocations(int sessionKey, int driverNumber, Instant dateStart, Instant dateEnd) {
        log.debug("Fetching location requests for session: {}, driver: {}", sessionKey, driverNumber);
        Map<String, Object> params = new HashMap<>();
        params.put("session_key", sessionKey);
        params.put("driver_number", driverNumber);
        params.put("date>", dateStart);
        params.put("date<", dateEnd);
        return retrieveList(
                Endpoints.location,
                params,
                new ParameterizedTypeReference<>() {
                }
        );
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getStandingsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getStandingsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getStandingsFallback")
    public List<TeamStandings> getTeamsStandings(int sessionKey) {
        log.debug("Fetching team standings for session: {}",
                sessionKey);
        return retrieveList(
                Endpoints.teams_standings,
                Map.of("session_key", sessionKey),
                new
                        ParameterizedTypeReference<>() {
                        }
        );
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getStandingsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getStandingsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getStandingsFallback")
    public List<DriverStandings> getDriversStandings(int sessionKey) {
        log.debug("Fetching driver standings for session: {}",
                sessionKey);
        return retrieveList(
                Endpoints.drivers_standings,
                Map.of("session_key", sessionKey),
                new
                        ParameterizedTypeReference<>() {
                        }
        );
    }

    private List<Standings> getStandingsFallback(int sessionKey, Throwable t) {
        log.error("Fallback triggered for standings(sessionKey={}): {}", sessionKey, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getDriversStandingsByRangeFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getDriversStandingsByRangeFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getDriversStandingsByRangeFallback")
    public List<DriverStandings> getDriversStandingsByRange(int sessionStart, int sessionEnd) {
        log.debug("Fetching driver standings for range {} - {}",
                sessionStart, sessionEnd);
        return retrieveList(
                Endpoints.drivers_standings,
                Map.of("session_key>", sessionStart, "session_key<", sessionEnd),
                new ParameterizedTypeReference<>() {}
        );
    }

    private List<Standings> getDriversStandingsByRangeFallback(int sessionStart, int sessionEnd, Throwable t) {
        log.error("Fallback triggered for standings(minKey={} - maxKey={}): {}", sessionStart, sessionEnd, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }


    private List<LocationRequest> getLocationsFallback(int sessionKey, int driverNumber, Instant dateStart, Instant dateEnd, Throwable t) {
        log.error("Fallback triggered for getLocations(sessionKey={}, driverNumber={}): {}", sessionKey, driverNumber, t.getMessage());
        throwIfApiUnavailable(t);
        return Collections.emptyList();
    }

    @Retry(name = RETRY_NAME, fallbackMethod = "getSessionsFallback")
    @RateLimiter(name = RATE_LIMITER_NAME, fallbackMethod = "getSessionsFallback")
    @CircuitBreaker(name = CIRCUIT_BREAKER_NAME, fallbackMethod = "getSessionsFallback")
    public List<Session> getSessionsByYear(int year) {
        log.debug("Fetching all sessions in the year {}", year);
        return retrieveList(
                Endpoints.sessions,
                Map.of("year", year),
                new ParameterizedTypeReference<>() {
                }
        );
    }

    private void throwIfApiUnavailable(Throwable t) {
        if (t instanceof CallNotPermittedException
                || t instanceof RequestNotPermitted
                || t instanceof ResourceAccessException
                || t instanceof HttpServerErrorException
                || t instanceof HttpClientErrorException.TooManyRequests) {
            throw new ServiceUnavailableException("OpenF1 API is currently unavailable");
        }
    }

    private <D, E> List<E> fetchAndMap(
            String endpoint,
            Map<String, Object> params,
            ParameterizedTypeReference<List<D>> typeRef,
            Function<D, E> mapper
    ) {
        List<D> dtos = retrieveList(endpoint, params, typeRef);
        return dtos.stream()
                .map(mapper)
                .toList();
    }

    private <T> List<T> retrieveList(
            String endpoint,
            Map<String, Object> params,
            ParameterizedTypeReference<List<T>> typeRef
    ) {
        List<T> result = retrieve(endpoint, params, typeRef);
        if (result.isEmpty()) {
            log.warn("No data returned from endpoint: {} with params: {}", endpoint, params);
            return Collections.emptyList();
        }
        return result;
    }

    private <T> T retrieveSingle(
            String endpoint,
            Map<String, Object> params,
            ParameterizedTypeReference<List<T>> typeRef,
            String errorMessage
    ) {
        List<T> result = retrieve(endpoint, params, typeRef);
        if (result.isEmpty()) {
            throw new ResourceNotFoundException(errorMessage);
        }
        return result.get(0);
    }

    @SuppressWarnings("unchecked")
    private <T> T retrieve(String path, Map<String, Object> params, ParameterizedTypeReference<T> typeRef) {
        var query = UriComponentsBuilder.fromPath(path);
        params.forEach((k, v) -> {
            if (v != null) query.queryParam(k, v);
        });
        String key = query.build().toUriString();

        if (attempts.getIfPresent(key) != null) {
            return (T) Collections.emptyList();
        }

        T body;
        try {
            body = restClient.get()
                    .uri(b -> {
                        b.path(path);
                        params.forEach((k, v) -> { if (v != null) b.queryParam(k, v); });
                        return b.build();
                    })
                    .retrieve()
                    .body(typeRef);
        } catch (HttpClientErrorException.NotFound e) {
            body = (T) Collections.emptyList();
        } catch (RestClientException e) {
            log.error("OpenF1 request failed: {} -> {}", key, e.getMessage());
            throw e;
        }

        if (body == null || (body instanceof Collection<?> c && c.isEmpty())) {
            attempts.put(key, Instant.now());
            return (T) Collections.emptyList();
        }
        return body;
    }
}