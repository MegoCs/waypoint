package io.github.megocs.waypoint.learner;

import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalCatalog;
import io.github.megocs.waypoint.goal.GoalInterpretation;
import io.github.megocs.waypoint.goal.GoalInterpreter;
import io.github.megocs.waypoint.goal.GoalTemplate;
import io.github.megocs.waypoint.goal.Prerequisites;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Use cases around a learner's profile, goal and requirements. */
@Service
public class LearnerService {

  private final LearnerRepository learners;
  private final SkillGraph graph;
  private final GoalInterpreter interpreter;
  private final GoalCatalog catalog;
  private final ApplicationEventPublisher events;
  private final TransactionOperations transaction;
  private final Clock clock;

  LearnerService(
      LearnerRepository learners,
      SkillGraph graph,
      GoalInterpreter interpreter,
      GoalCatalog catalog,
      ApplicationEventPublisher events,
      TransactionOperations transaction,
      Clock clock) {
    this.learners = learners;
    this.graph = graph;
    this.interpreter = interpreter;
    this.catalog = catalog;
    this.events = events;
    this.transaction = transaction;
    this.clock = clock;
  }

  public Learner register(String displayName, int weeklyHours, Collection<LearnerSkill> skills) {
    skills.forEach(skill -> graph.get(skill.skillId()));
    var learner = Learner.register(UUID.randomUUID(), displayName, weeklyHours, Instant.now(clock));
    skills.forEach(learner::rate);
    return transaction.execute(status -> {
      learners.insert(learner);
      return load(learner.id());
    });
  }

  public Learner get(UUID learnerId) {
    return transaction.execute(status -> load(learnerId));
  }

  public Learner updateProfile(UUID learnerId, String displayName, int weeklyHours) {
    // Availability changes the schedule but not the steps, so no LearnerChanged is published.
    return change(
        learnerId,
        learner -> {
          learner.rename(displayName);
          learner.commitWeeklyHours(weeklyHours);
        });
  }

  public Learner rateSkill(UUID learnerId, LearnerSkill rating) {
    Skill skill = graph.get(rating.skillId());
    return change(
        learnerId,
        learner -> learner.rate(rating),
        "Profile updated: %s is now %s".formatted(skill.name(), rating.level().label()));
  }

  public Learner forgetSkill(UUID learnerId, int skillId) {
    Skill skill = graph.get(skillId);
    return change(
        learnerId,
        learner -> learner.forget(skillId),
        "Profile updated: %s removed".formatted(skill.name()));
  }

  /**
   * Sets a free-text goal and derives what it requires. Interpretation may call an LLM and take
   * seconds, so it runs before the transaction that stores its result, not inside it.
   */
  public Learner setGoal(UUID learnerId, Goal goal) {
    Learner snapshot = get(learnerId);
    GoalInterpretation interpretation = interpreter.interpret(goal, snapshot.statedLevels());
    return pursue(learnerId, goal, interpretation);
  }

  /** Sets a goal from a template; deterministic, no interpretation needed. */
  public Learner setGoalFromTemplate(UUID learnerId, String templateId) {
    GoalTemplate template =
        catalog
            .find(templateId)
            .orElseThrow(() ->
                new IllegalArgumentException("There is no goal template '" + templateId + "'"));
    var analysis =
        new GoalAnalysis(
            GoalAnalysis.Source.TEMPLATE,
            "Requirements taken from the \"%s\" template.".formatted(template.title()),
            null);
    return pursue(
        learnerId,
        template.toGoal(),
        new GoalInterpretation(template.toRequirements(RequirementOrigin.TEMPLATE), analysis));
  }

  private Learner pursue(UUID learnerId, Goal goal, GoalInterpretation interpretation) {
    return transaction.execute(status -> {
      Learner learner = load(learnerId);
      AdviceBasis before = AdviceBasis.of(learner);
      learner.pursue(
          goal,
          interpretation.analysis(),
          withFoundations(learner, goal, interpretation.requirements()));
      learners.update(learner);
      announce(learner, "Goal set: " + goal.title(), before);
      return load(learnerId);
    });
  }

  /**
   * Adds the foundations of everything the goal will require. That includes what the learner added
   * by hand when the goal stays the same, because those requirements are kept.
   */
  private List<Requirement> withFoundations(Learner learner, Goal goal, List<Requirement> derived) {
    if (!learner.pursues(goal)) {
      return Prerequisites.expand(derived, graph);
    }
    // A skill the learner removed must not bring its foundations back either.
    Set<Integer> waived = learner.waivedSkills();
    Stream<Requirement> wanted =
        derived.stream().filter(requirement -> !waived.contains(requirement.skillId()));
    return Prerequisites.expand(
        Stream.concat(wanted, learner.manualRequirements().stream()).toList(), graph);
  }

  /** Adds a skill to what the goal requires, or changes the level it requires. */
  public Learner requireSkill(UUID learnerId, int skillId, Proficiency targetLevel) {
    Skill skill = graph.get(skillId);
    var requirement =
        new Requirement(skillId, targetLevel, RequirementOrigin.MANUAL, "Added by you");
    return change(
        learnerId,
        learner -> {
          requireGoal(learner);
          learner.require(requirement);
          // Expands this skill alone: a foundation the learner removed only comes back if this
          // skill needs it.
          learner.requireFoundations(Prerequisites.expand(List.of(requirement), graph));
        },
        "Requirement set: %s at %s".formatted(skill.name(), targetLevel.label()));
  }

  /**
   * Removes a skill from what the goal requires, and with it the foundations that only this skill
   * needed. Leaving them would keep hours in the plan for a reason that no longer exists.
   */
  public Learner waiveSkill(UUID learnerId, int skillId) {
    Skill skill = graph.get(skillId);
    List<Integer> foundations = graph.ancestorsOf(skillId).stream().map(Skill::id).toList();
    return change(
        learnerId,
        learner -> {
          requireGoal(learner);
          if (learner.waive(skillId)) {
            learner.settleFoundations(
                foundations, Prerequisites.expand(learner.statedRequirements(), graph));
          }
        },
        "Requirement removed: " + skill.name());
  }

  public void delete(UUID learnerId) {
    boolean deleted = transaction.execute(status -> learners.deleteById(learnerId));
    if (!deleted) {
      throw new LearnerNotFoundException(learnerId);
    }
  }

  private static void requireGoal(Learner learner) {
    if (learner.goal().isEmpty()) {
      throw new GoalRequiredException();
    }
  }

  private Learner change(UUID learnerId, Consumer<Learner> mutation) {
    return transaction.execute(status -> {
      Learner learner = load(learnerId);
      mutation.accept(learner);
      learners.update(learner);
      return load(learnerId);
    });
  }

  /**
   * Applies a change that can affect the learning path and announces it in the same transaction.
   */
  private Learner change(UUID learnerId, Consumer<Learner> mutation, String reason) {
    return transaction.execute(status -> {
      Learner learner = load(learnerId);
      AdviceBasis before = AdviceBasis.of(learner);
      mutation.accept(learner);
      learners.update(learner);
      announce(learner, reason, before);
      return load(learnerId);
    });
  }

  private void announce(Learner learner, String reason, AdviceBasis before) {
    events.publishEvent(new LearnerChanged(learner.id(), reason, !before.stillHoldsFor(learner)));
  }

  private Learner load(UUID learnerId) {
    return learners.findById(learnerId).orElseThrow(() -> new LearnerNotFoundException(learnerId));
  }
}
