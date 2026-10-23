package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.CreateTimeSlotRequest;
import com.cabinet.medical.dto.request.UpdateTimeSlotRequest;
import com.cabinet.medical.dto.response.TimeSlotResponse;
import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.TimeSlot;
import com.cabinet.medical.exception.BadRequestException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.exception.TimeSlotConflictException;
import com.cabinet.medical.repository.AppointmentRepository;
import com.cabinet.medical.repository.TimeSlotRepository;
import com.cabinet.medical.security.AuthenticatedUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Créneaux hebdomadaires des médecins et grille des heures réservables.
 *
 * <p>Une plage (ex. lundi 09:00-12:00) est découpée en rendez-vous de durée fixe
 * ({@code app.appointment.duration}, 30 min par défaut) à partir de son heure de début :
 * 09:00, 09:30, ... jusqu'à 11:30, chaque rendez-vous devant se terminer dans la plage.</p>
 */
@Service
@Transactional(readOnly = true)
public class TimeSlotService {

    private final TimeSlotRepository timeSlotRepository;
    private final AppointmentRepository appointmentRepository;
    private final DoctorService doctorService;
    private final Duration appointmentDuration;
    private final Clock clock;

    public TimeSlotService(TimeSlotRepository timeSlotRepository, AppointmentRepository appointmentRepository,
            DoctorService doctorService, @Value("${app.appointment.duration:30m}") Duration appointmentDuration,
            Clock clock) {
        this.timeSlotRepository = timeSlotRepository;
        this.appointmentRepository = appointmentRepository;
        this.doctorService = doctorService;
        this.appointmentDuration = appointmentDuration;
        this.clock = clock;
        if (appointmentDuration.toMinutes() < 5 || appointmentDuration.toMinutes() > 240) {
            throw new IllegalStateException("app.appointment.duration doit être comprise entre 5 et 240 minutes");
        }
    }

    public List<TimeSlotResponse> getTimeSlotsByDoctor(Long doctorId) {
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        return timeSlotRepository.findByDoctor(doctor).stream()
                .sorted(Comparator.comparing(TimeSlot::getDayOfWeek).thenComparing(TimeSlot::getStartTime))
                .map(TimeSlotResponse::from)
                .toList();
    }

    /**
     * Heures encore réservables : heures de la grille, moins celles déjà prises par un
     * rendez-vous non annulé, moins celles déjà passées. Vide pour une date passée.
     */
    public List<LocalTime> getAvailableTimesForDate(Long doctorId, LocalDate date) {
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        LocalDateTime now = LocalDateTime.now(clock);
        if (date.isBefore(now.toLocalDate())) {
            return List.of();
        }
        Set<LocalTime> taken = appointmentRepository
                .findActiveByDoctorBetween(doctor, date.atStartOfDay(), date.plusDays(1).atStartOfDay()).stream()
                .map(appointment -> appointment.getDateTime().toLocalTime())
                .collect(Collectors.toSet());

        return timeSlotRepository.findByDoctorAndDayOfWeek(doctor, date.getDayOfWeek()).stream()
                .flatMap(slot -> gridTimes(slot).stream())
                .filter(time -> !taken.contains(time))
                .filter(time -> date.atTime(time).isAfter(now))
                .distinct()
                .sorted()
                .toList();
    }

