package com.cabinet.medical.controller;

import com.cabinet.medical.dto.request.CreateTimeSlotRequest;
import com.cabinet.medical.dto.request.UpdateTimeSlotRequest;
import com.cabinet.medical.dto.response.TimeSlotResponse;
import com.cabinet.medical.security.AuthenticatedUser;
import com.cabinet.medical.service.TimeSlotService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Créneaux hebdomadaires des médecins. Consultation : tout utilisateur connecté.
 * Gestion : le médecin pour ses propres créneaux, l'administrateur pour tous.
 */
@RestController
@RequestMapping("/api/timeslots")
public class TimeSlotController {

    private final TimeSlotService timeSlotService;

    public TimeSlotController(TimeSlotService timeSlotService) {
        this.timeSlotService = timeSlotService;
    }

    @GetMapping("/doctor/{doctorId}")
    @PreAuthorize("isAuthenticated()")
    public List<TimeSlotResponse> getByDoctor(@PathVariable("doctorId") Long doctorId) {
        return timeSlotService.getTimeSlotsByDoctor(doctorId);
    }

    /** Heures encore réservables pour un médecin à une date donnée. */
    @GetMapping("/available")
    @PreAuthorize("isAuthenticated()")
    public List<LocalTime> getAvailableTimes(@RequestParam("doctorId") Long doctorId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return timeSlotService.getAvailableTimesForDate(doctorId, date);
    }

    /** Pour un médecin, le créneau est toujours créé à son nom ({@code doctorId} du corps ignoré). */
    @PostMapping
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<TimeSlotResponse> create(@Valid @RequestBody CreateTimeSlotRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(timeSlotService.createTimeSlot(request, user));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public TimeSlotResponse update(@PathVariable("id") Long timeSlotId,
            @Valid @RequestBody UpdateTimeSlotRequest request, @AuthenticationPrincipal AuthenticatedUser user) {
        return timeSlotService.updateTimeSlot(timeSlotId, request, user);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable("id") Long timeSlotId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        timeSlotService.deleteTimeSlot(timeSlotId, user);
        return ResponseEntity.noContent().build();
    }
}
