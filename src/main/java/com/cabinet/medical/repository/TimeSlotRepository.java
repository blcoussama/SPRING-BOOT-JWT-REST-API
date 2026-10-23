package com.cabinet.medical.repository;

import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.TimeSlot;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    @Override
    @EntityGraph(attributePaths = "doctor.user")
    Optional<TimeSlot> findById(Long id);

    @EntityGraph(attributePaths = "doctor.user")
    List<TimeSlot> findByDoctor(Doctor doctor);

    List<TimeSlot> findByDoctorAndDayOfWeek(Doctor doctor, DayOfWeek dayOfWeek);

    /** Créneaux du même médecin et du même jour qui chevauchent [startTime, endTime). */
    @Query("SELECT t FROM TimeSlot t WHERE t.doctor = :doctor AND t.dayOfWeek = :dayOfWeek "
            + "AND t.startTime < :endTime AND t.endTime > :startTime "
            + "AND (:excludeId IS NULL OR t.id <> :excludeId)")
    List<TimeSlot> findOverlappingTimeSlots(@Param("doctor") Doctor doctor, @Param("dayOfWeek") DayOfWeek dayOfWeek,
            @Param("startTime") LocalTime startTime, @Param("endTime") LocalTime endTime,
            @Param("excludeId") Long excludeId);
}
