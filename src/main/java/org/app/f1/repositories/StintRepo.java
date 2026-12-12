package org.app.f1.repositories;

import org.app.f1.entities.Stint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StintRepo extends JpaRepository<Stint, Long> {

    Optional<List<Stint>> findBySessionSessionKeyAndDriverNumberOrderByStintNumberAsc(int sessionKey, int driverNumber);

    @Query("""
        select s from Stint s
        where s.session.sessionKey = :sessionKey
""")
    List<Stint> findAllBySessionKey(@Param("sessionKey") int sessionKey);

}
