package com.cabinet.medical.security;

import com.cabinet.medical.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "cle-de-test-unitaire-suffisamment-longue-0123456789";
    private static final Instant NOW = Instant.parse("2026-03-02T10:00:00Z");

    @Test
    @DisplayName("Démarrage refusé sans clé, avec une clé vide ou de moins de 32 octets")
    void rejectsMissingOrShortSecret() {
        assertThatThrownBy(() -> JwtService.buildSigningKey(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> JwtService.buildSigningKey("   ")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> JwtService.buildSigningKey("a".repeat(31)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 octets");
        assertThat(JwtService.buildSigningKey("a".repeat(32))).isNotNull();
    }

    @Test
    @DisplayName("Jeton émis puis relu : utilisateur, rôle, version et profil")
    void roundTrip() {
        JwtService service = service(SECRET, Clock.fixed(NOW, ZoneOffset.UTC));
        String token = service.generateToken(user(42L, User.Role.DOCTOR, 3), 7L);

        JwtService.TokenClaims claims = service.parse(token).orElseThrow();
        assertThat(claims.userId()).isEqualTo(42L);
        assertThat(claims.role()).isEqualTo("DOCTOR");
        assertThat(claims.version()).isEqualTo(3);
        assertThat(claims.profileId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Jeton expiré, falsifié ou signé avec une autre clé : refusé")
    void rejectsExpiredTamperedOrForeignTokens() {
        JwtService issuer = service(SECRET, Clock.fixed(NOW, ZoneOffset.UTC));
        String token = issuer.generateToken(user(1L, User.Role.PATIENT, 0), 1L);

        JwtService later = service(SECRET, Clock.fixed(NOW.plus(Duration.ofHours(2)), ZoneOffset.UTC));
        assertThat(later.parse(token)).isEmpty();

        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "BB" : "AA");
        assertThat(issuer.parse(tampered)).isEmpty();

        JwtService otherKey = service("une-tout-autre-cle-de-test-tres-longue-9876543210",
                Clock.fixed(NOW, ZoneOffset.UTC));
        assertThat(otherKey.parse(token)).isEmpty();
        assertThat(issuer.parse("n'importe quoi")).isEmpty();
    }

    private static JwtService service(String secret, Clock clock) {
        return new JwtService(new JwtProperties(secret, Duration.ofHours(1)), clock);
    }

    private static User user(Long id, User.Role role, int tokenVersion) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setTokenVersion(tokenVersion);
        return user;
    }
}
