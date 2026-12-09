package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import org.app.f1.entities.Circuit;
import org.app.f1.entities.Meeting;
import org.app.f1.entities.Session;
import org.app.f1.repositories.CircuitRepo;
import org.app.f1.service.external.MultiviewerClient;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CircuitService {

    private final CircuitRepo circuitRepo;
    private final SessionService sessionService;
    private final MultiviewerClient multiviewerClient;

    public Circuit getCircuitForSession(int sessionKey) {
        Session s = sessionService.fetchSession(sessionKey);
        Meeting m = s.getMeeting();

        var c = circuitRepo.getCircuitByCircuitKey_AndYear(m.getCircuitKey(), m.getYear());
        return c.orElseGet(() -> multiviewerClient
                .getCircuit(m.getCircuitKey(), m.getYear()).buildEntity(m.getYear()));
    }
}
