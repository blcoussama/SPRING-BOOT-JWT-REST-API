package com.cabinet.medical.controller;

import com.cabinet.medical.dto.request.LoginRequest;
import com.cabinet.medical.dto.request.RegisterRequest;
import com.cabinet.medical.dto.response.LoginResponse;
import com.cabinet.medical.security.AuthenticatedUser;
import com.cabinet.medical.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Authentification : inscription patient et connexion (publiques), puis vérification
 * du jeton, profil courant et déconnexion (jeton requis).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<LoginResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    /** Connexion ; limitée en nombre d'échecs par email et par adresse IP (429 au-delà). */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return authService.login(request, httpRequest.getRemoteAddr());
    }

    /** 200 si le jeton est valide (le filtre JWT a authentifié la requête), 401 sinon. */
    @GetMapping("/validate")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> validate(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("valid", true, "role", user.role().name());
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public LoginResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return authService.currentProfile(user);
    }

    /** Révoque tous les jetons de l'utilisateur courant. */
    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser user) {
        authService.logout(user);
        return ResponseEntity.noContent().build();
    }
}
