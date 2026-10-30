package org.app.f1.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.app.f1.entities.Meeting;
import org.app.f1.entities.Session;

import java.util.List;

public record ProgressionResponse(
        @JsonProperty("round")
        int round,

        @JsonProperty("meeting_name")
        String meetingName,

        @JsonProperty("country_code")
        String countryCode,

        @JsonProperty("session_key")
        Integer sessionKey,

        @JsonProperty("standings")
        List<DriverStandingsResponse> standings
) {
    public static ProgressionResponse fromEntity(int round, Session session, List<DriverStandingsResponse> standings) {
        Meeting meeting = session.getMeeting();
        return new ProgressionResponse(
                round,
                meeting.getName(),
                meeting.getCountryCode(),
                session.getSessionKey(),
                standings);
    }
}
