package io.github.megocs.waypoint.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What an error looks like to a caller: Spring's {@code ProblemDetail} with this API's extension
 * spelled out. Only there to be documented; errors are written by {@link ApiExceptionHandler}.
 */
@Schema(description = "An RFC 9457 problem detail")
record Problem(
    URI type,
    String title,
    int status,
    String detail,
    URI instance,
    @Schema(description = "The rejected fields; only present when validation failed")
        @Nullable List<ApiExceptionHandler.FieldViolation> errors) {}
