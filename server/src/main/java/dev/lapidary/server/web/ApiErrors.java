package dev.lapidary.server.web;

import dev.lapidary.server.game.GameNotFoundException;
import dev.lapidary.server.game.ServerFullException;
import dev.lapidary.server.game.TooManyGamesException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Turns the game's exceptions into problem details with a message for the player. */
@RestControllerAdvice
class ApiErrors {

    @ExceptionHandler
    ProblemDetail notFound(GameNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "No such game", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail full(ServerFullException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Server full", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail tooMany(TooManyGamesException e) {
        return problem(HttpStatus.TOO_MANY_REQUESTS, "Too many games", e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail invalid(IllegalArgumentException e) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid game", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
