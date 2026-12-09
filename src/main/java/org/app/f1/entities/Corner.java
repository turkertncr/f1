package org.app.f1.entities;


public record Corner(
        Double angle,
        Double length,
        Integer number,
        TrackPosition trackPosition
) {
    public record TrackPosition(Double x, Double y) {}
}
