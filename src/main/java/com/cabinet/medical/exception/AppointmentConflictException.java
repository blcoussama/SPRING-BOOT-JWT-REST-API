package com.cabinet.medical.exception;

/** Rendez-vous impossible : heure déjà prise, statut incompatible, etc. (409). */
public class AppointmentConflictException extends ConflictException {

    public AppointmentConflictException(String message) {
        super(message);
    }
}
