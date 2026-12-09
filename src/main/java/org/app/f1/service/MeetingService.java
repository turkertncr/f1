package org.app.f1.service;

import lombok.RequiredArgsConstructor;
import org.app.f1.dto.response.MeetingResponse;
import org.app.f1.entities.Meeting;
import org.app.f1.exception.ResourceNotFoundException;
import org.app.f1.repositories.MeetingRepo;
import org.app.f1.service.external.OpenF1Client;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MeetingService {

    private final MeetingRepo meetingRepo;
    private final OpenF1Client openF1Client;
    private final DataImportService dataImportService;

    public List<Meeting> loadAllByYear(int year) {
        List<Meeting> meetings = meetingRepo.findAllByYear(year);
        if (meetings.isEmpty()) {
            meetings = openF1Client.getMeetings(year);
            if (!meetings.isEmpty()) {
                dataImportService.saveAllMeetings(meetings);
            } else {
                throw new ResourceNotFoundException("No meetings found for year " + year);
            }
        }
        return meetings;
    }

    public Meeting findMeeting(int meetingKey) {
        return meetingRepo.findByMeetingKey(meetingKey).orElseGet(() -> {
            // Load the whole year, not just this meeting: loadAllByYear treats any
            // stored meeting as "year already loaded", so saving one would hide the rest.
            int year = openF1Client.getMeeting(meetingKey).year();
            loadAllByYear(year);
            return meetingRepo.findByMeetingKey(meetingKey)
                    .orElseThrow(() -> new ResourceNotFoundException("Meeting not found with key: " + meetingKey));
        });
    }

    @Cacheable(value = "meeting_responses", key = "#year", unless = "#result.isEmpty()")
    public List<MeetingResponse> getMeetingResponse(int year) {
        return loadAllByYear(year).stream().map(MeetingResponse::fromEntity).toList();
    }
}
