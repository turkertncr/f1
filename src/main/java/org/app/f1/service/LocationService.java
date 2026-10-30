package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import org.app.f1.dto.request.LocationRequest;
import org.app.f1.dto.response.LocationResponse;
import org.app.f1.entities.Lap;
import org.app.f1.entities.Location;
import org.app.f1.entities.Session;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.LocationRepo;
import org.app.f1.service.openf1.OpenF1Client;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LocationService {

    private final OpenF1Client openF1Client;
    private final LocationRepo locationRepo;
    private final LapService lapService;
    private final SessionService sessionService;
    private final DataImportService dataImportService;

    @Cacheable(value = "locations", key = "#sessionKey + ':' + #driverNumber + ':' + #lapNumber", unless = "#result.isEmpty()")
    public List<LocationResponse> loadLocations(int sessionKey, int driverNumber, int lapNumber) {
        var lap = lapService.getLap(sessionKey, driverNumber, lapNumber);
        Lap.TimeWindow window = lap.timeWindow().orElseThrow(() -> new ResourceNotFoundException(
                "Lap " + lapNumber + " of driver " + driverNumber + " has no start time or duration, "
                        + "so its location data cannot be located"));

        var locations = locationRepo.loadLocations(sessionKey, driverNumber, window.start(), window.end());
        if (window.isCoveredBy(locations.stream().map(Location::getDate).toList())) {
            return locations.stream().map(LocationResponse::fromEntity).toList();
        }

        Session session = sessionService.fetchSession(sessionKey);
        List<LocationRequest> requests = openF1Client.getLocations(sessionKey, driverNumber, window.start(), window.end());

        if (requests.isEmpty()) {
            throw new ResourceNotFoundException("No location data found for driver " + driverNumber + " on lap " + lapNumber);
        }

        List<Location> fetched = requests.stream().map(r -> r.buildEntity(session)).toList();
        dataImportService.saveAllLocations(fetched);
        return fetched.stream().map(LocationResponse::fromEntity).toList();
    }
}
