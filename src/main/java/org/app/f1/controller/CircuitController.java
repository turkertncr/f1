package org.app.f1.controller;

import lombok.RequiredArgsConstructor;
import org.app.f1.entities.Circuit;
import org.app.f1.service.CircuitService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/circuits")
public class CircuitController {

    private final CircuitService circuitService;

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    public Circuit getCircuit(@RequestParam int sessionKey) {
        return circuitService.getCircuitForSession(sessionKey);
    }

}
