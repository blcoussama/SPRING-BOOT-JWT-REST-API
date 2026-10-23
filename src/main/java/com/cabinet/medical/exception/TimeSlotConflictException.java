package com.cabinet.medical.exception;

/** Créneau qui chevauche un autre créneau ou qui contient des rendez-vous à venir (409). */
public class TimeSlotConflictException extends ConflictException {

    public TimeSlotConflictException(String message) {
        super(message);
    }
}
