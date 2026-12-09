package org.app.f1.dto.request;

import org.app.f1.entities.Circuit;
import org.app.f1.entities.Corner;

import java.util.List;

public record CircuitRequest(
        Integer circuitKey,
        String circuitName,
        Integer year,
        double rotation,
        double[] x,
        double[] y,
        List<Corner> corners
) {

    public Circuit buildEntity(int requestedYear) {
        return Circuit.builder()
                .circuitKey(circuitKey)
                .year(requestedYear)
                .rotation(rotation)
                .x(x)
                .y(y)
                .corners(corners == null ? List.of() : corners)
                .build();
    }
}
