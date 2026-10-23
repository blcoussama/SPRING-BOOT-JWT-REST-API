package com.cabinet.medical.security;

import com.cabinet.medical.entity.User;
import com.cabinet.medical.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Lit le jeton {@code Authorization: Bearer ...}, le vérifie et charge l'utilisateur.
 *
 * <p>Le jeton n'est accepté que si l'utilisateur existe toujours, que son rôle n'a pas
 * changé et que sa version de jeton correspond (révocation à la déconnexion). Un jeton
 * invalide laisse la requête anonyme : les routes protégées répondent alors 401.</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(header.substring(BEARER_PREFIX.length()).trim())
                    .ifPresent(principal -> {
                        var authentication = new UsernamePasswordAuthenticationToken(
                                principal, null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role().name())));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    });
        }
        filterChain.doFilter(request, response);
    }

    private Optional<AuthenticatedUser> authenticate(String token) {
        return jwtService.parse(token).flatMap(claims -> userRepository.findById(claims.userId())
                .filter(user -> user.getTokenVersion() == claims.version())
                .filter(user -> user.getRole().name().equals(claims.role()))
                .map(user -> toPrincipal(user, claims.profileId())));
    }

    private static AuthenticatedUser toPrincipal(User user, Long profileId) {
        Long patientId = user.getRole() == User.Role.PATIENT ? profileId : null;
        Long doctorId = user.getRole() == User.Role.DOCTOR ? profileId : null;
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getRole(), patientId, doctorId);
    }
}
