package io.github.megocs.waypoint.learner;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.Range;

record UpdateLearnerRequest(
    @NotBlank @Size(max = Learner.MAX_NAME_LENGTH) String displayName,
    @NotNull @Range(min = Learner.MIN_WEEKLY_HOURS, max = Learner.MAX_WEEKLY_HOURS)
        Integer weeklyHours) {}
