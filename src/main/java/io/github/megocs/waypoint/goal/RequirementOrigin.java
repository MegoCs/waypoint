package io.github.megocs.waypoint.goal;

/** Who decided that a skill belongs to the goal. Shown to the learner so nothing is unexplained. */
public enum RequirementOrigin {
  /** Proposed by the LLM and accepted by the validator. */
  AGENT,
  /** Derived by the rule-based interpreter (the fallback when the LLM is unavailable). */
  RULES,
  /** Taken from a goal template the learner picked. */
  TEMPLATE,
  /** Added by the learner. */
  MANUAL,
  /** A foundation of another required skill, added from the skill graph. */
  PREREQUISITE
}
