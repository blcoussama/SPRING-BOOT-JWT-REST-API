package com.cabinet.medical.exception;

/** Email ou mot de passe incorrect (401) ; le message ne dit pas lequel des deux. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Email ou mot de passe incorrect");
    }
}
