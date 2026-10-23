package com.cabinet.medical.controller;

import com.cabinet.medical.dto.request.CancelAppointmentRequest;
import com.cabinet.medical.dto.request.CreateAppointmentRequest;
import com.cabinet.medical.dto.response.AppointmentResponse;
import com.cabinet.medical.security.AuthenticatedUser;
import com.cabinet.medical.service.AppointmentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Rendez-vous. Le rôle est vérifié ici ; le contrôle de propriétaire (« ce rendez-vous
 * est-il le mien ? ») est fait dans {@link AppointmentService} à partir de l'utilisateur
 * authentifié, jamais à partir d'un identifiant envoyé par le client.
 */
@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    /** Tous les rendez-vous du cabinet. */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<AppointmentResponse> getAll() {
        return appointmentService.getAll();
    }

    /** Rendez-vous du patient ou du médecin connecté. */
    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    public List<AppointmentResponse> getMine(@AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.getMine(user);
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public AppointmentResponse getById(@PathVariable("id") Long appointmentId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.getById(appointmentId, user);
    }

    /** Rendez-vous d'un patient : ce patient lui-même ou l'administrateur. */
    @GetMapping("/patient/{patientId}")
    @PreAuthorize("hasAnyRole('PATIENT', 'ADMIN')")
    public List<AppointmentResponse> getByPatient(@PathVariable("patientId") Long patientId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.getByPatient(patientId, user);
    }

    /** Rendez-vous d'un médecin : ce médecin lui-même ou l'administrateur. */
    @GetMapping("/doctor/{doctorId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public List<AppointmentResponse> getByDoctor(@PathVariable("doctorId") Long doctorId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.getByDoctor(doctorId, user);
    }

    /** Prise de rendez-vous par le patient connecté (le patient n'est jamais lu dans la requête). */
    @PostMapping
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody CreateAppointmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appointmentService.create(request, user));
    }

    /** Confirmation par le médecin concerné ou l'administrateur. */
    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public AppointmentResponse confirm(@PathVariable("id") Long appointmentId,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.confirm(appointmentId, user);
    }

    /**
     * Annulation par le patient ou le médecin concerné, ou l'administrateur.
     * {@code cancelledBy} est déduit du rôle de l'utilisateur connecté.
     */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("isAuthenticated()")
    public AppointmentResponse cancel(@PathVariable("id") Long appointmentId,
            @Valid @RequestBody(required = false) CancelAppointmentRequest request,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return appointmentService.cancel(appointmentId, request, user);
    }
}
