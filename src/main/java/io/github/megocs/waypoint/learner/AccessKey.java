package io.github.megocs.waypoint.learner;

import com.fasterxml.jackson.annotation.JsonValue;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * The secret that opens one learner's data. Also wraps whatever a caller presents as a key, and
 * does not judge its format: text that could never be a key is simply not the right one.
 *
 * <p>Prints as a placeholder, because frameworks log the objects they handle at debug level. Only
 * {@link #value} and JSON contain the secret.
 */
public record AccessKey(String value) {

  /** Lets people and secret scanners recognise a leaked key for what it is. */
  private static final String PREFIX = "wp_";

  private static final int RANDOM_BYTES = 32;

  static AccessKey generate(SecureRandom random) {
    var secret = new byte[RANDOM_BYTES];
    random.nextBytes(secret);
    return new AccessKey(PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
  }

  @Override
  @JsonValue
  public String value() {
    return value;
  }

  byte[] sha256() {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform supports SHA-256", e);
    }
  }

  @Override
  public String toString() {
    return "AccessKey[hidden]";
  }
}
