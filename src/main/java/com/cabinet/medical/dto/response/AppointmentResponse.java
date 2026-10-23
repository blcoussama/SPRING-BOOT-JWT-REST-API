package com.cabinet.medical.dto.response;

import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.entity.User;

import java.time.LocalDateTime;

/** Rendez-vous tel que vu par ses participants (patient, médecin) et l'administrateur. */
public record AppointmentResponse(Long id, Long patientId, String patientName, String patientEmail,
        String patientPhone, Long doctorId, String doctorName, String doctorSpecialty, LocalDateTime dateTime,
        String reason, String status, String cancelledBy, String cancellationReason, LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static AppointmentResponse from(Appointment appointment) {
        User patient = appointment.getPatient().getUser();
        User doctor = appointment.getDoctor().getUser();
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getPatient().getId(),
                patient.getFirstName() + " " + patient.getLastName(),
                patient.getEmail(),
                patient.getPhone(),
                appointment.getDoctor().getId(),
                "Dr. " + doctor.getFirstName() + " " + doctor.getLastName(),
                appointment.getDoctor().getSpecialty(),
                appointment.getDateTime(),
                appointment.getReason(),
                appointment.getStatus().name(),
                appointment.getCancelledBy() != null ? appointment.getCancelledBy().name() : null,
                appointment.getCancellationReason(),
                appointment.getCreatedAt(),
                appointment.getUpdatedAt());
    }
}
