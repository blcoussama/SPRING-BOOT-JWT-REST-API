package com.cabinet.medical.repository;

import com.cabinet.medical.entity.Appointment;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.Patient;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @Override
    @EntityGraph(attributePaths = { "patient.user", "doctor.user" })
    Optional<Appointment> findById(Long id);

    @EntityGraph(attributePaths = { "patient.user", "doctor.user" })
    @Query("SELECT a FROM Appointment a")
    List<Appointment> findAllWithParticipants(Sort sort);

    @EntityGraph(attributePaths = { "patient.user", "doctor.user" })
    @Query("SELECT a FROM Appointment a")
    List<Appointment> findRecent(Pageable pageable);

    @EntityGraph(attributePaths = { "patient.user", "doctor.user" })
    List<Appointment> findByPatientOrderByDateTimeDesc(Patient patient);

    @EntityGraph(attributePaths = { "patient.user", "doctor.user" })
    List<Appointment> findByDoctorOrderByDateTimeDesc(Doctor doctor);

    List<Appointment> findByDoctor(Doctor doctor);

    List<Appointment> findByPatient(Patient patient);

    @Query("SELECT COUNT(a) > 0 FROM Appointment a WHERE a.doctor = :doctor AND a.dateTime = :dateTime "
            + "AND a.status <> com.cabinet.medical.entity.Appointment.AppointmentStatus.CANCELLED")
    boolean existsActiveForDoctorAt(@Param("doctor") Doctor doctor, @Param("dateTime") LocalDateTime dateTime);

    @Query("SELECT COUNT(a) > 0 FROM Appointment a WHERE a.patient = :patient AND a.dateTime = :dateTime "
            + "AND a.status <> com.cabinet.medical.entity.Appointment.AppointmentStatus.CANCELLED")
    boolean existsActiveForPatientAt(@Param("patient") Patient patient, @Param("dateTime") LocalDateTime dateTime);

    /** Rendez-vous non annulés d'un médecin dans l'intervalle [start, end). */
    @Query("SELECT a FROM Appointment a WHERE a.doctor = :doctor AND a.dateTime >= :start AND a.dateTime < :end "
            + "AND a.status <> com.cabinet.medical.entity.Appointment.AppointmentStatus.CANCELLED")
    List<Appointment> findActiveByDoctorBetween(@Param("doctor") Doctor doctor, @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    /** Rendez-vous non annulés à venir d'un médecin. */
    @Query("SELECT a FROM Appointment a WHERE a.doctor = :doctor AND a.dateTime > :now "
            + "AND a.status <> com.cabinet.medical.entity.Appointment.AppointmentStatus.CANCELLED")
    List<Appointment> findUpcomingActiveByDoctor(@Param("doctor") Doctor doctor, @Param("now") LocalDateTime now);

    @Query("SELECT COUNT(a) > 0 FROM Appointment a WHERE a.patient = :patient AND a.dateTime > :now "
            + "AND a.status <> com.cabinet.medical.entity.Appointment.AppointmentStatus.CANCELLED")
    boolean hasUpcomingActiveForPatient(@Param("patient") Patient patient, @Param("now") LocalDateTime now);

    long countByStatus(Appointment.AppointmentStatus status);

    long countByDateTimeGreaterThanEqualAndDateTimeLessThan(LocalDateTime start, LocalDateTime end);
}
