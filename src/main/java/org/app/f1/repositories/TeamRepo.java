package org.app.f1.repositories;

import org.app.f1.entities.Team;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public interface TeamRepo extends JpaRepository<Team, Long> {

    Optional<Team> findByName(String name);

    default Map<String, Team> getTeamMap() {
        return findAll().stream().collect(Collectors.toMap(Team::getName, t -> t));
    }


    @Transactional
    @Query(value = """
            insert into team (name, team_color)
            values (
                :#{#team.name},
                :#{#team.teamColor}
            )
            on conflict (name) do update
                set name = excluded.name
            returning *
""", nativeQuery = true)
    Team upsertTeam(@Param("team") Team team);
}
