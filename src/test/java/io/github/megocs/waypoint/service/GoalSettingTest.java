package io.github.megocs.waypoint.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.tuple;

import io.github.megocs.waypoint.agent.AgentAnswers;
import io.github.megocs.waypoint.agent.LlmException;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.goal.Requirement;
import io.github.megocs.waypoint.goal.RequirementOrigin;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerNotFoundException;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GoalSettingTest extends ServiceIntegrationTest {

  private static final Goal GOAL =
      new Goal(GoalKind.ROLE, "Backend engineer on the JVM", "I want to use Java and Spring Boot.");

  @Test
  void storesTheAiInterpretationWithItsFoundations() {
    UUID learnerId = registerCsharpDeveloper();
    llm.answer(AgentAnswers.goal("Mostly Spring.", Map.of(SPRING_BOOT, Proficiency.ADVANCED)));

    learners.setGoal(learnerId, GOAL);

    Learner stored = learners.get(learnerId);
    assertThat(stored.goal()).contains(GOAL);
    assertThat(stored.goalAnalysis())
        .contains(new GoalAnalysis(GoalAnalysis.Source.AGENT, "Mostly Spring.", null));
    assertThat(stored.requirements())
        .containsExactlyInAnyOrder(
            new Requirement(
                SPRING_BOOT, Proficiency.ADVANCED, RequirementOrigin.AGENT, "Chosen by the AI"),
            new Requirement(
                JAVA,
                Proficiency.INTERMEDIATE,
                RequirementOrigin.PREREQUISITE,
                "Foundation for Spring Boot"));
  }

  @Test
  void anOutageStillGivesRequirementsAndSaysWhoDerivedThem() {
    UUID learnerId = registerCsharpDeveloper();
    llm.alwaysFail(LlmException.Kind.OVERLOADED);

    learners.setGoal(learnerId, GOAL);

    Learner stored = learners.get(learnerId);
    GoalAnalysis analysis = stored.goalAnalysis().orElseThrow();
    assertThat(analysis.source()).isEqualTo(GoalAnalysis.Source.RULES);
    assertThat(analysis.notice())
        .contains("the AI service is overloaded")
        .contains("rule-based matching");
    assertThat(stored.requirementFor(JAVA).orElseThrow().origin())
        .isEqualTo(RequirementOrigin.RULES);
    assertThat(stored.requirements())
        .extracting(Requirement::origin)
        .containsOnly(RequirementOrigin.RULES, RequirementOrigin.PREREQUISITE);
  }

  @Test
  void keepsAnsweringWhileTheLlmIsBeingRested() {
    UUID learnerId = registerCsharpDeveloper();
    llm.alwaysFail(LlmException.Kind.CONNECTION);
    for (int i = 0; i < 3; i++) {
      learners.setGoal(learnerId, GOAL);
    }

    Learner learner = learners.setGoal(learnerId, GOAL);

    assertThat(llm.calls()).as("the fourth goal did not reach the LLM").hasSize(3);
    assertThat(learner.requirements()).isNotEmpty();
    assertThat(learner.goalAnalysis().orElseThrow().notice()).contains("a short rest");
  }

  @Test
  void aGoalNobodyUnderstandsIsStoredWithoutRequirements() {
    UUID learnerId = registerCsharpDeveloper();
    llm.alwaysFail(LlmException.Kind.TIMEOUT);

    Learner learner =
        learners.setGoal(learnerId, new Goal(GoalKind.PROJECT, "Be happier at work", ""));

    assertThat(learner.requirements()).isEmpty();
    assertThat(learner.goalAnalysis().orElseThrow().summary())
        .contains("Add the skills it needs yourself");
  }

  @Test
  void aTemplateNeedsNoLlm() {
    Learner learner = learners.get(registerWithJavaBackendGoal());

    assertThat(learner.goalAnalysis().orElseThrow().source())
        .isEqualTo(GoalAnalysis.Source.TEMPLATE);
    assertThat(learner.requirementFor(JAVA))
        .hasValueSatisfying(java -> {
          assertThat(java.origin()).isEqualTo(RequirementOrigin.TEMPLATE);
          assertThat(java.targetLevel()).isEqualTo(Proficiency.ADVANCED);
        });
    assertThat(llm.calls()).isEmpty();
  }

  @Test
  void aNewGoalReplacesTheOldRequirements() {
    UUID learnerId = registerWithJavaBackendGoal();
    llm.answer(AgentAnswers.goal("Just Git.", Map.of(GIT, Proficiency.BEGINNER)));

    Learner learner = learners.setGoal(learnerId, GOAL);

    assertThat(learner.requirements()).extracting(Requirement::skillId).containsExactly(GIT);
  }

  @Test
  void askingTheAiAgainKeepsWhatTheLearnerChangedInTheGap() {
    UUID learnerId = registerCsharpDeveloper();
    llm.fail(AgentAnswers.GOAL, new LlmException(LlmException.Kind.OVERLOADED, "busy"));
    learners.setGoal(learnerId, GOAL);
    learners.requireSkill(learnerId, SPRING_BOOT, Proficiency.BEGINNER);
    learners.requireSkill(learnerId, KUBERNETES, Proficiency.BEGINNER);
    learners.requireSkill(learnerId, GIT, Proficiency.BEGINNER);
    learners.waiveSkill(learnerId, GIT);

    llm.answer(
        AgentAnswers.goal(
            "Spring in containers.",
            Map.of(
                SPRING_BOOT, Proficiency.EXPERT,
                DOCKER, Proficiency.BEGINNER,
                GIT, Proficiency.ADVANCED)));
    Learner learner = learners.setGoal(learnerId, GOAL);

    assertThat(learner.goalAnalysis().orElseThrow().source()).isEqualTo(GoalAnalysis.Source.AGENT);
    assertThat(learner.requirements())
        .extracting(Requirement::skillId, Requirement::targetLevel, Requirement::origin)
        .contains(
            tuple(SPRING_BOOT, Proficiency.BEGINNER, RequirementOrigin.MANUAL),
            tuple(KUBERNETES, Proficiency.BEGINNER, RequirementOrigin.MANUAL),
            tuple(DOCKER, Proficiency.BEGINNER, RequirementOrigin.AGENT));
    assertThat(learner.requirementFor(GIT)).isEmpty();
    assertThat(learner.requirements())
        .as("the foundation that the learner's own requirement brings along")
        .extracting(Requirement::rationale)
        .contains("Foundation for Kubernetes");
  }

  @Test
  void aWaivedFoundationStaysAwayWhenTheSameTemplateIsPickedAgain() {
    UUID learnerId = registerCsharpDeveloper();
    learners.setGoalFromTemplate(learnerId, "backend-java");
    learners.requireSkill(learnerId, KUBERNETES, Proficiency.INTERMEDIATE);
    Requirement foundation =
        learners.get(learnerId).requirements().stream()
            .filter(requirement -> "Foundation for Kubernetes".equals(requirement.rationale()))
            .findFirst()
            .orElseThrow();
    learners.waiveSkill(learnerId, foundation.skillId());
    Learner before = learners.get(learnerId);

    Learner after = learners.setGoalFromTemplate(learnerId, "backend-java");

    assertThat(after.requirementFor(foundation.skillId())).isEmpty();
    assertThat(after.requirements()).containsExactlyElementsOf(before.requirements());
  }

  @Test
  void anotherGoalForgetsTheGapEdits() {
    UUID learnerId = registerWithJavaBackendGoal();
    learners.requireSkill(learnerId, KUBERNETES, Proficiency.ADVANCED);
    learners.waiveSkill(learnerId, GIT);
    llm.answer(AgentAnswers.goal("Just Git.", Map.of(GIT, Proficiency.BEGINNER)));

    Learner elsewhere = learners.setGoal(learnerId, GOAL);
    assertThat(elsewhere.requirements()).extracting(Requirement::skillId).containsExactly(GIT);

    Learner back = learners.setGoalFromTemplate(learnerId, "backend-java");
    assertThat(back.requirements())
        .extracting(Requirement::skillId)
        .contains(GIT)
        .doesNotContain(KUBERNETES);
  }

  @Test
  void aGapEditMadeWhileTheAiIsAskedAgainIsKept() {
    UUID learnerId = registerCsharpDeveloper();
    llm.answer(AgentAnswers.goal("Java.", Map.of(JAVA, Proficiency.BEGINNER)));
    learners.setGoal(learnerId, GOAL);
    llm.answer(AgentAnswers.goal("Java.", Map.of(JAVA, Proficiency.BEGINNER)));
    llm.during(() -> {
      learners.waiveSkill(learnerId, JAVA);
      learners.requireSkill(learnerId, DOCKER, Proficiency.BEGINNER);
    });

    Learner learner = learners.setGoal(learnerId, GOAL);

    assertThat(learner.requirementFor(JAVA)).isEmpty();
    assertThat(learner.requirementFor(DOCKER)).isPresent();
  }

  @Test
  void textThatPostgresWouldRejectDoesNotCostTheLearnerTheAnswer() {
    UUID learnerId = registerCsharpDeveloper();
    llm.answer(AgentAnswers.goal("Mostly\u0000 Java.", Map.of(JAVA, Proficiency.BEGINNER)));

    learners.setGoal(learnerId, GOAL);

    assertThat(learners.get(learnerId).goalAnalysis().orElseThrow().summary())
        .isEqualTo("Mostly Java.");
  }

  @Test
  void aProfileChangeMadeWhileTheLlmThinksIsKept() {
    UUID learnerId = registerCsharpDeveloper();
    llm.answer(AgentAnswers.goal("Java.", Map.of(JAVA, Proficiency.BEGINNER)));
    llm.during(() -> learners.rateSkill(learnerId, skill(GIT, Proficiency.EXPERT)));

    Learner learner = learners.setGoal(learnerId, GOAL);

    assertThat(learner.statedLevel(GIT)).isEqualTo(Proficiency.EXPERT);
    assertThat(learner.goalAnalysis().orElseThrow().source()).isEqualTo(GoalAnalysis.Source.AGENT);
  }

  @Test
  void anUnknownLearnerCostsNoLlmCall() {
    assertThatExceptionOfType(LearnerNotFoundException.class)
        .isThrownBy(() -> learners.setGoal(UUID.randomUUID(), GOAL));
    assertThat(llm.calls()).isEmpty();
  }
}
