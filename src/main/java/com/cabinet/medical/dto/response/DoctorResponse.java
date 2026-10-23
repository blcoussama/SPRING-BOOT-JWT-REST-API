package com.cabinet.medical.dto.response;

import com.cabinet.medical.entity.Doctor;

/**
 * Fiche publique d'un médecin ({@code GET /api/doctors}, sans authentification).
 * Volontairement réduite : ni email, ni téléphone, ni date de création.
 * {@code userId} sert à l'administrateur pour ouvrir la fiche complète via /api/users.
 */
public record DoctorResponse(Long id, Long userId, String firstName, String lastName, String specialty) {

    public static DoctorResponse from(Doctor doctor) {
        return new DoctorResponse(doctor.getId(), doctor.getUser().getId(), doctor.getUser().getFirstName(),
                doctor.getUser().getLastName(), doctor.getSpecialty());
    }
}
