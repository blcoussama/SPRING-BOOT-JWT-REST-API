package com.cabinet.medical.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Value;

/**
 * Réponse de connexion / inscription (et de {@code GET /api/auth/me}, sans jeton).
 * {@code patientId} ou {@code doctorId} est renseigné selon le rôle.
 */
@Value
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LoginResponse {
    String token;
    String tokenType;
    Long expiresIn;
    Long userId;
    String email;
    String firstName;
    String lastName;
    String role;
    Long patientId;
    Long doctorId;
}
