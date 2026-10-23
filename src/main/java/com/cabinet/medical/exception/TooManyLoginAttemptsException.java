package com.cabinet.medical.exception;

/** Trop d'échecs de connexion récents pour cet email ou cette adresse IP (429). */
public class TooManyLoginAttemptsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyLoginAttemptsException(long retryAfterSeconds) {
        super("Trop de tentatives de connexion. Réessayez dans " + Math.max(1, (retryAfterSeconds + 59) / 60)
                + " minute(s).");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
