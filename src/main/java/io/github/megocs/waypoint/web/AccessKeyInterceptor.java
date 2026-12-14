package io.github.megocs.waypoint.web;

import io.github.megocs.waypoint.learner.AccessKey;
import io.github.megocs.waypoint.learner.AccessKeys;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPattern.PathMatchInfo;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Lets a request for a learner's data through only if it carries that learner's access key.
 *
 * <p>An interceptor instead of Spring Security on purpose: "the holder of this learner's key" is
 * the only rule there is. There are no users, roles, sessions or login, so a security filter chain
 * would mostly consist of configuration that switches its features off.
 *
 * <p>It covers paths, not controllers, so a new endpoint below a learner is protected without
 * anyone having to remember it.
 */
class AccessKeyInterceptor implements HandlerInterceptor {

  /** The path of a learner; everything at or below it needs their key. */
  static final String LEARNER = "/api/v1/learners/{learnerId}";

  static final String LEARNER_AND_BELOW = LEARNER + "/**";

  private static final PathPattern PROTECTED =
      PathPatternParser.defaultInstance.parse(LEARNER_AND_BELOW);

  private static final Pattern BEARER =
      Pattern.compile("Bearer +(?<credential>\\S.*)", Pattern.CASE_INSENSITIVE);

  private final AccessKeys accessKeys;

  AccessKeyInterceptor(AccessKeys accessKeys) {
    this.accessKeys = accessKeys;
  }

  @Override
  public boolean preHandle(
      HttpServletRequest request, HttpServletResponse response, Object handler) {
    AccessKey presented = bearerCredential(request.getHeader(HttpHeaders.AUTHORIZATION));
    accessKeys.verify(learnerId(request), presented);
    return true;
  }

  private static AccessKey bearerCredential(@Nullable String authorization) {
    if (authorization != null) {
      Matcher bearer = BEARER.matcher(authorization);
      if (bearer.matches()) {
        return new AccessKey(bearer.group("credential"));
      }
    }
    throw new MissingAccessKeyException();
  }

  /**
   * Reads the id from the path itself: the variables of the matched handler depend on what its
   * controller calls them, and a path that no controller handles has none.
   */
  private static UUID learnerId(HttpServletRequest request) {
    PathMatchInfo match =
        PROTECTED.matchAndExtract(
            ServletRequestPathUtils.getParsedRequestPath(request).pathWithinApplication());
    if (match == null) {
      throw new IllegalStateException("Registered for a path that is not a learner's");
    }
    try {
      return UUID.fromString(match.getUriVariables().get("learnerId"));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("The learner id in the path is not a UUID.", e);
    }
  }
}
