package org.app.f1.repositories;

import org.app.f1.entities.Circuit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CircuitRepo extends JpaRepository<Circuit, Long> {

    Optional<Circuit> getCircuitByCircuitKey_AndYear(int circuitKey, int year);
}
