package io.github.megocs.waypoint.learner;

import java.util.UUID;

/**
 * Published, inside the changing transaction, whenever a learner's skills, goal or requirements
 * change. Lets the learning path follow the profile without the profile knowing about paths.
 *
 * @param reason what changed, phrased for the learner; it ends up in the path's change history
 */
public record LearnerChanged(UUID learnerId, String reason) {}
