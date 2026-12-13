package org.app.f1.repositories;

import org.app.f1.entities.Session;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SessionRepo extends JpaRepository<Session, Long> {

    @Query("SELECT s FROM Session s JOIN FETCH s.meeting WHERE s.meeting.meetingKey = :meetingKey")
    List<Session> findAllByMeeting_MeetingKey(@Param("meetingKey") int meetingKey);

    @EntityGraph(attributePaths = {"meeting"})
    Optional<Session> findBySessionKey(int sessionKey);

    Optional<Session> findFirstByMeeting_YearAndCancelledFalseAndDateEndLessThanEqualOrderByDateEndDesc(int year, Instant now);

    List<Session> findAllByMeeting_Year(int meetingYear);

    @Query("""
            SELECT COUNT(m) FROM Meeting m
            WHERE m.year = :year
              AND NOT EXISTS (SELECT 1 FROM Session s WHERE s.meeting = m)""")
    long countMeetingsWithoutSessions(@Param("year") int year);

    @Query("""
            SELECT s FROM Session s JOIN FETCH s.meeting m
            WHERE m.year = :year
              AND s.type = org.app.f1.entities.SessionType.Race
              AND s.sessionName = 'Race'
              AND s.dateEnd < :now
              AND s.cancelled = false
            ORDER BY s.dateStart""")
    List<Session> findFinishedRacesByYear(@Param("year") int year, @Param("now") Instant now);

    @Query("""
            SELECT s FROM Session s JOIN FETCH s.meeting m
            WHERE m.year = :year
              AND s.cancelled = false
            ORDER BY s.dateStart""")
    List<Session> findSessionsByYear(@Param("year") int year);

    @Transactional
    @Modifying
    @Query("UPDATE Session s SET s.lapsLoadedAt = :loadedAt WHERE s.sessionKey = :sessionKey")
    void markLapsLoaded(@Param("sessionKey") int sessionKey, @Param("loadedAt") Instant loadedAt);

    default Optional<Session> findLastSessionKeyByYear(int year) {
        return findFirstByMeeting_YearAndCancelledFalseAndDateEndLessThanEqualOrderByDateEndDesc(year, Instant.now());
    }

    @Query("""
        select max(s.sessionKey) from Session s
""")
    Optional<Integer> findMaxSessionKey();
}
