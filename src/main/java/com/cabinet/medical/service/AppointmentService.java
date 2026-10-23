package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.CancelAppointmentRequest;
import com.cabinet.medical.dto.request.CreateAppointmentRequest;
import com.cabinet.medical.dto.response.AppointmentResponse;
import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.Patient;
import com.cabinet.medical.exception.AppointmentConflictException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.repository.AppointmentRepository;
import com.cabinet.medical.repository.PatientRepository;
import com.cabinet.medical.security.AuthenticatedUser;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public AppointmentService(AppointmentRepository appointmentRepository, PatientRepository patientRepository,
            DoctorService doctorService) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
        this.doctorService = doctorService;
    }

    public List<AppointmentResponse> getAll() {
        return toResponses(appointmentRepository.findAll(Sort.by(Sort.Direction.DESC, "dateTime")));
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

    @Transactional
    public AppointmentResponse create(CreateAppointmentRequest request, AuthenticatedUser user) {
        Patient patient = patientRepository.findById(user.patientId())
                .orElseThrow(() -> new ResourceNotFoundException("Profil patient introuvable"));
        Doctor doctor = doctorService.getDoctorEntityById(request.getDoctorId());

        if (appointmentRepository.existsByDoctorAndDateTime(doctor, request.getDateTime())) {
            throw new AppointmentConflictException("Ce créneau est déjà réservé");
        }
        Appointment appointment = new Appointment();
        appointment.setPatient(patient);
        appointment.setDoctor(doctor);
        appointment.setDateTime(request.getDateTime());
        appointment.setReason(request.getReason());
        appointment.setStatus(Appointment.AppointmentStatus.PENDING);
        return AppointmentResponse.from(appointmentRepository.save(appointment));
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
        appointment.setStatus(Appointment.AppointmentStatus.CONFIRMED);
        return AppointmentResponse.from(appointment);
    }

    @Transactional
    public AppointmentResponse cancel(Long appointmentId, CancelAppointmentRequest request,
            AuthenticatedUser user) {
        Appointment appointment = findAppointment(appointmentId);
        checkParticipant(appointment, user);

        appointment.setStatus(Appointment.AppointmentStatus.CANCELLED);
        appointment.setCancelledBy(cancelledByFor(user));
        appointment.setCancellationReason(request != null ? request.getCancellationReason() : null);
        return AppointmentResponse.from(appointment);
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
