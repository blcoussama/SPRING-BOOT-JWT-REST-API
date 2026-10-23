package com.cabinet.medical.validation;

import java.nio.charset.StandardCharsets;

/** Règles de mot de passe communes à l'inscription, à l'administration et au seed admin. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    /** BCrypt ignore tout ce qui dépasse 72 octets : on refuse plutôt que de tronquer. */
    public static final int MAX_BYTES = 72;
    public static final String MESSAGE =
            "Le mot de passe doit contenir au moins 8 caractères, dont une lettre et un chiffre (72 octets maximum)";

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        if (password == null || password.length() < MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return false;
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        return hasLetter && hasDigit;
    }
}
