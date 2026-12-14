package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.gap.Effort;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The guidance every step starts with: generic to the level, specific only in naming the skill.
 * Always available, so a path is complete and usable before, and without, any LLM tailoring.
 */
@Component
public class StandardGuidance {

  public StepGuidance forStep(Skill skill, Proficiency toLevel, Effort effort) {
    String name = skill.name();
    String transferNote = effort.transfer() == null ? null : effort.transfer().note();
    return switch (toLevel) {
      case BEGINNER ->
          new StepGuidance(
              StepGuidance.Source.RULES,
              List.of(
                  "Set up a working %s environment and run a first example".formatted(name),
                  "Learn the core concepts and vocabulary of %s".formatted(name),
                  "Read a small, well-regarded %s codebase or sample".formatted(name)),
              "Build a small exercise that uses %s from start to finish.".formatted(name),
              "You can build something small with %s without following a tutorial.".formatted(name),
              transferNote);
      case INTERMEDIATE ->
          new StepGuidance(
              StepGuidance.Source.RULES,
              List.of(
                  "Use %s for a realistic task with tests and error handling".formatted(name),
                  "Learn the idioms and conventions experienced %s users follow".formatted(name),
                  "Practise debugging and reading %s errors".formatted(name)),
              "Build one feature with %s the way you would at work: reviewed, tested, documented."
                  .formatted(name),
              "You can deliver routine work with %s on your own and explain your choices."
                  .formatted(name),
              transferNote);
      case ADVANCED ->
          new StepGuidance(
              StepGuidance.Source.RULES,
              List.of(
                  "Understand how %s works underneath and where it performs badly".formatted(name),
                  "Compare design alternatives in %s and their trade-offs".formatted(name),
                  "Review other people's %s work and justify your feedback".formatted(name)),
              "Design and build something non-trivial with %s, then measure and improve it."
                  .formatted(name),
              "You make sound design decisions with %s and others ask you for review."
                  .formatted(name),
              transferNote);
      case EXPERT ->
          new StepGuidance(
              StepGuidance.Source.RULES,
              List.of(
                  "Master the hard corners of %s: internals, failure modes, limits".formatted(name),
                  "Set standards and teach %s to others".formatted(name),
                  "Follow where %s is heading and judge new developments".formatted(name)),
              "Lead a demanding piece of work in %s and write up what you learned.".formatted(name),
              "You are the person others rely on for the hardest %s problems.".formatted(name),
              transferNote);
      case NONE -> throw new IllegalArgumentException("There is no step towards NONE");
    };
  }
}
