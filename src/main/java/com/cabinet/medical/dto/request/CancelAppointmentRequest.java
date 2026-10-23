package com.cabinet.medical.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Corps facultatif de {@code POST /api/appointments/{id}/cancel}. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CancelAppointmentRequest {

    @Size(max = 500, message = "La raison d'annulation ne peut pas dépasser 500 caractères")
    private String cancellationReason;
}
