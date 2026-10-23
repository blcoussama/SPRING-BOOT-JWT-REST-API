package com.cabinet.medical.security;

import com.cabinet.medical.exception.TooManyLoginAttemptsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptServiceTest {

    /** Horloge réglable pour faire avancer le temps dans le test. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-03-02T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final MutableClock clock = new MutableClock();
    private final LoginAttemptService service = new LoginAttemptService(3, 5, Duration.ofMinutes(15), clock);

    @Test
    @DisplayName("Bloque un email après le nombre maximal d'échecs, puis le libère après la fenêtre")
    void blocksEmailThenReleases() {
        for (int i = 0; i < 3; i++) {
            service.checkAllowed("a@test.local", "10.0.0.1");
            service.recordFailure("a@test.local", "10.0.0.1");
        }
        assertThatThrownBy(() -> service.checkAllowed("a@test.local", "10.0.0.2"))
                .isInstanceOf(TooManyLoginAttemptsException.class);
        assertThatCode(() -> service.checkAllowed("b@test.local", "10.0.0.2")).doesNotThrowAnyException();

        clock.advance(Duration.ofMinutes(15));
        assertThatCode(() -> service.checkAllowed("a@test.local", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Bloque une IP qui essaie de nombreux emails différents")
    void blocksIpAcrossEmails() {
        for (int i = 0; i < 5; i++) {
            service.recordFailure("user" + i + "@test.local", "10.0.0.9");
        }
        assertThatThrownBy(() -> service.checkAllowed("nouveau@test.local", "10.0.0.9"))
                .isInstanceOf(TooManyLoginAttemptsException.class);
    }

    @Test
    @DisplayName("Une connexion réussie remet à zéro le compteur de l'email")
    void successResetsEmailCounter() {
        service.recordFailure("c@test.local", "10.0.0.3");
        service.recordFailure("c@test.local", "10.0.0.3");
        service.recordSuccess("c@test.local");
        service.recordFailure("c@test.local", "10.0.0.4");
        assertThatCode(() -> service.checkAllowed("c@test.local", "10.0.0.4")).doesNotThrowAnyException();
    }
}
