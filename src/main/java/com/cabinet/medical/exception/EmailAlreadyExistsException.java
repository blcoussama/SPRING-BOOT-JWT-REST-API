package com.cabinet.medical.exception;

/** Email déjà utilisé par un autre compte (409). */
public class EmailAlreadyExistsException extends RuntimeException {

    public EmailAlreadyExistsException() {
        super("Un compte existe déjà avec cet email");
    }
}
