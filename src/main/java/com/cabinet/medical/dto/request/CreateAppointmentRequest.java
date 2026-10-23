package com.cabinet.medical.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Prise de rendez-vous ; le patient est l'utilisateur connecté. La date future et le
 * respect de la grille des créneaux sont vérifiés par AppointmentService (fuseau du cabinet).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateAppointmentRequest {

    @NotNull(message = "L'identifiant du médecin est obligatoire")
    private Long doctorId;

    @NotNull(message = "La date et l'heure sont obligatoires")
    private LocalDateTime dateTime;

    @Size(max = 500, message = "Le motif ne peut pas dépasser 500 caractères")
    private String reason;
}
