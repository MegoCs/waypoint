package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.learner.LearnerNotFoundException;
import io.github.megocs.waypoint.learner.RegistrationLimitException;
import io.github.megocs.waypoint.learner.StaleLearnerException;
import io.github.megocs.waypoint.learner.WrongAccessKeyException;
import io.github.megocs.waypoint.path.PathNotFoundException;
import io.github.megocs.waypoint.path.StepNotFoundException;
import io.github.megocs.waypoint.skill.UnknownSkillException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.ValueInstantiationException;

/**
 * Turns every failure into an RFC 9457 problem detail. Spring's own web exceptions are handled by
 * the base class; this adds the domain's exceptions, field errors for validation failures, and a
 * last resort that never leaks internals.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  /** One rejected field of a request. */
  record FieldViolation(String field, String message) {}

  @ExceptionHandler({
    LearnerNotFoundException.class,
    PathNotFoundException.class,
    StepNotFoundException.class,
    UnknownSkillException.class
  })
  ProblemDetail notFound(RuntimeException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(MissingAccessKeyException.class)
  ResponseEntity<ProblemDetail> accessKeyMissing(MissingAccessKeyException e) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage()));
  }

  @ExceptionHandler(WrongAccessKeyException.class)
  ProblemDetail accessKeyWrong(WrongAccessKeyException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
  }

  @ExceptionHandler(RegistrationLimitException.class)
  ResponseEntity<ProblemDetail> tooManyRegistrations(RegistrationLimitException e) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfter().toSeconds()))
        .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage()));
  }

  @ExceptionHandler(GoalRequiredException.class)
  ProblemDetail goalRequired(GoalRequiredException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler({
    StaleLearnerException.class,
    ConcurrencyFailureException.class,
    DuplicateKeyException.class
  })
  ProblemDetail concurrentModification(RuntimeException e) {
    log.info("Concurrent modification rejected: {}", e.getMessage());
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.CONFLICT,
        "This was changed by another request at the same time. Reload and try again.");
  }

  /** Domain objects validate themselves and say what is wrong in terms the caller can act on. */
  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail rejectedByDomain(IllegalArgumentException e) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail unexpected(Exception e) {
    log.error("Unhandled exception", e);
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side. Please try again.");
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldViolation> violations =
        Stream.concat(
                ex.getBindingResult().getFieldErrors().stream()
                    .map(error ->
                        new FieldViolation(error.getField(), message(error.getDefaultMessage()))),
                ex.getBindingResult().getGlobalErrors().stream()
                    .map(error ->
                        new FieldViolation(
                            error.getObjectName(), message(error.getDefaultMessage()))))
            .toList();
    return handleExceptionInternal(ex, invalidFields(violations), headers, status, request);
  }

  private static ProblemDetail invalidFields(List<FieldViolation> violations) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, "The request is not valid. See errors for the fields to fix.");
    problem.setProperty("errors", violations);
    return problem;
  }

  /**
   * A value of the wrong type, such as an unknown enum constant, fails while the body is read and
   * so never reaches validation. To the caller it is the same kind of mistake, hence the same
   * shape.
   */
  @Override
  protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail problem =
        switch (ex.getCause()) {
          case MismatchedInputException mismatch when !mismatch.getPath().isEmpty() ->
              invalidFields(
                  List.of(new FieldViolation(fieldPath(mismatch), "is not an accepted value")));
          case ValueInstantiationException rejected
              when rejected.getCause() instanceof IllegalArgumentException reason ->
              rejectedByDomain(reason);
          case null, default ->
              ProblemDetail.forStatusAndDetail(
                  status, "The request body is missing or is not the JSON this endpoint expects.");
        };
    return handleExceptionInternal(ex, problem, headers, status, request);
  }

  /** The path of a field as Bean Validation writes it, such as {@code skills[0].level}. */
  private static String fieldPath(JacksonException ex) {
    return ex.getPath().stream()
        .map(reference ->
            reference.getPropertyName() == null
                ? "[%d]".formatted(reference.getIndex())
                : "." + reference.getPropertyName())
        .collect(Collectors.joining())
        .replaceFirst("^\\.", "");
  }

  private static String message(@Nullable String defaultMessage) {
    return defaultMessage == null ? "is not valid" : defaultMessage;
  }
}
