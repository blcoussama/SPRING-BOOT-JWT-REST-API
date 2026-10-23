package com.cabinet.medical.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * Création d'un créneau hebdomadaire. {@code doctorId} n'est lu que pour l'administrateur :
 * un médecin crée toujours ses propres créneaux.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateTimeSlotRequest {

    private Long doctorId;

    @NotNull(message = "Le jour de la semaine est obligatoire")
    private DayOfWeek dayOfWeek;

    @NotNull(message = "L'heure de début est obligatoire")
    private LocalTime startTime;

    @NotNull(message = "L'heure de fin est obligatoire")
    private LocalTime endTime;
}
