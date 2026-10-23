package com.cabinet.medical.security;

import com.cabinet.medical.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;

/**
 * Émission et vérification des jetons JWT (HS256).
 *
 * <p>Le jeton porte l'identifiant de l'utilisateur ({@code sub}), son rôle, l'identifiant
 * de son profil patient/médecin ({@code pid}) et la version de jeton de l'utilisateur
 * ({@code ver}). Incrémenter cette version en base (déconnexion, changement de mot de
 * passe) invalide immédiatement tous les jetons déjà émis.</p>
 */
@Service
public class JwtService {

    /** HS256 exige une clé d'au moins 256 bits. */
    public static final int MIN_SECRET_BYTES = 32;

    /** Empreintes SHA-256 de clés publiées par le passé dans ce dépôt : refusées au démarrage. */
    private static final Set<String> LEAKED_SECRET_HASHES = Set.of(
            "9c4d12d93f84b0617705300b2bf1c28bf4dc4cc21ab6c350018b1ef213469849",
            "547d9cd0111392cfabb5f6d7dde5aac63736a8d9cc4f09c369e0c726dbe31297",
            "778d533828d99a41c8aefbddeb158c9d709fb41872b9c0d2291aa7db8b529509",
            "39d20bea2a86184f0d65245adfa17e978210677c8e67bddf3e5c67c01a62535e",
            "d13bf42bbe550a0a77f560f5a663bb4d4c24d812bd91b7282c8b53360d351fc7");

    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_VERSION = "ver";
    private static final String CLAIM_PROFILE_ID = "pid";

    private final SecretKey signingKey;
    private final Duration expiration;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        this.signingKey = buildSigningKey(properties.secret());
        this.expiration = properties.expiration();
        this.clock = clock;
        if (expiration == null || expiration.isNegative() || expiration.isZero()) {
            throw new IllegalStateException("jwt.expiration doit être une durée positive");
        }
    }

    /** Valide la clé fournie et la convertit ; fait échouer le démarrage si elle est absente ou faible. */
    static SecretKey buildSigningKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET n'est pas défini. Générez une clé : openssl rand -base64 48");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET est trop court (" + bytes.length
                    + " octets) : " + MIN_SECRET_BYTES + " octets minimum pour HS256");
        }
        if (LEAKED_SECRET_HASHES.contains(sha256(bytes))) {
            throw new IllegalStateException("JWT_SECRET correspond à une clé déjà publiée : générez-en une nouvelle");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    public String generateToken(User user, Long profileId) {
        Instant now = clock.instant();
        var builder = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_VERSION, user.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expiration)));
        if (profileId != null) {
            builder.claim(CLAIM_PROFILE_ID, profileId);
        }
        return builder.signWith(signingKey, Jwts.SIG.HS256).compact();
    }

    /**
     * Vérifie la signature et l'expiration du jeton.
     *
     * @return les informations du jeton, ou vide s'il est invalide, expiré ou mal formé
     */
    public Optional<TokenClaims> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.valueOf(claims.getSubject());
            String role = claims.get(CLAIM_ROLE, String.class);
            Integer version = claims.get(CLAIM_VERSION, Integer.class);
            Long profileId = claims.get(CLAIM_PROFILE_ID, Long.class);
            if (role == null || version == null) {
                return Optional.empty();
            }
            return Optional.of(new TokenClaims(userId, role, version, profileId));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Duration getExpiration() {
        return expiration;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Contenu utile d'un jeton valide. */
    public record TokenClaims(Long userId, String role, int version, Long profileId) {
    }
}
