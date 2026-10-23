package com.cabinet.medical.config;

import com.cabinet.medical.dto.request.CreateUserRequest;
import com.cabinet.medical.entity.User;
import com.cabinet.medical.repository.UserRepository;
import com.cabinet.medical.service.AuthService;
import com.cabinet.medical.service.UserService;
import com.cabinet.medical.validation.PasswordPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Crée le compte administrateur au démarrage à partir de {@code ADMIN_EMAIL} et
 * {@code ADMIN_PASSWORD}, s'il n'existe pas encore. L'API n'expose aucune route de
 * création d'administrateur : c'est le seul moyen d'en obtenir un.
 * Un compte déjà présent n'est jamais modifié (le mot de passe n'est pas réinitialisé).
 */
@Component
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final UserRepository userRepository;
    private final UserService userService;
    private final String email;
    private final String password;

    public AdminSeeder(UserRepository userRepository, UserService userService,
            @Value("${app.admin.email:}") String email, @Value("${app.admin.password:}") String password) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.email = AuthService.normalizeEmail(email);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean hasEmail = email != null && !email.isBlank();
        boolean hasPassword = password != null && !password.isBlank();
        if (!hasEmail && !hasPassword) {
            log.info("ADMIN_EMAIL / ADMIN_PASSWORD non définis : aucun compte administrateur créé");
            return;
        }
        if (!hasEmail || !hasPassword) {
            throw new IllegalStateException("ADMIN_EMAIL et ADMIN_PASSWORD doivent être définis ensemble");
        }
        var existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            if (existing.get().getRole() != User.Role.ADMIN) {
                throw new IllegalStateException("ADMIN_EMAIL correspond déjà à un compte non administrateur");
            }
            log.info("Compte administrateur déjà présent : rien à faire");
            return;
        }
        if (!PasswordPolicy.isValid(password)) {
            throw new IllegalStateException("ADMIN_PASSWORD invalide : " + PasswordPolicy.MESSAGE);
        }
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail(email);
        request.setPassword(password);
        request.setFirstName("Admin");
        request.setLastName("Cabinet");
        userService.createAdmin(request);
        log.info("Compte administrateur créé pour {}", email);
    }
}
