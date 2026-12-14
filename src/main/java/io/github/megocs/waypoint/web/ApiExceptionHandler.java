package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.learner.LearnerNotFoundException;
import io.github.megocs.waypoint.learner.StaleLearnerException;
import io.github.megocs.waypoint.path.PathNotFoundException;
import io.github.megocs.waypoint.path.StepNotFoundException;
import io.github.megocs.waypoint.skill.UnknownSkillException;
import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;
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
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.ValueInstantiationException;

/**
 * Turns every exception into an RFC 9457 problem detail. Domain exceptions carry messages written
 * for the learner, so those are passed on; anything unforeseen is logged and answered without
 * detail.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  private static final URI NO_SPECIFIC_TYPE = URI.create("about:blank");

  /** One rejected field, named by its path in the request body, such as {@code skills[0].level}. */
  record FieldProblem(String field, String message) {}

  @ExceptionHandler({
    LearnerNotFoundException.class,
    PathNotFoundException.class,
    StepNotFoundException.class,
    UnknownSkillException.class
  })
  @Nullable ResponseEntity<Object> notFound(RuntimeException e, WebRequest request) {
    return respond(e, HttpStatus.NOT_FOUND, e.getMessage(), request);
  }

  @ExceptionHandler({GoalRequiredException.class, StaleLearnerException.class})
  @Nullable ResponseEntity<Object> conflict(RuntimeException e, WebRequest request) {
    return respond(e, HttpStatus.CONFLICT, e.getMessage(), request);
  }

  /** Two requests raced and the database let only one of them win. */
  @ExceptionHandler({DuplicateKeyException.class, ConcurrencyFailureException.class})
  @Nullable ResponseEntity<Object> concurrentModification(RuntimeException e, WebRequest request) {
    log.info("Request lost a race with another one: {}", e.getMessage());
    return respond(
        e,
        HttpStatus.CONFLICT,
        "Another request changed this at the same time. Reload and try again.",
        request);
  }

  /** The domain rejected a value that passed the request's own constraints. */
  @ExceptionHandler
  @Nullable ResponseEntity<Object> rejectedByDomain(
      IllegalArgumentException e, WebRequest request) {
    return respond(e, HttpStatus.BAD_REQUEST, e.getMessage(), request);
  }

  @ExceptionHandler
  @Nullable ResponseEntity<Object> unexpected(Exception e, WebRequest request) {
    log.error("Unexpected failure while handling a request", e);
    return respond(
        e,
        HttpStatus.INTERNAL_SERVER_ERROR,
        "Something went wrong on our side. Try again later.",
        request);
  }

  private @Nullable ResponseEntity<Object> respond(
      Exception e, HttpStatus status, @Nullable String detail, WebRequest request) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    return handleExceptionInternal(e, problem, new HttpHeaders(), status, request);
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldProblem> problems =
        e.getFieldErrors().stream()
            .map(error -> new FieldProblem(error.getField(), error.getDefaultMessage()))
            .toList();
    return handleExceptionInternal(e, invalidFields(problems), headers, status, request);
  }

  /**
   * A value of the wrong type, such as an unknown enum constant, fails while the body is read and
   * so never reaches validation. To the caller it is the same kind of mistake, hence the same
   * shape.
   */
  @Override
  protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException e,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail problem =
        switch (e.getCause()) {
          case MismatchedInputException mismatch when !mismatch.getPath().isEmpty() ->
              invalidFields(
                  List.of(new FieldProblem(fieldPath(mismatch), "is not an accepted value")));
          case ValueInstantiationException rejected
              when rejected.getCause() instanceof IllegalArgumentException reason ->
              ProblemDetail.forStatusAndDetail(status, reason.getMessage());
          case null, default ->
              ProblemDetail.forStatusAndDetail(
                  status, "The request body is missing or is not the JSON this endpoint expects.");
        };
    return handleExceptionInternal(e, problem, headers, status, request);
  }

  private static ProblemDetail invalidFields(List<FieldProblem> problems) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST, "The request has invalid or missing fields.");
    problem.setProperty("errors", problems);
    return problem;
  }

  private static String fieldPath(JacksonException e) {
    return e.getPath().stream()
        .map(reference ->
            reference.getPropertyName() == null
                ? "[%d]".formatted(reference.getIndex())
                : "." + reference.getPropertyName())
        .collect(Collectors.joining())
        .replaceFirst("^\\.", "");
  }

  /**
   * Every response passes through here, including those to exceptions Spring MVC handles itself.
   */
  @Override
  protected ResponseEntity<Object> createResponseEntity(
      @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (body instanceof ProblemDetail problem) {
      if (problem.getType() == null) {
        problem.setType(NO_SPECIFIC_TYPE);
      }
      if (problem.getInstance() == null && request instanceof ServletWebRequest servletRequest) {
        problem.setInstance(URI.create(servletRequest.getRequest().getRequestURI()));
      }
    }
    return super.createResponseEntity(body, headers, status, request);
  }
}
