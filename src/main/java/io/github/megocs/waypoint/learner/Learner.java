package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * A learner's profile: who they are, what they know, what they are aiming for and which skills that
 * aim requires. The aggregate root for everything a learner states about themselves.
 */
public final class Learner {

  public static final int MAX_NAME_LENGTH = 100;
  public static final int MIN_WEEKLY_HOURS = 1;
  public static final int MAX_WEEKLY_HOURS = 80;

  private final UUID id;
  private final int version;
  private final Instant createdAt;
  private String displayName;
  private int weeklyHours;
  private final Map<Integer, LearnerSkill> skills = new TreeMap<>();
  private final Map<Integer, Requirement> requirements = new LinkedHashMap<>();
  private @Nullable Goal goal;
  private @Nullable GoalAnalysis goalAnalysis;

  private Learner(UUID id, int version, Instant createdAt, String displayName, int weeklyHours) {
    this.id = id;
    this.version = version;
    this.createdAt = createdAt;
    this.displayName = validName(displayName);
    this.weeklyHours = validWeeklyHours(weeklyHours);
  }

  /** A new learner with an empty profile. */
  public static Learner register(UUID id, String displayName, int weeklyHours, Instant now) {
    return new Learner(id, 0, now, displayName, weeklyHours);
  }

  /** Rebuilds a learner from stored state. */
  public static Learner restore(
      UUID id,
      int version,
      Instant createdAt,
      String displayName,
      int weeklyHours,
      Collection<LearnerSkill> skills,
      @Nullable Goal goal,
      @Nullable GoalAnalysis goalAnalysis,
      Collection<Requirement> requirements) {
    var learner = new Learner(id, version, createdAt, displayName, weeklyHours);
    skills.forEach(skill -> learner.skills.put(skill.skillId(), skill));
    requirements.forEach(
        requirement -> learner.requirements.put(requirement.skillId(), requirement));
    learner.goal = goal;
    learner.goalAnalysis = goalAnalysis;
    return learner;
  }

  public void rename(String newName) {
    this.displayName = validName(newName);
  }

  public void commitWeeklyHours(int hours) {
    this.weeklyHours = validWeeklyHours(hours);
  }

  /** Records or updates a skill in the profile. */
  public void rate(LearnerSkill skill) {
    skills.put(skill.skillId(), skill);
  }

  /**
   * Raises a skill to {@code level} because the learner demonstrated it by finishing a step. Never
   * lowers a level and keeps the recorded experience.
   */
  public void reach(int skillId, Proficiency level) {
    skills.merge(
        skillId,
        new LearnerSkill(skillId, level, BigDecimal.ZERO),
        (current, reached) -> current.level().isAtLeast(level) ? current : current.atLevel(level));
  }

  /** Removes a skill from the profile; returns whether it was there. */
  public boolean forget(int skillId) {
    return skills.remove(skillId) != null;
  }

  /** Sets the goal and replaces all requirements with the ones derived for it. */
  public void pursue(Goal newGoal, GoalAnalysis analysis, Collection<Requirement> derived) {
    this.goal = newGoal;
    this.goalAnalysis = analysis;
    requirements.clear();
    derived.forEach(requirement -> requirements.put(requirement.skillId(), requirement));
  }

  /** Adds a requirement, or replaces the one for the same skill. Needs a goal to attach to. */
  public void require(Requirement requirement) {
    requireGoal();
    requirements.put(requirement.skillId(), requirement);
  }

  /**
   * Adds the foundations that a requirement brings along. A foundation that is already there is
   * raised when it is too low; explicit requirements are left alone.
   */
  public void requireFoundations(Collection<Requirement> foundations) {
    requireGoal();
    foundations.forEach(foundation ->
        requirements.merge(foundation.skillId(), foundation, Requirement::orStrongerFoundation));
  }

  /** Drops the requirement for a skill; returns whether there was one. */
  public boolean waive(int skillId) {
    return requirements.remove(skillId) != null;
  }

  private void requireGoal() {
    if (goal == null) {
      throw new IllegalStateException("Set a goal before changing what it requires");
    }
  }

  /** The level the learner has stated for a skill, {@code NONE} when it is not in the profile. */
  public Proficiency statedLevel(int skillId) {
    LearnerSkill skill = skills.get(skillId);
    return skill == null ? Proficiency.NONE : skill.level();
  }

  /** Stated level per skill id, for every skill in the profile. */
  public Map<Integer, Proficiency> statedLevels() {
    return skills.values().stream()
        .collect(Collectors.toUnmodifiableMap(LearnerSkill::skillId, LearnerSkill::level));
  }

  public UUID id() {
    return id;
  }

  /** The stored version this instance was loaded at; used for optimistic locking. */
  public int version() {
    return version;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public String displayName() {
    return displayName;
  }

  public int weeklyHours() {
    return weeklyHours;
  }

  public Collection<LearnerSkill> skills() {
    return Collections.unmodifiableCollection(skills.values());
  }

  public Optional<Goal> goal() {
    return Optional.ofNullable(goal);
  }

  public Optional<GoalAnalysis> goalAnalysis() {
    return Optional.ofNullable(goalAnalysis);
  }

  public Collection<Requirement> requirements() {
    return Collections.unmodifiableCollection(requirements.values());
  }

  public Optional<Requirement> requirementFor(int skillId) {
    return Optional.ofNullable(requirements.get(skillId));
  }

  private static String validName(String name) {
    String trimmed = name.strip();
    if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
      throw new IllegalArgumentException(
          "A name must have 1 to %d characters".formatted(MAX_NAME_LENGTH));
    }
    return trimmed;
  }

  private static int validWeeklyHours(int hours) {
    if (hours < MIN_WEEKLY_HOURS || hours > MAX_WEEKLY_HOURS) {
      throw new IllegalArgumentException(
          "Weekly hours must be between %d and %d".formatted(MIN_WEEKLY_HOURS, MAX_WEEKLY_HOURS));
    }
    return hours;
  }
}
