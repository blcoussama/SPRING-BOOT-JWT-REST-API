package com.cabinet.medical.exception;

/** Requête valide syntaxiquement mais incohérente (400). */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
