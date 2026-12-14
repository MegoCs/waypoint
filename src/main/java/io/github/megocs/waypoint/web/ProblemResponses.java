package io.github.megocs.waypoint.web;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * Documents the errors of every endpoint. {@link ApiExceptionHandler} treats them all alike, so
 * which errors an endpoint can answer with follows from its shape; repeating that in annotations on
 * each controller method would only give it a chance to be wrong.
 */
@Component
class ProblemResponses implements OpenApiCustomizer {

  private enum Reusable {
    BAD_REQUEST("400", "BadRequest", "The request is malformed or a value in it was rejected"),
    UNAUTHORIZED("401", "Unauthorized", "The request carries no access key") {
      @Override
      ApiResponse definition() {
        return super.definition()
            .addHeaderObject(
                HttpHeaders.WWW_AUTHENTICATE,
                new Header().description("Always Bearer").schema(new StringSchema()));
      }
    },
    FORBIDDEN("403", "Forbidden", "The access key is not this learner's key"),
    NOT_FOUND("404", "NotFound", "Something the request refers to does not exist"),
    CONFLICT("409", "Conflict", "The learner has no goal yet, or was changed by another request"),
    TOO_MANY_REQUESTS("429", "TooManyRequests", "Too many learners registered within a minute") {
      @Override
      ApiResponse definition() {
        return super.definition()
            .addHeaderObject(
                HttpHeaders.RETRY_AFTER,
                new Header().description("Seconds to wait").schema(new IntegerSchema()));
      }
    };

    private final String status;
    private final String name;
    private final String description;

    Reusable(String status, String name, String description) {
      this.status = status;
      this.name = name;
      this.description = description;
    }

    ApiResponse definition() {
      var problem = new Schema<>().$ref("#/components/schemas/Problem");
      return new ApiResponse()
          .description(description)
          .content(
              new Content()
                  .addMediaType("application/problem+json", new MediaType().schema(problem)));
    }

    private void addTo(Operation operation) {
      operation
          .getResponses()
          .addApiResponse(status, new ApiResponse().$ref("#/components/responses/" + name));
    }
  }

  @Override
  public void customise(OpenAPI api) {
    ModelConverters.getInstance(true)
        .readAll(Problem.class)
        .forEach(api.getComponents()::addSchemas);
    for (Reusable response : Reusable.values()) {
      api.getComponents().addResponses(response.name, response.definition());
    }
    api.getPaths()
        .forEach((path, item) ->
            item.readOperationsMap()
                .forEach((method, operation) -> addProblems(path, method, operation)));
  }

  private static void addProblems(String path, HttpMethod method, Operation operation) {
    boolean hasBody = operation.getRequestBody() != null;
    boolean refersById = path.contains("{");
    if (hasBody || refersById) {
      Reusable.BAD_REQUEST.addTo(operation);
    }
    boolean registers = method == HttpMethod.POST && path.equals("/api/v1/learners");
    // Registering a learner names skills by id in its body.
    if (refersById || registers) {
      Reusable.NOT_FOUND.addTo(operation);
    }
    if (registers) {
      Reusable.TOO_MANY_REQUESTS.addTo(operation);
    }
    boolean needsKey = path.startsWith(AccessKeyInterceptor.LEARNER);
    if (needsKey) {
      Reusable.UNAUTHORIZED.addTo(operation);
      Reusable.FORBIDDEN.addTo(operation);
    }
    // Changes can lose a race; reading conflicts only where there is nothing to read without a
    // goal.
    boolean readsGap = path.equals(AccessKeyInterceptor.LEARNER + "/gap");
    if (needsKey && (method != HttpMethod.GET || readsGap)) {
      Reusable.CONFLICT.addTo(operation);
    }
  }
}
