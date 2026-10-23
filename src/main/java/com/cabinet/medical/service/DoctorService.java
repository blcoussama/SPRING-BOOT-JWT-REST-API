package com.cabinet.medical.service;

import com.cabinet.medical.dto.response.DoctorResponse;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.repository.DoctorRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class DoctorService {

    private final DoctorRepository doctorRepository;

    public DoctorService(DoctorRepository doctorRepository) {
        this.doctorRepository = doctorRepository;
    }

    /** Médecins triés par nom puis prénom. */
    public List<DoctorResponse> getAllDoctors() {
        return doctorRepository.findAll().stream()
                .sorted(Comparator.comparing((Doctor d) -> d.getUser().getLastName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(d -> d.getUser().getFirstName(), String.CASE_INSENSITIVE_ORDER))
                .map(DoctorResponse::from)
                .toList();
    }

    public Doctor getDoctorEntityById(Long doctorId) {
        return doctorRepository.findById(doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Médecin introuvable"));
    }

    public long countDoctors() {
        return doctorRepository.count();
    }
}
