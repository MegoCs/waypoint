package io.github.megocs.waypoint.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.megocs.waypoint.agent.AgentAnswers;
import io.github.megocs.waypoint.agent.LlmException;
import io.github.megocs.waypoint.learner.GoalRequiredException;
import io.github.megocs.waypoint.path.PathChange;
import io.github.megocs.waypoint.path.PathNotFoundException;
import io.github.megocs.waypoint.path.PathReport;
import io.github.megocs.waypoint.path.PathStep;
import io.github.megocs.waypoint.path.StepGuidance;
import io.github.megocs.waypoint.path.StepNotFoundException;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class PathServiceTest extends ServiceIntegrationTest {

  /** How many steps one LLM call tailors. */
  private static final int BATCH = 8;

  @Test
  void aPathNeedsAGoal() {
    UUID learnerId = registerCsharpDeveloper();

    assertThatExceptionOfType(GoalRequiredException.class)
        .isThrownBy(() -> paths.generate(learnerId, true));
    assertThat(llm.calls()).isEmpty();
  }

  @Test
  void generatingAgainChangesNothingWhenNothingChanged() {
    UUID learnerId = registerWithJavaBackendGoal();
    PathReport first = paths.generate(learnerId, true);

    PathReport second = paths.generate(learnerId, true);

    assertThat(second.path().steps()).isEqualTo(first.path().steps());
    assertThat(second.path().revision()).isEqualTo(first.path().revision());
    assertThat(second.recentChanges()).isEqualTo(first.recentChanges());
  }

  @Test
  void aPathWithoutTailoringCostsNoLlmCallAndCanBeTailoredAfterwards() {
    UUID learnerId = registerWithJavaBackendGoal();

    PathReport untailored = paths.generate(learnerId, false);

    assertThat(llm.calls()).isEmpty();
    assertThat(untailored.notice()).isNull();
    assertThat(untailored.path().steps())
        .isNotEmpty()
        .allSatisfy(step -> assertThat(step.guidance().isStandard()).isTrue());
    assertThat(changes(untailored, PathChange.Kind.PATH_CREATED)).hasSize(1);

    llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 0));
    assertThat(tailored(paths.tailor(learnerId))).hasSize(BATCH);
  }

  @Test
  void replanningWithoutTailoringKeepsTheAdviceThereIs() {
    UUID learnerId = registerWithJavaBackendGoal();
    llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
    PathReport tailored = paths.generate(learnerId, true);

    PathReport replanned = paths.generate(learnerId, false);

    assertThat(replanned.path().steps()).isEqualTo(tailored.path().steps());
    assertThat(llm.calls()).hasSize(1);
  }

  @Nested
  class Tailoring {

    @Test
    void generatingAPathTailorsItsNextStepsAndShortensThem() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(
          AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("Port a C# tool", 40, CSHARP));

      PathReport report = paths.generate(learnerId, true);

      List<PathStep> steps = report.path().steps();
      assertThat(report.notice()).isNull();
      assertThat(steps).hasSizeGreaterThan(BATCH);
      assertThat(steps.subList(0, BATCH))
          .allSatisfy(step -> {
            assertThat(step.guidance().source()).isEqualTo(StepGuidance.Source.AGENT);
            assertThat(step.guidance().practice()).isEqualTo("Port a C# tool");
            assertThat(step.estimatedHours()).isEqualTo(Math.round(step.baseHours() * 0.6f));
          });
      assertThat(steps.subList(BATCH, steps.size()))
          .allSatisfy(step -> assertThat(step.guidance().isStandard()).isTrue());
      assertThat(changes(report, PathChange.Kind.PATH_CREATED)).hasSize(1);
      assertThat(changes(report, PathChange.Kind.EFFORT_ADJUSTED))
          .hasSize(BATCH)
          .allSatisfy(change -> assertThat(change.reason()).endsWith("Much of it is familiar"));
      assertThat(paths.get(learnerId).path().steps()).isEqualTo(steps);
    }

    @Test
    void anOutageLeavesACompletePathThatALaterRetryTailors() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.fail(AgentAnswers.TAILORING, new LlmException(LlmException.Kind.TIMEOUT, "slow"));

      PathReport standard = paths.generate(learnerId, true);

      assertThat(standard.notice())
          .contains("the AI service took too long to answer")
          .contains("standard guidance");
      assertThat(standard.progress().nextStepId()).isNotNull();
      assertThat(standard.path().steps())
          .isNotEmpty()
          .allSatisfy(step -> {
            assertThat(step.guidance().isStandard()).isTrue();
            assertThat(step.guidance().focus()).isNotEmpty();
          });

      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("Now for you", 0));
      PathReport retried = paths.tailor(learnerId);

      assertThat(retried.notice()).isNull();
      assertThat(retried.path().steps())
          .extracting(PathStep::id)
          .isEqualTo(standard.path().steps().stream().map(PathStep::id).toList());
      assertThat(tailored(retried)).hasSize(BATCH);
    }

    @Test
    void everyRequestTakesTheNextStepsThatStillHaveStandardGuidance() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.alwaysFail(LlmException.Kind.REFUSED);
      int total = paths.generate(learnerId, true).path().steps().size();

      int done = 0;
      while (done < total) {
        llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 0));
        PathReport report = paths.tailor(learnerId);

        int next = Math.min(done + BATCH, total);
        assertThat(AgentAnswers.stepKeysIn(llm.lastPrompt()))
            .isEqualTo(
                report.path().steps().subList(done, next).stream()
                    .map(step -> step.key().asText())
                    .toList());
        assertThat(tailored(report)).hasSize(next);
        done = next;
      }

      int callsSoFar = llm.calls().size();
      assertThat(paths.tailor(learnerId).notice()).isNull();
      assertThat(llm.calls()).as("nothing left to tailor").hasSize(callsSoFar);
    }

    @Test
    void anAbsurdTimeSavingIsCutToHalf() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("Skip it all", 5000, CSHARP));

      assertThat(paths.generate(learnerId, true).path().steps().subList(0, BATCH))
          .allSatisfy(step ->
              assertThat(step.estimatedHours()).isEqualTo(Math.round(step.baseHours() / 2f)));
    }

    @Test
    void textThatPostgresWouldRejectDoesNotCostTheLearnerTheAdvice() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("Try\u0000 it", 0));

      assertThat(tailored(paths.generate(learnerId, true))).hasSize(BATCH);
    }

    @Test
    void adviceForAStepThatVanishedMeanwhileIsIgnored() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 0));
      llm.during(() -> learners.waiveSkill(learnerId, DOCKER));

      PathReport report = paths.generate(learnerId, true);

      assertThat(AgentAnswers.stepKeysIn(llm.lastPrompt())).contains(DOCKER + ":BEGINNER");
      assertThat(report.path().steps()).extracting(PathStep::skillId).doesNotContain(DOCKER);
      assertThat(tailored(report)).hasSize(BATCH - 1);
      assertThat(paths.get(learnerId).path().steps()).isEqualTo(report.path().steps());
    }

    @Test
    void adviceThatTheProfileStoppedSupportingMeanwhileIsNotUsed() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      llm.during(() -> learners.forgetSkill(learnerId, CSHARP));

      PathReport report = paths.generate(learnerId, true);

      assertThat(tailored(report)).isEmpty();
      assertThat(changes(report, PathChange.Kind.EFFORT_ADJUSTED)).isEmpty();
      assertThat(report.notice()).contains("changed while the coach was working");
    }

    @Test
    void needsAPath() {
      UUID learnerId = registerWithJavaBackendGoal();

      assertThatExceptionOfType(PathNotFoundException.class)
          .isThrownBy(() -> paths.tailor(learnerId));
      assertThat(llm.calls()).isEmpty();
    }
  }

  @Nested
  class CompletingAStep {

    @Test
    void raisesTheLearnersLevelAndMovesOn() {
      UUID learnerId = registerWithJavaBackendGoal();
      PathStep first = paths.generate(learnerId, true).path().nextStep().orElseThrow();

      PathReport report = paths.completeStep(learnerId, first.id());

      assertThat(learners.get(learnerId).statedLevel(first.skillId())).isEqualTo(first.toLevel());
      assertThat(report.progress().completedSteps()).isOne();
      assertThat(report.path().nextStep().orElseThrow().id()).isNotEqualTo(first.id());
      assertThat(paths.get(learnerId).path().step(first.id()).orElseThrow().isDone()).isTrue();
    }

    @Test
    void twiceIsTheSameAsOnce() {
      UUID learnerId = registerWithJavaBackendGoal();
      PathStep first = paths.generate(learnerId, true).path().nextStep().orElseThrow();
      paths.completeStep(learnerId, first.id());
      PathReport once = paths.get(learnerId);
      int version = learners.get(learnerId).version();

      PathReport twice = paths.completeStep(learnerId, first.id());

      assertThat(twice.path().steps()).isEqualTo(once.path().steps());
      assertThat(twice.recentChanges()).isEqualTo(once.recentChanges());
      assertThat(changes(twice, PathChange.Kind.STEP_COMPLETED)).hasSize(1);
      assertThat(learners.get(learnerId).version()).isEqualTo(version);
    }

    @Test
    void aheadOfTimeDropsTheStepsItMakesPointless() {
      UUID learnerId = registerWithJavaBackendGoal();
      PathStep advancedJava = step(paths.generate(learnerId, true), JAVA, Proficiency.ADVANCED);

      PathReport report = paths.completeStep(learnerId, advancedJava.id());

      assertThat(report.path().pendingSteps()).extracting(PathStep::skillId).doesNotContain(JAVA);
      assertThat(changes(report, PathChange.Kind.STEP_REMOVED))
          .extracting(PathChange::reason)
          .containsOnly("Completed Java at Advanced");
    }

    @Test
    void needsAStepOfThisPath() {
      UUID learnerId = registerWithJavaBackendGoal();
      paths.generate(learnerId, true);

      assertThatExceptionOfType(StepNotFoundException.class)
          .isThrownBy(() -> paths.completeStep(learnerId, UUID.randomUUID()));
    }
  }

  @Nested
  class FollowingTheLearner {

    @Test
    void aBetterSkillRemovesSteps() {
      UUID learnerId = registerWithJavaBackendGoal();
      paths.generate(learnerId, true);

      learners.rateSkill(learnerId, skill(JAVA, Proficiency.ADVANCED));

      PathReport report = paths.get(learnerId);
      assertThat(report.path().steps()).extracting(PathStep::skillId).doesNotContain(JAVA);
      assertThat(changes(report, PathChange.Kind.STEP_REMOVED))
          .extracting(PathChange::reason)
          .containsOnly("Profile updated: Java is now Advanced");
    }

    @Test
    void aForgottenSkillAddsSteps() {
      UUID learnerId = registerWithJavaBackendGoal();
      learners.rateSkill(learnerId, skill(GIT, Proficiency.EXPERT));
      paths.generate(learnerId, true);

      learners.forgetSkill(learnerId, GIT);

      assertThat(changes(paths.get(learnerId), PathChange.Kind.STEP_ADDED))
          .hasSize(2)
          .allSatisfy(change -> {
            assertThat(change.skillId()).isEqualTo(GIT);
            assertThat(change.reason()).isEqualTo("Profile updated: Git removed");
          });
    }

    @Test
    void anAddedRequirementAddsStepsWithItsFoundations() {
      UUID learnerId = registerWithJavaBackendGoal();
      int revision = paths.generate(learnerId, true).path().revision();

      learners.requireSkill(learnerId, KUBERNETES, Proficiency.BEGINNER);

      PathReport report = paths.get(learnerId);
      assertThat(report.path().revision()).isEqualTo(revision + 1);
      assertThat(changes(report, PathChange.Kind.STEP_ADDED))
          .hasSize(2) // Kubernetes and DevOps, which it builds on
          .extracting(PathChange::reason)
          .containsOnly("Requirement set: Kubernetes at Beginner");
    }

    @Test
    void aRemovedRequirementRemovesSteps() {
      UUID learnerId = registerWithJavaBackendGoal();
      paths.generate(learnerId, true);

      learners.waiveSkill(learnerId, DOCKER);

      PathReport report = paths.get(learnerId);
      assertThat(report.path().steps()).extracting(PathStep::skillId).doesNotContain(DOCKER);
      assertThat(changes(report, PathChange.Kind.STEP_REMOVED))
          .hasSize(2)
          .extracting(PathChange::reason)
          .containsOnly("Requirement removed: Docker");
    }

    @Test
    void aNewGoalReplansButKeepsFinishedWork() {
      UUID learnerId = registerWithJavaBackendGoal();
      PathStep javaBasics = step(paths.generate(learnerId, true), JAVA, Proficiency.BEGINNER);
      paths.completeStep(learnerId, javaBasics.id());

      learners.setGoalFromTemplate(learnerId, "stack-golang");

      PathReport report = paths.get(learnerId);
      assertThat(report.path().finishedSteps())
          .extracting(PathStep::id)
          .containsExactly(javaBasics.id());
      assertThat(report.path().pendingSteps())
          .extracting(PathStep::skillId)
          .contains(GOLANG)
          .doesNotContain(JAVA, SPRING_BOOT);
      assertThat(changes(report, PathChange.Kind.STEP_REMOVED))
          .isNotEmpty()
          .allSatisfy(change -> assertThat(change.reason()).isEqualTo("Goal set: Go services"));
    }

    @Test
    void stepsThatStayKeepTheirTailoring() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      PathStep before = step(paths.generate(learnerId, true), JAVA, Proficiency.BEGINNER);

      learners.waiveSkill(learnerId, DOCKER);

      assertThat(step(paths.get(learnerId), JAVA, Proficiency.BEGINNER)).isEqualTo(before);
      assertThat(before.guidance().practice()).isEqualTo("For you");
    }

    @Test
    void aDifferentGoalDropsAdviceWrittenForTheOldOne() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      List<UUID> tailoredBefore =
          tailored(paths.generate(learnerId, true)).stream().map(PathStep::id).toList();

      learners.setGoalFromTemplate(learnerId, "backend-python");

      PathReport report = paths.get(learnerId);
      assertThat(report.path().pendingSteps())
          .extracting(PathStep::id)
          .containsAnyElementsOf(tailoredBefore);
      assertThat(tailored(report)).isEmpty();
    }

    @Test
    void forgettingASkillDropsTheAdvice() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      List<UUID> tailoredBefore =
          tailored(paths.generate(learnerId, true)).stream().map(PathStep::id).toList();

      learners.forgetSkill(learnerId, CSHARP);

      PathReport report = paths.get(learnerId);
      assertThat(tailored(report)).isEmpty();
      assertThat(report.path().pendingSteps()).extracting(PathStep::id).containsAll(tailoredBefore);
      assertThat(changes(report, PathChange.Kind.EFFORT_ADJUSTED))
          .filteredOn(change -> change.reason().contains("no longer applies"))
          .hasSize(BATCH)
          .allSatisfy(
              change -> assertThat(change.reason()).endsWith("(Profile updated: C# removed)"));
    }

    @Test
    void aLoweredSkillDropsTheAdviceWhichCanThenBeWrittenAgain() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For an expert", 40, CSHARP));
      paths.generate(learnerId, true);

      learners.rateSkill(learnerId, skill(CSHARP, Proficiency.BEGINNER));

      assertThat(tailored(paths.get(learnerId))).isEmpty();
      llm.answer(
          AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For a beginner", 10, CSHARP));
      assertThat(tailored(paths.tailor(learnerId)))
          .hasSize(BATCH)
          .allSatisfy(step -> assertThat(step.guidance().practice()).isEqualTo("For a beginner"));
    }

    @Test
    void learningMoreAndEditingTheGapKeepTheAdvice() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      PathReport generated = paths.generate(learnerId, true);
      PathStep first = generated.path().nextStep().orElseThrow();
      PathStep kept = tailored(generated).getLast();

      learners.rateSkill(learnerId, skill(CSHARP, Proficiency.EXPERT));
      learners.rateSkill(learnerId, skill(GOLANG, Proficiency.BEGINNER));
      learners.forgetSkill(learnerId, KUBERNETES); // never stated, so nothing is lost
      learners.requireSkill(learnerId, KUBERNETES, Proficiency.BEGINNER);
      learners.waiveSkill(learnerId, KUBERNETES);
      paths.completeStep(learnerId, first.id());

      assertThat(paths.get(learnerId).path().step(kept.id())).contains(kept);
    }

    @Test
    void settingTheSameGoalAgainKeepsTheTailoring() {
      UUID learnerId = registerWithJavaBackendGoal();
      llm.answer(AgentAnswers.TAILORING, AgentAnswers.tailorEveryStep("For you", 40, CSHARP));
      List<PathStep> before = tailored(paths.generate(learnerId, true));

      learners.setGoalFromTemplate(learnerId, "backend-java");

      assertThat(tailored(paths.get(learnerId))).isEqualTo(before);
    }

    @Test
    void aChangeBeforeThereIsAPathCreatesNone() {
      UUID learnerId = registerWithJavaBackendGoal();

      learners.rateSkill(learnerId, skill(JAVA, Proficiency.EXPERT));

      assertThatExceptionOfType(PathNotFoundException.class).isThrownBy(() -> paths.get(learnerId));
    }
  }

  private static List<PathStep> tailored(PathReport report) {
    return report.path().steps().stream().filter(step -> !step.guidance().isStandard()).toList();
  }

  private static List<PathChange> changes(PathReport report, PathChange.Kind kind) {
    return report.recentChanges().stream().filter(change -> change.kind() == kind).toList();
  }

  private static PathStep step(PathReport report, int skillId, Proficiency toLevel) {
    return report.path().steps().stream()
        .filter(step -> step.skillId() == skillId && step.toLevel() == toLevel)
        .findFirst()
        .orElseThrow();
  }
}
