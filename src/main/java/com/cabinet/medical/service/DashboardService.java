package com.cabinet.medical.service;

import com.cabinet.medical.dto.response.AppointmentResponse;
import com.cabinet.medical.dto.response.DashboardResponse;
import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.repository.AppointmentRepository;
import com.cabinet.medical.repository.DoctorRepository;
import com.cabinet.medical.repository.PatientRepository;
import com.cabinet.medical.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Statistiques du tableau de bord administrateur. */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    private static final int RECENT_APPOINTMENTS = 10;

    private final AppointmentRepository appointmentRepository;
    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final Clock clock;

    public DashboardService(AppointmentRepository appointmentRepository, UserRepository userRepository,
            PatientRepository patientRepository, DoctorRepository doctorRepository, Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.userRepository = userRepository;
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.clock = clock;
    }

    public DashboardResponse getDashboard() {
        LocalDate today = LocalDate.now(clock);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Appointment.AppointmentStatus status : Appointment.AppointmentStatus.values()) {
            byStatus.put(status.name(), appointmentRepository.countByStatus(status));
        }

        List<AppointmentResponse> recent = appointmentRepository
                .findRecent(PageRequest.of(0, RECENT_APPOINTMENTS, Sort.by(Sort.Direction.DESC, "createdAt")))
                .stream()
                .map(AppointmentResponse::from)
                .toList();

        return new DashboardResponse(
                appointmentRepository.countByDateTimeGreaterThanEqualAndDateTimeLessThan(
                        today.atStartOfDay(), today.plusDays(1).atStartOfDay()),
                appointmentRepository.countByDateTimeGreaterThanEqualAndDateTimeLessThan(
                        monday.atStartOfDay(), monday.plusWeeks(1).atStartOfDay()),
                byStatus,
                recent,
                doctorRepository.count(),
                patientRepository.count(),
                userRepository.count());
    }
}
