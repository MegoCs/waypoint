package io.github.megocs.waypoint.learner;

import java.util.UUID;

/**
 * Published, inside the changing transaction, whenever a learner's skills, goal or requirements
 * change. Lets the learning path follow the profile without the profile knowing about paths.
 *
 * @param reason what changed, phrased for the learner; it ends up in the path's change history
 * @param adviceOutdated whether advice written before the change can no longer be trusted, because
 *     the learner pursues a different goal now or knows less than the advice builds on
 */
public record LearnerChanged(UUID learnerId, String reason, boolean adviceOutdated) {}
