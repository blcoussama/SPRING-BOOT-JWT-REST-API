package com.cabinet.medical.repository;

import com.cabinet.medical.entity.Patient;
import com.cabinet.medical.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {

    Optional<Patient> findByUser(User user);
}
