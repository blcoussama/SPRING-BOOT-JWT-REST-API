package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.CreateTimeSlotRequest;
import com.cabinet.medical.dto.request.UpdateTimeSlotRequest;
import com.cabinet.medical.dto.response.TimeSlotResponse;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.TimeSlot;
import com.cabinet.medical.exception.BadRequestException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.exception.TimeSlotConflictException;
import com.cabinet.medical.repository.TimeSlotRepository;
import com.cabinet.medical.security.AuthenticatedUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Créneaux hebdomadaires (jour + plage horaire) pendant lesquels un médecin consulte.
 */
@Service
@Transactional(readOnly = true)
public class TimeSlotService {

    private final TimeSlotRepository timeSlotRepository;
    private final DoctorService doctorService;

    public TimeSlotService(TimeSlotRepository timeSlotRepository, DoctorService doctorService) {
        this.timeSlotRepository = timeSlotRepository;
        this.doctorService = doctorService;
    }

    public List<TimeSlotResponse> getTimeSlotsByDoctor(Long doctorId) {
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        return timeSlotRepository.findByDoctor(doctor).stream()
                .sorted(Comparator.comparing(TimeSlot::getDayOfWeek).thenComparing(TimeSlot::getStartTime))
                .map(TimeSlotResponse::from)
                .toList();
    }

    @Transactional
    public TimeSlotResponse createTimeSlot(CreateTimeSlotRequest request, AuthenticatedUser user) {
        Long doctorId = user.isDoctor() ? user.doctorId() : request.getDoctorId();
        if (doctorId == null) {
            throw new BadRequestException("doctorId est obligatoire pour un administrateur");
        }
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        checkRange(request.getStartTime(), request.getEndTime());
        checkNoOverlap(doctor, request.getDayOfWeek(), request.getStartTime(), request.getEndTime(), null);

        TimeSlot timeSlot = new TimeSlot();
        timeSlot.setDoctor(doctor);
        timeSlot.setDayOfWeek(request.getDayOfWeek());
        timeSlot.setStartTime(request.getStartTime());
        timeSlot.setEndTime(request.getEndTime());
        return TimeSlotResponse.from(timeSlotRepository.save(timeSlot));
    }

    @Transactional
    public TimeSlotResponse updateTimeSlot(Long timeSlotId, UpdateTimeSlotRequest request, AuthenticatedUser user) {
        TimeSlot timeSlot = findOwnedTimeSlot(timeSlotId, user);
        checkRange(request.getStartTime(), request.getEndTime());
        checkNoOverlap(timeSlot.getDoctor(), request.getDayOfWeek(), request.getStartTime(), request.getEndTime(),
                timeSlotId);

        timeSlot.setDayOfWeek(request.getDayOfWeek());
        timeSlot.setStartTime(request.getStartTime());
        timeSlot.setEndTime(request.getEndTime());
        return TimeSlotResponse.from(timeSlot);
    }

    @Transactional
    public void deleteTimeSlot(Long timeSlotId, AuthenticatedUser user) {
        timeSlotRepository.delete(findOwnedTimeSlot(timeSlotId, user));
    }

    /** Heures de début possibles (pas de 30 min) dans les créneaux du médecin pour ce jour. */
    public List<LocalTime> getAvailableTimesForDate(Long doctorId, LocalDate date) {
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        List<LocalTime> times = new ArrayList<>();
        for (TimeSlot slot : timeSlotRepository.findByDoctorAndDayOfWeek(doctor, date.getDayOfWeek())) {
            for (LocalTime t = slot.getStartTime(); t.isBefore(slot.getEndTime()); t = t.plusMinutes(30)) {
                times.add(t);
            }
        }
        times.sort(null);
        return times;
    }

    /** Charge le créneau et vérifie qu'il appartient au médecin connecté (l'admin gère tout). */
    private TimeSlot findOwnedTimeSlot(Long timeSlotId, AuthenticatedUser user) {
        TimeSlot timeSlot = timeSlotRepository.findById(timeSlotId)
                .orElseThrow(() -> new ResourceNotFoundException("Créneau introuvable"));
        if (!user.isAdmin() && !(user.isDoctor() && timeSlot.getDoctor().getId().equals(user.doctorId()))) {
            throw new AccessDeniedException("Ce créneau ne vous appartient pas");
        }
        return timeSlot;
    }

    private static void checkRange(LocalTime start, LocalTime end) {
        if (!start.isBefore(end)) {
            throw new BadRequestException("L'heure de début doit précéder l'heure de fin");
        }
    }

    private void checkNoOverlap(Doctor doctor, DayOfWeek day, LocalTime start, LocalTime end, Long excludeId) {
        if (!timeSlotRepository.findOverlappingTimeSlots(doctor, day, start, end, excludeId).isEmpty()) {
            throw new TimeSlotConflictException("Ce créneau chevauche un créneau existant");
        }
    }
}
