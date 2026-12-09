package org.app.f1.service.external;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.app.f1.dto.request.CircuitRequest;
import org.app.f1.exception.ResourceNotFoundException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Slf4j
@RequiredArgsConstructor
public class MultiviewerClient {

    @Qualifier("multiViewerRestClient")
    private final RestClient restClient;

    public CircuitRequest getCircuit(int circuitKey, int year) {
        return restClient.get()
                .uri("/circuits/{key}/{year}", circuitKey, year)
                .retrieve()
                .body(CircuitRequest.class);
    }

    private CircuitRequest getCircuitFallback(int circuitKey, int year, Throwable t) {
        log.error("Fallback for getCircuit({}, {}): {}", circuitKey, year, t.getMessage());
        throw new ResourceNotFoundException("Circuit not found: " + circuitKey + "/" + year);
    }
}
