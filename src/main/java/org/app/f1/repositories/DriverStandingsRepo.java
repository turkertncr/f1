package org.app.f1.repositories;

import org.app.f1.entities.DriverStandings;

import java.util.List;

public interface DriverStandingsRepo extends StandingsRepo<DriverStandings> {

    List<DriverStandings> findBySessionKeyBetween(int minKey, int maxKey);
}
