package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.CancelAppointmentRequest;
import com.cabinet.medical.dto.request.CreateAppointmentRequest;
import com.cabinet.medical.dto.response.AppointmentResponse;
import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.Patient;
import com.cabinet.medical.exception.AppointmentConflictException;
import com.cabinet.medical.exception.BadRequestException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.repository.AppointmentRepository;
import com.cabinet.medical.repository.PatientRepository;
import com.cabinet.medical.security.AuthenticatedUser;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Règles des rendez-vous et contrôle d'accès : un patient ne voit et ne gère que ses
 * rendez-vous, un médecin que ceux qui lui sont adressés, l'administrateur tous.
 */
@Service
@Transactional(readOnly = true)
public class AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final PatientRepository patientRepository;
    private final DoctorService doctorService;
    private final TimeSlotService timeSlotService;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointmentRepository, PatientRepository patientRepository,
            DoctorService doctorService, TimeSlotService timeSlotService, Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
        this.doctorService = doctorService;
        this.timeSlotService = timeSlotService;
        this.clock = clock;
    }

    public List<AppointmentResponse> getAll() {
        return toResponses(appointmentRepository.findAllWithParticipants(Sort.by(Sort.Direction.DESC, "dateTime")));
    }

    public List<AppointmentResponse> getMine(AuthenticatedUser user) {
        if (user.isPatient()) {
            return getByPatient(user.patientId(), user);
        }
        if (user.isDoctor()) {
            return getByDoctor(user.doctorId(), user);
        }
        throw new AccessDeniedException("Réservé aux patients et aux médecins");
    }

    public List<AppointmentResponse> getByPatient(Long patientId, AuthenticatedUser user) {
        boolean allowed = user.isAdmin() || (user.isPatient() && patientId.equals(user.patientId()));
        if (!allowed) {
            throw new AccessDeniedException("Ces rendez-vous ne vous appartiennent pas");
        }
        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException("Patient introuvable"));
        return toResponses(appointmentRepository.findByPatientOrderByDateTimeDesc(patient));
    }

    public List<AppointmentResponse> getByDoctor(Long doctorId, AuthenticatedUser user) {
        boolean allowed = user.isAdmin() || (user.isDoctor() && doctorId.equals(user.doctorId()));
        if (!allowed) {
            throw new AccessDeniedException("Ces rendez-vous ne vous appartiennent pas");
        }
        Doctor doctor = doctorService.getDoctorEntityById(doctorId);
        return toResponses(appointmentRepository.findByDoctorOrderByDateTimeDesc(doctor));
    }

    public AppointmentResponse getById(Long appointmentId, AuthenticatedUser user) {
        Appointment appointment = findAppointment(appointmentId);
        checkParticipant(appointment, user);
        return AppointmentResponse.from(appointment);
    }

    /**
     * Réservation par le patient connecté. L'heure doit être future, tomber sur la grille
     * d'un créneau du médecin et être libre (pour le médecin comme pour le patient).
     * Deux réservations simultanées de la même heure sont départagées par l'index unique
     * partiel en base : la seconde reçoit 409.
     */
    @Transactional
    public AppointmentResponse create(CreateAppointmentRequest request, AuthenticatedUser user) {
        Patient patient = patientRepository.findById(user.patientId())
                .orElseThrow(() -> new ResourceNotFoundException("Profil patient introuvable"));
        Doctor doctor = doctorService.getDoctorEntityById(request.getDoctorId());
        LocalDateTime dateTime = request.getDateTime();

        if (!dateTime.isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("La date du rendez-vous doit être dans le futur");
        }
        if (!timeSlotService.isOnGrid(doctor, dateTime)) {
            throw new BadRequestException("Cette heure ne correspond à aucun créneau de consultation du médecin");
        }
        if (appointmentRepository.existsActiveForDoctorAt(doctor, dateTime)) {
            throw new AppointmentConflictException("Cette heure est déjà réservée");
        }
        if (appointmentRepository.existsActiveForPatientAt(patient, dateTime)) {
            throw new AppointmentConflictException("Vous avez déjà un rendez-vous à cette heure");
        }

        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setDateTime(dateTime);
        appointment.setReason(request.getReason() == null || request.getReason().isBlank()
                ? null : request.getReason().trim());
        appointment.setStatus(Appointment.AppointmentStatus.PENDING);
        return AppointmentResponse.from(appointmentRepository.saveAndFlush(appointment));
    }

    @Transactional
    public AppointmentResponse confirm(Long appointmentId, AuthenticatedUser user) {
        Appointment appointment = findAppointment(appointmentId);
        boolean allowed = user.isAdmin()
                || (user.isDoctor() && appointment.getDoctor().getId().equals(user.doctorId()));
        if (!allowed) {
            throw new AccessDeniedException("Seul le médecin concerné peut confirmer ce rendez-vous");
        }
        if (appointment.getStatus() != Appointment.AppointmentStatus.PENDING) {
            throw new AppointmentConflictException("Seuls les rendez-vous en attente peuvent être confirmés");
        }
        if (!appointment.getDateTime().isAfter(LocalDateTime.now(clock))) {
            throw new AppointmentConflictException("Un rendez-vous passé ne peut plus être confirmé");
        }
        appointment.setStatus(Appointment.AppointmentStatus.CONFIRMED);
        return AppointmentResponse.from(appointmentRepository.saveAndFlush(appointment));
    }

    /**
     * Annulation par un participant ou l'administrateur. Refusée (409) si le rendez-vous
     * est déjà annulé ou déjà passé. L'heure libérée redevient réservable.
     */
    @Transactional
    public AppointmentResponse cancel(Long appointmentId, CancelAppointmentRequest request,
            AuthenticatedUser user) {
        Appointment appointment = findAppointment(appointmentId);
        checkParticipant(appointment, user);
        if (appointment.isCancelled()) {
            throw new AppointmentConflictException("Ce rendez-vous est déjà annulé");
        }
        if (!appointment.getDateTime().isAfter(LocalDateTime.now(clock))) {
            throw new AppointmentConflictException("Un rendez-vous passé ne peut pas être annulé");
        }
        String reason = request != null ? request.getCancellationReason() : null;
        appointment.setStatus(Appointment.AppointmentStatus.CANCELLED);
        appointment.setCancelledBy(cancelledByFor(user));
        appointment.setCancellationReason(reason == null || reason.isBlank() ? null : reason.trim());
        return AppointmentResponse.from(appointmentRepository.saveAndFlush(appointment));
    }

    /** Le rôle de l'utilisateur connecté détermine qui a annulé : le client ne le choisit plus. */
    private static Appointment.CancelledBy cancelledByFor(AuthenticatedUser user) {
        return switch (user.role()) {
            case PATIENT -> Appointment.CancelledBy.PATIENT;
            case DOCTOR -> Appointment.CancelledBy.DOCTOR;
            case ADMIN -> Appointment.CancelledBy.ADMIN;
        };
    }

    /** Autorise le patient du rendez-vous, son médecin et l'administrateur. */
    private static void checkParticipant(Appointment appointment, AuthenticatedUser user) {
        boolean allowed = user.isAdmin()
                || (user.isPatient() && appointment.getPatient().getId().equals(user.patientId()))
                || (user.isDoctor() && appointment.getDoctor().getId().equals(user.doctorId()));
        if (!allowed) {
            throw new AccessDeniedException("Ce rendez-vous ne vous concerne pas");
        }
    }

    private Appointment findAppointment(Long appointmentId) {
        return appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Rendez-vous introuvable"));
    }

    private static List<AppointmentResponse> toResponses(List<Appointment> appointments) {
        return appointments.stream().map(AppointmentResponse::from).toList();
    }
}
