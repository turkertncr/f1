package org.app.f1.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.EntityMapper;
import org.app.f1.entities.Result;

import java.util.List;

@Slf4j
public record ResultRequest(
        @JsonProperty("dnf") Boolean dnf,
        @JsonProperty("dns") Boolean dns,
        @JsonProperty("dsq") Boolean dsq,
        @JsonProperty("driver_number") Integer driverNumber,

        @JsonProperty("duration")
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
        List<Double> duration,

        @JsonProperty("gap_to_leader")
        @JsonFormat(with = JsonFormat.Feature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
        List<String> gapToLeader,

        @JsonProperty("number_of_laps")
        @JsonAlias("laps")
        Double laps,

        @JsonProperty("meeting_key") Integer meetingKey,
        @JsonProperty("position") String position,
        @JsonProperty("session_key") Integer sessionKey
) implements EntityMapper<Result> {

    @Override
    public Result buildEntity() {

        Integer pos = null;
        boolean isDnf = Boolean.TRUE.equals(dnf);
        boolean isDns = Boolean.TRUE.equals(dns);
        boolean isDsq = Boolean.TRUE.equals(dsq);

        if (position != null && !position.isBlank()) {
            String p = position.trim().toUpperCase();
            if (p.matches("\\d+")) {
                pos = Integer.parseInt(p);
            } else {
                switch (p) {
                    case "RT", "RET", "DNF", "NC" -> isDnf = true;
                    case "DNS" -> isDns = true;
                    case "DQ", "DSQ", "EX" -> isDsq = true;
                    default -> log.warn("Unknown position code '{}' (session={}, driver={})", position, sessionKey, driverNumber);
                }
            }
        }

        return Result.builder()
                .dnf(isDnf)
                .dns(isDns)
                .dsq(isDsq)
                .driverNumber(driverNumber)
                .duration(duration)
                .gapToLeader(gapToLeader)
                .laps(laps)
                .meetingKey(meetingKey)
                .position(pos)
                .sessionKey(sessionKey)
                .build();
    }
}
