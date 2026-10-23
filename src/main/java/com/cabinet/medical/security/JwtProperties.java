package com.cabinet.medical.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Configuration JWT ({@code jwt.*}).
 *
 * @param secret     clé HMAC (variable {@code JWT_SECRET}), au moins 32 octets ; aucune valeur par défaut
 * @param expiration durée de validité d'un jeton (variable {@code JWT_EXPIRATION}, 1 h par défaut)
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, @DefaultValue("1h") Duration expiration) {
}
