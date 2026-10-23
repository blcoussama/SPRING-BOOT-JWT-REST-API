package com.cabinet.medical.dto.response;

import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Format unique des réponses d'erreur de l'API.
 *
 * <p>Le message est toujours rédigé par l'API : il ne contient jamais le détail
 * technique d'une exception (nom de table, contrainte SQL, trace).</p>
 *
 * @param errors détail des erreurs de validation ({@code champ: message}), sinon null
 */
public record ErrorResponse(LocalDateTime timestamp, int status, String error, String message, String path,
        List<String> errors) {

    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return of(status, message, path, null);
    }

    public static ErrorResponse of(HttpStatus status, String message, String path, List<String> errors) {
        return new ErrorResponse(LocalDateTime.now(), status.value(), status.getReasonPhrase(), message, path,
                errors);
    }

    /** Ancienne signature, conservée le temps de migrer le gestionnaire d'erreurs. */
    public static ErrorResponse of(int status, String error, String message, String path) {
        return new ErrorResponse(LocalDateTime.now(), status, error, message, path, null);
    }

    /** Ancienne signature, conservée le temps de migrer le gestionnaire d'erreurs. */
    public static ErrorResponse of(int status, String error, String message, String path, List<String> errors) {
        return new ErrorResponse(LocalDateTime.now(), status, error, message, path, errors);
    }
}
