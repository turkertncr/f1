package org.app.f1.controller;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.app.f1.dto.DriverLap;
import org.app.f1.dto.response.DeltaResponse;
import org.app.f1.dto.response.LapResponse;
import org.app.f1.dto.response.PaceResponse;
import org.app.f1.service.LapStatsService;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Validated
@RequestMapping("/api/v1/laps")
@RestController
@RequiredArgsConstructor
public class LapController {

    private final LapStatsService lapStatsService;

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    public List<LapResponse> getLaps(@Positive @RequestParam int sessionKey,
                                     @Positive @RequestParam @Max(100) int driverNumber) {
        return lapStatsService.getLapResponses(sessionKey, driverNumber);
    }

    @GetMapping("/{lapNumber}")
    @ResponseStatus(HttpStatus.OK)
    public LapResponse getLap(@Positive @RequestParam int sessionKey,
                              @Positive @RequestParam @Max(100) int driverNumber,
                              @Positive @PathVariable int lapNumber) {
        return lapStatsService.getLapAsResponse(sessionKey, driverNumber, lapNumber);
    }

    @GetMapping("/pace")
    @ResponseStatus(HttpStatus.OK)
    public List<PaceResponse> getPace(@Positive @RequestParam int sessionKey) {
        return lapStatsService.buildPaceResponse(sessionKey);
    }

    @GetMapping("/delta")
    @ResponseStatus(HttpStatus.OK)
    public DeltaResponse getDelta(@Positive @RequestParam int sessionKey,
                                  @RequestParam List<Integer> driverNumbers,
                                  @RequestParam List<Integer> lapNumbers
                                               ) {
        List<DriverLap> driverLaps = IntStream.range(0, driverNumbers.size())
                .mapToObj(i -> new DriverLap(driverNumbers.get(i), lapNumbers.get(i)))
                .collect(Collectors.toCollection(ArrayList::new));
        return lapStatsService.getDelta(sessionKey, driverLaps);
    }
}
