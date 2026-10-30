package org.app.f1.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.app.f1.dto.DriverLap;

import java.util.List;

public record DeltaResponse(

        @JsonProperty("session_key")
        int sessionKey,

        @JsonProperty("reference")
        DriverLap reference,

        @JsonProperty("step_meters")
        int stepMeters,

        @JsonProperty("comparisons")
        List<Comparison> comparisons
) {
    public record Comparison(

            @JsonProperty("driver_number")
            int driverNumber,

            @JsonProperty("lap_number")
            int lapNumber,

            @JsonProperty("deltas")
            List<Double> deltas
    ) {}
}
