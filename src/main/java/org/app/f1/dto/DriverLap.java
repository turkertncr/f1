package org.app.f1.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DriverLap(

        @JsonProperty("driver_number")
        int driverNumber,

        @JsonProperty("lap_number")
        int lapNumber
) {
        @Override
        public String toString() {
                return "driverNumber=%d lapNumber=%d".formatted(driverNumber, lapNumber);
        }
}
