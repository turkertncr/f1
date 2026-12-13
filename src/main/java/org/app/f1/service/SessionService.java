package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.response.SessionResponse;
import org.app.f1.entities.Meeting;
import org.app.f1.entities.Session;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.MeetingRepo;
import org.app.f1.repositories.SessionRepo;
import org.app.f1.service.external.OpenF1Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.Year;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SessionService {

    private final SessionRepo sessionRepo;
    private final MeetingRepo meetingRepo;
    private final OpenF1Client openF1Client;
    private final DataImportService dataImportService;
    private final MeetingService meetingService;

    private final AtomicInteger maxSessionKey = new AtomicInteger(0);

    private static final long cooldown = 60_000;
    private final AtomicLong lastRefresh = new AtomicLong(0);

    @Value("${start.year}")
    private int startYear;

    @EventListener(ApplicationReadyEvent.class)
    public void init() {
        try {
            for (int year = startYear; year <= Year.now().getValue(); year++) {
                ensureSessionsLoadedForYear(year);
            }
        } catch (Exception e) {
            log.warn("Session catalog could not be fully loaded at startup", e);
        }
        maxSessionKey.set(sessionRepo.findMaxSessionKey().orElse(0));
    }

    public List<Session> findSessions(int meetingKey) {
        List<Session> sessions = sessionRepo.findAllByMeeting_MeetingKey(meetingKey);

        if (sessions.isEmpty()) {
            Meeting meeting = meetingService.findMeeting(meetingKey);

            sessions = openF1Client.getSessions(meeting);

            if (!sessions.isEmpty()) {
                dataImportService.saveAllSessions(sessions);
            } else {
                throw new ResourceNotFoundException("No sessions found for meeting: " + meeting.getName() + " (key: " + meetingKey + ")");
            }
        }
        return sessions;
    }

    @Cacheable(value = "sessions_responses", key = "#meetingKey", unless = "#result.isEmpty()")
    public List<SessionResponse> getSessionsResponse(int meetingKey) {
        return findSessions(meetingKey).stream().map(SessionResponse::fromEntity).toList();
    }

    public Session fetchSession(int sessionKey) {

        if (sessionKey > maxSessionKey.get()) {
            refreshCurrentYearWithCooldown();
            return sessionRepo.findBySessionKey(sessionKey)
                    .orElseThrow(() -> new ResourceNotFoundException("Session " + sessionKey + " not found"));
        }

        Optional<Session> sessionOptional = sessionRepo.findBySessionKey(sessionKey);
        if (sessionOptional.isEmpty()) {
            var sessionRequest = openF1Client.getSession(sessionKey);

            Meeting meeting = meetingService.findMeeting(sessionRequest.meetingKey());

            Session session = sessionRequest.buildEntity(meeting);
            sessionRepo.save(session);
            return session;
        }
        return sessionOptional.get();
    }

    private void refreshCurrentYearWithCooldown() {
        long now = System.currentTimeMillis();
        long last = lastRefresh.get();
        if (now - last < cooldown) return;
        if (!lastRefresh.compareAndSet(last, now)) return;
        ensureSessionsLoadedForYear(Year.now().getValue());
    }

    public List<Session> getRaceSessionsByYear(int year) {
        ensureSessionsLoadedForYear(year);
        return sessionRepo.findFinishedRacesByYear(year, Instant.now());
    }

    public List<Session> getSessionsByYear(int year) {
        ensureSessionsLoadedForYear(year);
        return sessionRepo.findSessionsByYear(year);
    }

    private void ensureSessionsLoadedForYear(int year) {
        meetingService.loadAllByYear(year);
        if (sessionRepo.countMeetingsWithoutSessions(year) == 0) {
            return;
        }

        Map<Integer, Meeting> meetingsByKey = meetingRepo.findAllByYear(year).stream()
                .collect(Collectors.toMap(Meeting::getMeetingKey, Function.identity()));

        List<Session> sessions = openF1Client.getSessionsByYear(year, meetingsByKey);
        if (sessions.isEmpty()) {
            throw new ResourceNotFoundException("No sessions found for year " + year);
        }
        dataImportService.saveAllSessions(sessions);
    }

    public int getLastSessionKeyByYear(int year) {

        int lastMeetingKey = 0;
        var meetings = meetingService.loadAllByYear(year);

        long minDuration = Long.MAX_VALUE;
        for (Meeting meeting : meetings) {
            if (meeting.getDateEnd().isAfter(Instant.now())) {
                continue;
            }

            long now =  System.currentTimeMillis();
            long meetingEnd = meeting.getDateEnd().toEpochMilli();

            long duration = now - meetingEnd;

            if (minDuration > duration) {
                minDuration = duration;
                lastMeetingKey = meeting.getMeetingKey();
            }
        }

        int finalLastMeetingKey = lastMeetingKey;
        Session last = findSessions(lastMeetingKey).stream().max(Comparator.comparing(Session::getDateEnd))
                .orElseThrow(() -> new RuntimeException("No session found for meeting key %d".formatted(finalLastMeetingKey)));

        return last.getSessionKey();
    }
}