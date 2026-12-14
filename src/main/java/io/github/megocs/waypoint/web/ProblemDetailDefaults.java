package io.github.megocs.waypoint.web;

import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Completes every problem detail with the members Spring leaves out when nobody sets them: the
 * default type and the address the problem occurred at. Done where bodies are written, so that it
 * covers Spring's own web exceptions as well as the domain's.
 */
@RestControllerAdvice
class ProblemDetailDefaults implements ResponseBodyAdvice<Object> {

  private static final URI NO_SPECIFIC_TYPE = URI.create("about:blank");

  @Override
  public boolean supports(
      MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
    // An error handler may declare any type (ResponseEntity<Object>), so only the body can tell.
    return true;
  }

  @Override
  public @Nullable Object beforeBodyWrite(
      @Nullable Object body,
      MethodParameter returnType,
      MediaType selectedContentType,
      Class<? extends HttpMessageConverter<?>> selectedConverterType,
      ServerHttpRequest request,
      ServerHttpResponse response) {
    if (body instanceof ProblemDetail problem) {
      if (problem.getType() == null) {
        problem.setType(NO_SPECIFIC_TYPE);
      }
      if (problem.getInstance() == null) {
        problem.setInstance(URI.create(request.getURI().getRawPath()));
      }
    }
    return body;
  }
}
