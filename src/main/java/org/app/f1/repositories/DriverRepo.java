package org.app.f1.repositories;

import jakarta.transaction.Transactional;
import org.app.f1.entities.Driver;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;

public interface DriverRepo extends JpaRepository<Driver, Long> {

    Optional<Driver> findByNormalizedName(String normalizedName);

    @Query("SELECT d FROM Session s JOIN s.drivers d WHERE s.sessionKey = :sessionKey")
    Set<Driver> findAllBySessionKey(@Param("sessionKey") int sessionKey);

    @Transactional
    @Query(value = """
            insert into drivers (country_code, broadcast_name, headshot_url, first_name, last_name, full_name, normalized_name)
            values (
                :#{#driver.countryCode}, 
                :#{#driver.broadcastName}, 
                :#{#driver.headshotUrl}, 
                :#{#driver.firstName}, 
                :#{#driver.lastName}, 
                :#{#driver.fullName}, 
                :#{#driver.normalizedName}
            )
            on conflict (normalized_name) do update 
                set normalized_name = EXCLUDED.normalized_name
            returning *
            """, nativeQuery = true)
    Driver upsertDriver(@Param("driver") Driver driver);
}
