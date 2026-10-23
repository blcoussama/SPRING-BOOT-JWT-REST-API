package com.cabinet.medical.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * Horloge de l'application, réglée sur le fuseau du cabinet ({@code app.timezone}).
 * Les règles métier (rendez-vous futurs, créneaux passés) l'utilisent au lieu de
 * l'heure système, ce qui les rend indépendantes du fuseau du serveur et testables.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(@Value("${app.timezone:Africa/Casablanca}") String zoneId) {
        return Clock.system(ZoneId.of(zoneId));
    }
}
