package com.cabinet.medical.repository;

import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    @Override
    @EntityGraph(attributePaths = "user")
    List<Doctor> findAll();

    @Override
    @EntityGraph(attributePaths = "user")
    Optional<Doctor> findById(Long id);

    Optional<Doctor> findByUser(User user);
}
