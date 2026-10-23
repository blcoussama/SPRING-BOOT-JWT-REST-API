package com.cabinet.medical.service;

import com.cabinet.medical.dto.request.LoginRequest;
import com.cabinet.medical.dto.request.RegisterRequest;
import com.cabinet.medical.dto.response.LoginResponse;
import com.cabinet.medical.entity.Doctor;
import com.cabinet.medical.entity.Patient;
import com.cabinet.medical.entity.User;
import com.cabinet.medical.exception.EmailAlreadyExistsException;
import com.cabinet.medical.exception.InvalidCredentialsException;
import com.cabinet.medical.exception.ResourceNotFoundException;
import com.cabinet.medical.repository.DoctorRepository;
import com.cabinet.medical.repository.PatientRepository;
import com.cabinet.medical.repository.UserRepository;
import com.cabinet.medical.security.AuthenticatedUser;
import com.cabinet.medical.security.JwtService;
import com.cabinet.medical.security.LoginAttemptService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;

/**
 * Inscription des patients, connexion et déconnexion.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;
    private final Clock clock;

    /** Empreinte factice comparée quand l'email est inconnu : même temps de réponse qu'un mauvais mot de passe. */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, PatientRepository patientRepository,
            DoctorRepository doctorRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
            LoginAttemptService loginAttemptService, Clock clock) {
        this.userRepository = userRepository;
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttemptService = loginAttemptService;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    /** Inscription publique : crée toujours un compte PATIENT. */
    @Transactional
    public LoginResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.getEmail());
        if (userRepository.existsByEmail(email)) {
            throw new EmailAlreadyExistsException();
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(User.Role.PATIENT);
        user.setFirstName(request.getFirstName().trim());
        user.setLastName(request.getLastName().trim());
        user.setPhone(request.getPhone() == null || request.getPhone().isBlank() ? null : request.getPhone());
        userRepository.save(user);

        Patient patient = new Patient();
        patient.setUser(user);
        patientRepository.save(patient);

        return toLoginResponse(user, patient.getId(), null);
    }

    /**
     * Connexion. Après trop d'échecs pour cet email ou cette IP, répond 429 sans même
     * vérifier le mot de passe (voir {@link LoginAttemptService}).
     */
    @Transactional
    public LoginResponse login(LoginRequest request, String clientIp) {
        String email = normalizeEmail(request.getEmail());
        loginAttemptService.checkAllowed(email, clientIp);

        User user = userRepository.findByEmail(email).orElse(null);
        String hash = user != null ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwordEncoder.matches(request.getPassword(), hash);
        if (user == null || !passwordMatches) {
            loginAttemptService.recordFailure(email, clientIp);
            throw new InvalidCredentialsException();
        }
        loginAttemptService.recordSuccess(email);
        user.setLastLoginAt(LocalDateTime.now(clock));

        Long patientId = null;
        Long doctorId = null;
        if (user.getRole() == User.Role.PATIENT) {
            patientId = patientRepository.findByUser(user).map(Patient::getId).orElse(null);
        } else if (user.getRole() == User.Role.DOCTOR) {
            doctorId = doctorRepository.findByUser(user).map(Doctor::getId).orElse(null);
        }
        return toLoginResponse(user, patientId, doctorId);
    }

    /** Révoque tous les jetons de l'utilisateur (y compris celui de la requête). */
    @Transactional
    public void logout(AuthenticatedUser current) {
        User user = userRepository.findById(current.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
        user.setTokenVersion(user.getTokenVersion() + 1);
    }

    public LoginResponse currentProfile(AuthenticatedUser current) {
        User user = userRepository.findById(current.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Utilisateur introuvable"));
        return LoginResponse.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .role(user.getRole().name())
                .patientId(current.patientId())
                .doctorId(current.doctorId())
                .build();
    }

    private LoginResponse toLoginResponse(User user, Long patientId, Long doctorId) {
        Long profileId = patientId != null ? patientId : doctorId;
        return LoginResponse.builder()
                .token(jwtService.generateToken(user, profileId))
                .tokenType("Bearer")
                .expiresIn(jwtService.getExpiration().toSeconds())
                .userId(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .role(user.getRole().name())
                .patientId(patientId)
                .doctorId(doctorId)
                .build();
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
