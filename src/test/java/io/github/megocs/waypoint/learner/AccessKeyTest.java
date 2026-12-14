package io.github.megocs.waypoint.learner;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class AccessKeyTest {

  private static final SecureRandom RANDOM = new SecureRandom();

  @Test
  void hasTheDocumentedFormat() {
    assertThat(AccessKey.generate(RANDOM).value()).matches("wp_[A-Za-z0-9_-]{43}");
  }

  @Test
  void isDifferentEveryTime() {
    assertThat(Stream.generate(() -> AccessKey.generate(RANDOM)).limit(100))
        .doesNotHaveDuplicates();
  }

  @Test
  void isHashedWithSha256() {
    // The test vector for "abc" in FIPS 180-2.
    assertThat(new AccessKey("abc").sha256())
        .asHexString()
        .isEqualToIgnoringCase("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }

  @Test
  void doesNotShowWhenPrinted() {
    AccessKey key = AccessKey.generate(RANDOM);

    assertThat(new LearnerRegistration.Registered(key, LearnerFixture.learner().build()).toString())
        .contains("hidden")
        .doesNotContain(key.value());
  }
}
