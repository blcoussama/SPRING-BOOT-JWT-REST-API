package com.cabinet.medical.validation;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = { "Motdepasse1", "abcdefg8", "phrase de passe 2026", "Été2026ok" })
    void acceptsStrongPasswords(String password) {
        assertThat(PasswordPolicy.isValid(password)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "abc123", "motdepasse", "12345678", "Abcdef1" })
    void rejectsWeakPasswords(String password) {
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }

    @org.junit.jupiter.api.Test
    void rejectsPasswordsLongerThanBcryptLimit() {
        assertThat(PasswordPolicy.isValid("a1".repeat(36))).isTrue();   // 72 octets
        assertThat(PasswordPolicy.isValid("a1".repeat(36) + "x")).isFalse();
        assertThat(PasswordPolicy.isValid("é1".repeat(25))).isFalse(); // 75 octets en UTF-8
    }
}