    /** Vrai si {@code dateTime} correspond à une heure de la grille d'un créneau du médecin. */
    public boolean isOnGrid(Doctor doctor, LocalDateTime dateTime) {
        LocalTime time = dateTime.toLocalTime();
        return timeSlotRepository.findByDoctorAndDayOfWeek(doctor, dateTime.getDayOfWeek()).stream()
                .anyMatch(slot -> fitsGrid(slot.getStartTime(), slot.getEndTime(), time));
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

    /** Refusé (409) si un rendez-vous à venir de ce créneau ne rentre plus dans la nouvelle plage. */
    @Transactional
    public TimeSlotResponse updateTimeSlot(Long timeSlotId, UpdateTimeSlotRequest request, AuthenticatedUser user) {
        TimeSlot timeSlot = findOwnedTimeSlot(timeSlotId, user);
        checkRange(request.getStartTime(), request.getEndTime());
        checkNoOverlap(timeSlot.getDoctor(), request.getDayOfWeek(), request.getStartTime(), request.getEndTime(),
                timeSlotId);

        boolean orphansAppointments = upcomingAppointmentsIn(timeSlot).stream()
                .anyMatch(appointment -> appointment.getDateTime().getDayOfWeek() != request.getDayOfWeek()
                        || !fitsGrid(request.getStartTime(), request.getEndTime(),
                                appointment.getDateTime().toLocalTime()));
        if (orphansAppointments) {
            throw new TimeSlotConflictException(
                    "Des rendez-vous à venir sont pris sur ce créneau : annulez-les avant de le modifier");
        }
        timeSlot.setDayOfWeek(request.getDayOfWeek());
        timeSlot.setStartTime(request.getStartTime());
        timeSlot.setEndTime(request.getEndTime());
        return TimeSlotResponse.from(timeSlot);
    }

    /** Refusé (409) tant que des rendez-vous à venir sont pris sur ce créneau. */
    @Transactional
    public void deleteTimeSlot(Long timeSlotId, AuthenticatedUser user) {
        TimeSlot timeSlot = findOwnedTimeSlot(timeSlotId, user);
        if (!upcomingAppointmentsIn(timeSlot).isEmpty()) {
            throw new TimeSlotConflictException(
                    "Des rendez-vous à venir sont pris sur ce créneau : annulez-les avant de le supprimer");
        }
        timeSlotRepository.delete(timeSlot);
    }

    /** Heures de début de la grille d'une plage (calcul en secondes : pas de passage de minuit). */
    List<LocalTime> gridTimes(TimeSlot slot) {
        long step = appointmentDuration.toSeconds();
        long end = slot.getEndTime().toSecondOfDay();
        List<LocalTime> times = new ArrayList<>();
        for (long t = slot.getStartTime().toSecondOfDay(); t + step <= end; t += step) {
            times.add(LocalTime.ofSecondOfDay(t));
        }
        return times;
    }

    private boolean fitsGrid(LocalTime start, LocalTime end, LocalTime time) {
        long step = appointmentDuration.toSeconds();
        long s = start.toSecondOfDay();
        long t = time.toSecondOfDay();
        return time.getNano() == 0 && t >= s && t + step <= end.toSecondOfDay() && (t - s) % step == 0;
    }

    private List<Appointment> upcomingAppointmentsIn(TimeSlot slot) {
        return appointmentRepository.findUpcomingActiveByDoctor(slot.getDoctor(), LocalDateTime.now(clock)).stream()
                .filter(appointment -> appointment.getDateTime().getDayOfWeek() == slot.getDayOfWeek())
                .filter(appointment -> {
                    LocalTime time = appointment.getDateTime().toLocalTime();
                    return !time.isBefore(slot.getStartTime()) && time.isBefore(slot.getEndTime());
                })
                .toList();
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

    private void checkRange(LocalTime start, LocalTime end) {
        if (start.getSecond() != 0 || start.getNano() != 0 || end.getSecond() != 0 || end.getNano() != 0) {
            throw new BadRequestException("Les heures d'un créneau s'expriment en heures et minutes");
        }
        if (!start.isBefore(end)) {
            throw new BadRequestException("L'heure de début doit précéder l'heure de fin");
        }
        if (Duration.between(start, end).compareTo(appointmentDuration) < 0) {
            throw new BadRequestException(
                    "Un créneau doit durer au moins " + appointmentDuration.toMinutes() + " minutes");
        }
    }

    private void checkNoOverlap(Doctor doctor, DayOfWeek day, LocalTime start, LocalTime end, Long excludeId) {
        if (!timeSlotRepository.findOverlappingTimeSlots(doctor, day, start, end, excludeId).isEmpty()) {
            throw new TimeSlotConflictException("Ce créneau chevauche un créneau existant");
        }
    }
}
