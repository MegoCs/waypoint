package io.github.megocs.waypoint.path;

import io.github.megocs.waypoint.learner.AdviceBasis;
import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerChanged;
import io.github.megocs.waypoint.learner.LearnerNotFoundException;
import io.github.megocs.waypoint.learner.LearnerRepository;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Use cases around a learner's path: generate it, keep it in step with the profile, record
 * progress, and have the coach tailor it.
 *
 * <p>Planning is deterministic and runs inside a transaction. Tailoring calls an LLM and can take
 * many seconds or fail, so it always runs between transactions: the plan is committed first, and
 * whatever the coach returns is applied to the path as it is by then, unless the learner changed in
 * a way that the advice does not survive.
 */
@Service
public class PathService {

  /** Steps tailored per request; keeps one LLM call small enough to be quick and reviewable. */
  static final int TAILORING_BATCH_SIZE = 8;

  private static final String ADVICE_OUTDATED =
      "Your goal or skills changed while the coach was working, so its advice was not used."
          + " Ask for tailored steps again.";

  /** Changes per report; switching between two goal templates alone can record some 35. */
  private static final int RECENT_CHANGES = 50;

  private final PathRepository paths;
  private final LearnerRepository learners;
  private final PathPlanner planner;
  private final StepCoach coach;
  private final SkillGraph graph;
  private final TransactionOperations transaction;
  private final Clock clock;

  PathService(
      PathRepository paths,
      LearnerRepository learners,
      PathPlanner planner,
      StepCoach coach,
      SkillGraph graph,
      TransactionOperations transaction,
      Clock clock) {
    this.paths = paths;
    this.learners = learners;
    this.planner = planner;
    this.coach = coach;
    this.graph = graph;
    this.transaction = transaction;
    this.clock = clock;
  }

  /**
   * Creates the learner's path, or replans it.
   *
   * @param tailor whether to ask the coach to tailor the next steps before answering; without it
   *     the answer is immediate and {@link #tailor(UUID)} can follow in a request of its own
   */
  public PathReport generate(UUID learnerId, boolean tailor) {
    transaction.executeWithoutResult(status -> {
      Learner learner = lockLearner(learnerId);
      if (learner.goal().isEmpty()) {
        throw new GoalRequiredException();
      }
      LearningPath path =
          paths
              .findByLearnerIdForUpdate(learnerId)
              .orElseGet(() -> LearningPath.start(UUID.randomUUID(), learnerId, now()));
      String reason =
          path.revision() == 0
              ? "Path created for goal \"%s\"".formatted(learner.goal().orElseThrow().title())
              : "Path regenerated";
      path.replan(planner.plan(learner), reason, UUID::randomUUID, now());
      paths.save(path);
    });
    return tailor ? tailor(learnerId) : get(learnerId);
  }

  public PathReport get(UUID learnerId) {
    return transaction.execute(status -> report(loadLearner(learnerId), loadPath(learnerId), null));
  }

  /**
   * Marks a step as done. Finishing a step is evidence of the skill, so the learner's profile is
   * raised to the step's level and the rest of the path is replanned against the new profile.
   */
  public PathReport completeStep(UUID learnerId, UUID stepId) {
    return transaction.execute(status -> {
      Learner learner = lockLearner(learnerId);
      LearningPath path =
          paths
              .findByLearnerIdForUpdate(learnerId)
              .orElseThrow(() -> new PathNotFoundException(learnerId));

      boolean alreadyDone = path.step(stepId).map(PathStep::isDone).orElse(false);
      PathStep done = path.complete(stepId, now());
      if (!alreadyDone) {
        learner.reach(done.skillId(), done.toLevel());
        learners.update(learner);
        String reason =
            "Completed %s at %s"
                .formatted(graph.get(done.skillId()).name(), done.toLevel().label());
        path.replan(planner.plan(learner), reason, UUID::randomUUID, now());
        paths.save(path);
      }
      return report(learner, path, null);
    });
  }

  /**
   * Asks the coach to tailor the next pending steps that still carry standard guidance. Safe to
   * call repeatedly: it is how a learner retries after the LLM was unavailable.
   */
  public PathReport tailor(UUID learnerId) {
    record Batch(Learner learner, List<PathStep> steps) {}
    Batch batch =
        transaction.execute(status ->
            new Batch(
                loadLearner(learnerId),
                loadPath(learnerId).pendingSteps().stream()
                    .filter(step -> step.guidance().isStandard())
                    .limit(TAILORING_BATCH_SIZE)
                    .toList()));

    if (batch.steps().isEmpty()) {
      return get(learnerId);
    }

    StepCoach.Coaching coaching = coach.advise(batch.learner(), batch.steps());

    return transaction.execute(status -> {
      LearningPath path =
          paths
              .findByLearnerIdForUpdate(learnerId)
              .orElseThrow(() -> new PathNotFoundException(learnerId));
      Learner learner = loadLearner(learnerId);
      if (!coaching.advice().isEmpty() && !AdviceBasis.of(batch.learner()).stillHoldsFor(learner)) {
        return report(learner, path, ADVICE_OUTDATED);
      }
      if (path.tailor(coaching.advice(), now()) > 0) {
        paths.save(path);
      }
      return report(learner, path, coaching.notice());
    });
  }

  /**
   * Keeps an existing path in step with the profile. Runs in the transaction that changed the
   * learner, so the profile and its path are never observed out of sync.
   */
  @EventListener
  void on(LearnerChanged event) {
    paths
        .findByLearnerIdForUpdate(event.learnerId())
        .ifPresent(path -> {
          Learner learner = loadLearner(event.learnerId());
          List<StepDraft> drafts = planner.plan(learner);
          if (event.adviceOutdated()) {
            path.replanDroppingAdvice(drafts, event.reason(), UUID::randomUUID, now());
          } else {
            path.replan(drafts, event.reason(), UUID::randomUUID, now());
          }
          paths.save(path);
        });
  }

  private PathReport report(Learner learner, LearningPath path, @Nullable String notice) {
    return new PathReport(
        path,
        Progress.of(path, learner.weeklyHours(), LocalDate.now(clock)),
        paths.findRecentChanges(path.id(), RECENT_CHANGES),
        notice);
  }

  private Learner loadLearner(UUID learnerId) {
    return learners.findById(learnerId).orElseThrow(() -> new LearnerNotFoundException(learnerId));
  }

  /** Makes requests that change the same learner's path take turns, even before it exists. */
  private Learner lockLearner(UUID learnerId) {
    return learners
        .findByIdForUpdate(learnerId)
        .orElseThrow(() -> new LearnerNotFoundException(learnerId));
  }

  private LearningPath loadPath(UUID learnerId) {
    return paths.findByLearnerId(learnerId).orElseThrow(() -> new PathNotFoundException(learnerId));
  }

  private Instant now() {
    return Instant.now(clock);
  }
}
