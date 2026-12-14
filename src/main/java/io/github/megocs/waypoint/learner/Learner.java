package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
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
  private final Set<Integer> waivedSkills = new TreeSet<>();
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
      Collection<Requirement> requirements,
      Collection<Integer> waivedSkills) {
    var learner = new Learner(id, version, createdAt, displayName, weeklyHours);
    skills.forEach(skill -> learner.skills.put(skill.skillId(), skill));
    requirements.forEach(
        requirement -> learner.requirements.put(requirement.skillId(), requirement));
    learner.waivedSkills.addAll(waivedSkills);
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

  /**
   * Sets the goal and replaces the requirements with the ones derived for it. Setting the goal the
   * learner already has only retries its interpretation, so what they decided themselves stands:
   * manual requirements win over derived ones, and waived skills stay out.
   */
  public void pursue(Goal newGoal, GoalAnalysis analysis, Collection<Requirement> derived) {
    if (!pursues(newGoal)) {
      requirements.clear();
      waivedSkills.clear();
    }
    List<Requirement> manual = manualRequirements();
    this.goal = newGoal;
    this.goalAnalysis = analysis;
    requirements.clear();
    derived.forEach(requirement -> requirements.put(requirement.skillId(), requirement));
    manual.forEach(requirement -> requirements.put(requirement.skillId(), requirement));
    requirements.keySet().removeAll(waivedSkills);
  }

  /** Whether this is the goal the learner already has. */
  public boolean pursues(Goal candidate) {
    return candidate.equals(goal);
  }

  /** Adds a requirement, or replaces the one for the same skill. Needs a goal to attach to. */
  public void require(Requirement requirement) {
    requireGoal();
    waivedSkills.remove(requirement.skillId());
    requirements.put(requirement.skillId(), requirement);
  }

  /**
   * Adds the foundations that a requirement brings along, also those the learner waived before. A
   * foundation that is already there is raised when it is too low; explicit requirements are left
   * alone.
   */
  public void requireFoundations(Collection<Requirement> foundations) {
    requireGoal();
    foundations.forEach(foundation -> {
      waivedSkills.remove(foundation.skillId());
      requirements.merge(foundation.skillId(), foundation, Requirement::orStrongerFoundation);
    });
  }

  /**
   * Drops the requirement for a skill and remembers that the learner did not want it, until they
   * require it again or choose another goal.
   *
   * @return whether there was such a requirement
   */
  public boolean waive(int skillId) {
    boolean required = requirements.remove(skillId) != null;
    if (required) {
      waivedSkills.add(skillId);
    }
    return required;
  }

  /**
   * Re-derives foundations after a requirement that may have brought them along is gone. One that
   * the remaining requirements still need takes the level and reason it has now; one that nothing
   * needs any more goes, without counting as removed by the learner. Skills that are required in
   * their own right are left alone.
   *
   * @param skillIds the foundations to look at again
   * @param stillNeeded the foundations of everything that is still required
   */
  public void settleFoundations(Collection<Integer> skillIds, Collection<Requirement> stillNeeded) {
    Map<Integer, Requirement> needed =
        stillNeeded.stream()
            .filter(Learner::isFoundation)
            .collect(Collectors.toMap(Requirement::skillId, Function.identity()));
    for (int skillId : skillIds) {
      Requirement current = requirements.get(skillId);
      if (current == null || !isFoundation(current)) {
        continue;
      }
      Requirement now = needed.get(skillId);
      if (now == null) {
        requirements.remove(skillId);
      } else {
        requirements.put(skillId, now);
      }
    }
  }

  private static boolean isFoundation(Requirement requirement) {
    return requirement.origin() == RequirementOrigin.PREREQUISITE;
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

  /** What the goal or the learner asked for, without the foundations that came along. */
  public List<Requirement> statedRequirements() {
    return requirements.values().stream()
        .filter(requirement -> !isFoundation(requirement))
        .toList();
  }

  /** The requirements the learner set themselves. */
  public List<Requirement> manualRequirements() {
    return requirements.values().stream()
        .filter(requirement -> requirement.origin() == RequirementOrigin.MANUAL)
        .toList();
  }

  /** Skills the learner removed from what the current goal requires. */
  public Set<Integer> waivedSkills() {
    return Collections.unmodifiableSet(waivedSkills);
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
