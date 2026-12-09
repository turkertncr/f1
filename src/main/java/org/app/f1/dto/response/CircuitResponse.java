package org.app.f1.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.app.f1.entities.Circuit;
import org.app.f1.entities.Corner;

import java.util.List;

public record CircuitResponse(
        @JsonProperty("circuit_key") int circuitKey,
        int year,
        double rotation,
        double[] x,
        double[] y,
        List<Corner> corners
) {
    public static CircuitResponse fromEntity(Circuit c) {
        return new CircuitResponse(c.getCircuitKey(), c.getYear(), c.getRotation(),
                c.getX(), c.getY(), c.getCorners());
    }
}
