package com.cabinet.medical.exception;

/** Opération interdite quel que soit l'état des données, par exemple modifier un administrateur (403). */
public class IllegalOperationException extends RuntimeException {

    public IllegalOperationException(String message) {
        super(message);
    }
}
