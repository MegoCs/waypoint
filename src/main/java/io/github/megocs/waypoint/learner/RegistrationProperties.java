package io.github.megocs.waypoint.learner;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of learner registration ({@code waypoint.registration.*}).
 *
 * @param limitPerMinute how many learners may register per minute, all callers together
 */
@Validated
@ConfigurationProperties("waypoint.registration")
record RegistrationProperties(@Min(1) @DefaultValue("60") int limitPerMinute) {}
