package com.cabinet.medical.security;

import com.cabinet.medical.exception.TooManyLoginAttemptsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limitation des tentatives de connexion (contre le bruteforce et le credential stuffing).
 *
 * <p>Les échecs sont comptés par email et par adresse IP sur une fenêtre fixe. Une fois le
 * seuil atteint, toute tentative est refusée (429) jusqu'à la fin de la fenêtre, même avec
 * le bon mot de passe. Une connexion réussie remet à zéro le compteur de l'email.
 * Les compteurs sont en mémoire : ils valent pour une instance de l'API.</p>
 */
@Service
public class LoginAttemptService {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final int maxAttemptsPerEmail;
    private final int maxAttemptsPerIp;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    public LoginAttemptService(
            @Value("${app.security.login.max-attempts-per-email:5}") int maxAttemptsPerEmail,
            @Value("${app.security.login.max-attempts-per-ip:20}") int maxAttemptsPerIp,
            @Value("${app.security.login.window:15m}") Duration window,
            Clock clock) {
        this.maxAttemptsPerEmail = maxAttemptsPerEmail;
        this.maxAttemptsPerIp = maxAttemptsPerIp;
        this.window = window;
        this.clock = clock;
    }

    /** Lève {@link TooManyLoginAttemptsException} si l'email ou l'IP est bloqué. */
    public void checkAllowed(String email, String ip) {
        Instant now = clock.instant();
        check(emailKey(email), maxAttemptsPerEmail, now);
        check(ipKey(ip), maxAttemptsPerIp, now);
    }

    public void recordFailure(String email, String ip) {
        Instant now = clock.instant();
        increment(emailKey(email), now);
        increment(ipKey(ip), now);
        if (attempts.size() > CLEANUP_THRESHOLD) {
            attempts.values().removeIf(a -> a.isExpired(now, window));
        }
    }

    public void recordSuccess(String email) {
        attempts.remove(emailKey(email));
    }

    /** Remet tous les compteurs à zéro (tests). */
    public void reset() {
        attempts.clear();
    }

    private void check(String key, int max, Instant now) {
        Attempts current = attempts.get(key);
        if (current != null && !current.isExpired(now, window) && current.count() >= max) {
            long retryAfter = Duration.between(now, current.windowStart().plus(window)).toSeconds();
            throw new TooManyLoginAttemptsException(Math.max(1, retryAfter));
        }
    }

    private void increment(String key, Instant now) {
        attempts.compute(key, (k, current) -> current == null || current.isExpired(now, window)
                ? new Attempts(1, now)
                : new Attempts(current.count() + 1, current.windowStart()));
    }

    private static String emailKey(String email) {
        return "email:" + email;
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private record Attempts(int count, Instant windowStart) {
        boolean isExpired(Instant now, Duration window) {
            return !now.isBefore(windowStart.plus(window));
        }
    }
}
