package com.cabinet.medical.dto.response;

import com.cabinet.medical.entity.TimeSlot;
import com.cabinet.medical.entity.User;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.Locale;

/** Créneau hebdomadaire d'un médecin ({@code dayOfWeekFr} : libellé pour l'affichage). */
public record TimeSlotResponse(Long id, Long doctorId, String doctorName, String doctorSpecialty, String dayOfWeek,
        String dayOfWeekFr, LocalTime startTime, LocalTime endTime, long durationMinutes) {

    public static TimeSlotResponse from(TimeSlot slot) {
        User doctor = slot.getDoctor().getUser();
        return new TimeSlotResponse(
                slot.getId(),
                slot.getDoctor().getId(),
                "Dr. " + doctor.getFirstName() + " " + doctor.getLastName(),
                slot.getDoctor().getSpecialty(),
                slot.getDayOfWeek().name(),
                frenchLabel(slot.getDayOfWeek()),
                slot.getStartTime(),
                slot.getEndTime(),
                slot.getDurationInMinutes());
    }

    static String frenchLabel(DayOfWeek day) {
        String label = day.getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return Character.toUpperCase(label.charAt(0)) + label.substring(1);
    }
}
