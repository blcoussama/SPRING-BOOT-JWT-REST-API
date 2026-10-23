package com.cabinet.medical.dto.response;

import java.util.List;
import java.util.Map;

/**
 * Tableau de bord administrateur.
 *
 * @param appointmentsByStatus nombre de rendez-vous par statut (PENDING, CONFIRMED, CANCELLED)
 * @param recentAppointments   les 10 derniers rendez-vous créés
 */
public record DashboardResponse(long totalAppointmentsToday, long totalAppointmentsWeek,
        Map<String, Long> appointmentsByStatus, List<AppointmentResponse> recentAppointments, long totalDoctors,
        long totalPatients, long totalUsers) {
}
