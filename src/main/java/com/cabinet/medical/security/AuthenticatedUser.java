package com.cabinet.medical.security;

import com.cabinet.medical.entity.User;

/**
 * Utilisateur authentifié, placé dans le SecurityContext par {@link JwtAuthenticationFilter}.
 *
 * <p>C'est la seule source d'identité utilisée par les contrôleurs et les services :
 * aucun identifiant d'utilisateur envoyé par le client ne sert à décider d'un accès.</p>
 *
 * @param patientId identifiant du profil patient (null si l'utilisateur n'est pas patient)
 * @param doctorId  identifiant du profil médecin (null si l'utilisateur n'est pas médecin)
 */
public record AuthenticatedUser(Long userId, String email, User.Role role, Long patientId, Long doctorId) {

    public boolean isAdmin() {
        return role == User.Role.ADMIN;
    }

    public boolean isDoctor() {
        return role == User.Role.DOCTOR;
    }

    public boolean isPatient() {
        return role == User.Role.PATIENT;
    }
}
