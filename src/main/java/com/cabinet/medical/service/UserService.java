package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.CreateUserRequest;
import com.cabinet.medical.dto.request.UpdateUserRequest;
import com.cabinet.medical.dto.response.UserResponse;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.Patient;
import com.cabinet.medical.entity.TimeSlot;
import com.cabinet.medical.entity.User;
import com.cabinet.medical.exception.ConflictException;
import com.cabinet.medical.exception.EmailAlreadyExistsException;
import com.cabinet.medical.exception.IllegalOperationException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.repository.AppointmentRepository;
import com.cabinet.medical.repository.DoctorRepository;
import com.cabinet.medical.repository.PatientRepository;
import com.cabinet.medical.repository.TimeSlotRepository;
import com.cabinet.medical.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Gestion des comptes par l'administrateur (routes {@code /api/users/**}, rôle ADMIN).
 */
@Service
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final TimeSlotRepository timeSlotRepository;
    private final AppointmentRepository appointmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public UserService(UserRepository userRepository, PatientRepository patientRepository,
            DoctorRepository doctorRepository, TimeSlotRepository timeSlotRepository,
            AppointmentRepository appointmentRepository, PasswordEncoder passwordEncoder, Clock clock) {
        this.userRepository = userRepository;
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.timeSlotRepository = timeSlotRepository;
        this.appointmentRepository = appointmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    public List<UserResponse> getUsers(User.Role role) {
        List<User> users = role == null
                ? userRepository.findAllByOrderByLastNameAscFirstNameAsc()
                : userRepository.findByRoleOrderByLastNameAscFirstNameAsc(role);
        return users.stream().map(this::toResponse).toList();
    }

    public UserResponse getUserById(Long userId) {
        return toResponse(findUser(userId));
    }

    @Transactional
    public UserResponse createPatient(CreateUserRequest request) {
        User user = userRepository.save(newUser(request, User.Role.PATIENT));
        Patient patient = new Patient();
        patient.setUser(user);
        patientRepository.save(patient);
        return toResponse(user);
    }

    @Transactional
    public UserResponse createDoctor(CreateUserRequest request) {
        User user = userRepository.save(newUser(request, User.Role.DOCTOR));
        Doctor doctor = new Doctor();
        doctor.setUser(user);
        doctor.setSpecialty(blankToNull(request.getSpecialty()));
        doctorRepository.save(doctor);
        return toResponse(user);
    }

    /** Crée un administrateur (utilisé par le seed de démarrage, pas exposé par l'API). */
    @Transactional
    public UserResponse createAdmin(CreateUserRequest request) {
        return toResponse(userRepository.save(newUser(request, User.Role.ADMIN)));
    }

    @Transactional
    public UserResponse updateUser(Long userId, UpdateUserRequest request) {
        User user = findUser(userId);
        if (user.getRole() == User.Role.ADMIN) {
            throw new IllegalOperationException("Un compte administrateur ne peut pas être modifié par l'API");
        }
        String email = AuthService.normalizeEmail(request.getEmail());
        if (!user.getEmail().equals(email)) {
            if (userRepository.existsByEmail(email)) {
                throw new EmailAlreadyExistsException();
            }
            user.setEmail(email);
        }
        user.setFirstName(request.getFirstName().trim());
        user.setLastName(request.getLastName().trim());
        user.setPhone(blankToNull(request.getPhone()));

        if (user.getRole() == User.Role.DOCTOR && request.getSpecialty() != null) {
            Doctor doctor = doctorRepository.findByUser(user)
                    .orElseThrow(() -> new ResourceNotFoundException("Profil médecin introuvable"));
            doctor.setSpecialty(blankToNull(request.getSpecialty()));
        }
        if (request.getPassword() != null && !request.getPassword().isEmpty()) {
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            // Nouveau mot de passe : les jetons émis avec l'ancien ne sont plus acceptés
            user.setTokenVersion(user.getTokenVersion() + 1);
        }
        return toResponse(user);
    }

    /**
     * Supprime un patient ou un médecin avec son historique (rendez-vous passés ou annulés,
     * créneaux). Refusé (409) tant que le compte a des rendez-vous à venir non annulés :
     * l'administrateur doit d'abord les annuler, ce qui en garde la trace côté patient/médecin.
     */
    @Transactional
    public void deleteUser(Long userId) {
        User user = findUser(userId);
        LocalDateTime now = LocalDateTime.now(clock);
        switch (user.getRole()) {
            case ADMIN -> throw new IllegalOperationException(
                    "Un compte administrateur ne peut pas être supprimé par l'API");
            case PATIENT -> patientRepository.findByUser(user).ifPresent(patient -> {
                if (appointmentRepository.hasUpcomingActiveForPatient(patient, now)) {
                    throw new ConflictException(
                            "Ce patient a des rendez-vous à venir : annulez-les avant de supprimer le compte");
                }
                appointmentRepository.deleteAll(appointmentRepository.findByPatient(patient));
                patientRepository.delete(patient);
            });
            case DOCTOR -> doctorRepository.findByUser(user).ifPresent(doctor -> {
                if (!appointmentRepository.findUpcomingActiveByDoctor(doctor, now).isEmpty()) {
                    throw new ConflictException(
                            "Ce médecin a des rendez-vous à venir : annulez-les avant de supprimer le compte");
                }
                appointmentRepository.deleteAll(appointmentRepository.findByDoctor(doctor));
                List<TimeSlot> timeSlots = timeSlotRepository.findByDoctor(doctor);
                timeSlotRepository.deleteAll(timeSlots);
                doctorRepository.delete(doctor);
            });
        }
        userRepository.delete(user);
    }

    private User newUser(CreateUserRequest request, User.Role role) {
        String email = AuthService.normalizeEmail(request.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(role);
        user.setFirstName(request.getFirstName().trim());
        user.setLastName(request.getLastName().trim());
        user.setPhone(blankToNull(request.getPhone()));
        return user;
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
    }

    private UserResponse toResponse(User user) {
        UserResponse response = UserResponse.from(user);
        if (user.getRole() == User.Role.DOCTOR) {
            doctorRepository.findByUser(user).ifPresent(doctor -> response.setSpecialty(doctor.getSpecialty()));
        }
        return response;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
