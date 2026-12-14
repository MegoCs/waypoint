package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.megocs.waypoint.agent.AgentStepCoach.CoachingDraft;
import io.github.megocs.waypoint.agent.AgentStepCoach.StepAdvice;
import io.github.megocs.waypoint.goal.Goal;
import io.github.megocs.waypoint.goal.GoalAnalysis;
import io.github.megocs.waypoint.goal.GoalKind;
import io.github.megocs.waypoint.learner.Learner;
import io.github.megocs.waypoint.learner.LearnerSkill;
import io.github.megocs.waypoint.path.PathStep;
import io.github.megocs.waypoint.path.StepCoach.Advice;
import io.github.megocs.waypoint.path.StepCoach.Coaching;
import io.github.megocs.waypoint.path.StepGuidance;
import io.github.megocs.waypoint.skill.Proficiency;
import io.github.megocs.waypoint.skill.Skill;
import io.github.megocs.waypoint.skill.SkillGraph;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class AgentStepCoachTest {

  private static final int JAVA = 56;
  private static final int CSHARP = 91;
  private static final int GIT = 233;

  private static final SkillGraph GRAPH =
      SkillGraph.of(
          List.of(
              new Skill(JAVA, "Java", null),
              new Skill(CSHARP, "C#", null),
              new Skill(GIT, "Git", null)));

  private static final PathStep JAVA_STEP = step(JAVA, Proficiency.BEGINNER);
  private static final PathStep GIT_STEP = step(GIT, Proficiency.INTERMEDIATE);

  private final ScriptedLlmClient llm = new ScriptedLlmClient();
  private final AgentFixture agent = AgentFixture.around(llm);
  private final AgentStepCoach coach = new AgentStepCoach(agent.gateway, GRAPH);
  private final Learner learner = csharpDeveloper();

  @AfterEach
  void stopExecutor() {
    agent.close();
  }

  @Test
  void matchesAdviceToStepsByKey() {
    Coaching coaching =
        advise(
            advice("233:INTERMEDIATE").practice("Rebase a branch").build(),
            advice("56:BEGINNER")
                .practice("Port a tool")
                .transfer("You know C#", 30, CSHARP)
                .build());

    assertThat(coaching.notice()).isNull();
    assertThat(coaching.advice()).containsOnlyKeys(JAVA_STEP.key(), GIT_STEP.key());
    assertThat(coaching.advice().get(GIT_STEP.key()).guidance().practice())
        .isEqualTo("Rebase a branch");
    assertThat(coaching.advice().get(JAVA_STEP.key()))
        .isEqualTo(
            new Advice(
                new StepGuidance(
                    StepGuidance.Source.AGENT,
                    List.of("Syntax"),
                    "Port a tool",
                    "It works",
                    "You know C#"),
                30));
  }

  @Test
  void ignoresAdviceForStepsThatWereNotAskedAbout() {
    Coaching coaching =
        advise(
            advice("56:EXPERT").build(),
            advice("java").build(),
            advice(null).build(),
            null,
            advice("56:BEGINNER").build());

    assertThat(coaching.advice()).containsOnlyKeys(JAVA_STEP.key());
    assertThat(coaching.notice()).contains("tailored 1 of 2 steps");
  }

  @Test
  void theFirstAdviceForAStepWins() {
    Coaching coaching =
        advise(
            advice("56:BEGINNER").practice("First").build(),
            advice("56:BEGINNER").practice("Second").build());

    assertThat(coaching.advice().get(JAVA_STEP.key()).guidance().practice()).isEqualTo("First");
  }

  static Stream<StepAdvice> adviceWithUnusableText() {
    return Stream.of(
        advice("56:BEGINNER").focus(null).build(),
        advice("56:BEGINNER").focus(List.of()).build(),
        advice("56:BEGINNER").focus(Arrays.asList(null, "  ")).build(),
        advice("56:BEGINNER").practice(" \n ").build(),
        advice("56:BEGINNER").practice(null).build(),
        advice("56:BEGINNER").doneWhen("").build());
  }

  @ParameterizedTest
  @MethodSource("adviceWithUnusableText")
  void unusableTextCostsOnlyThatStepItsAdvice(StepAdvice unusable) {
    Coaching coaching = advise(unusable, advice("233:INTERMEDIATE").build());

    assertThat(coaching.advice()).containsOnlyKeys(GIT_STEP.key());
    assertThat(coaching.notice())
        .isEqualTo("The AI coach tailored 1 of 2 steps; the rest keep their standard guidance.");
  }

  static Stream<@Nullable List<Integer>> transfersTheLearnerCannotBack() {
    return Stream.of(
        List.of(), // names nothing
        List.of(GIT), // not in the learner's profile
        List.of(CSHARP, GIT), // only partly true
        List.of(-1),
        Collections.singletonList(null));
  }

  @ParameterizedTest
  @MethodSource("transfersTheLearnerCannotBack")
  void aTimeSavingNeedsSkillsTheLearnerReallyHas(List<Integer> claimed) {
    assertUnbacked(
        new StepAdvice(
            "56:BEGINNER", List.of("Syntax"), "Try it", "It works", "Much is alike", claimed, 40));
  }

  @Test
  void aTimeSavingWithoutAnySkillListIsIgnored() {
    assertUnbacked(
        new StepAdvice(
            "56:BEGINNER", List.of("Syntax"), "Try it", "It works", "Much is alike", null, 40));
  }

  private void assertUnbacked(StepAdvice claim) {
    Advice accepted = advise(claim).advice().get(JAVA_STEP.key());

    assertThat(accepted.effortReductionPercent()).isZero();
    assertThat(accepted.guidance().transferNote()).isNull();
    assertThat(accepted.guidance().practice()).as("the rest is still useful").isEqualTo("Try it");
  }

  @Test
  void aBlankTransferNoteIsNoNote() {
    Coaching coaching = advise(advice("56:BEGINNER").transfer(" ", 0, CSHARP).build());

    assertThat(coaching.advice().get(JAVA_STEP.key()).guidance().transferNote()).isNull();
  }

  @Test
  void shortensTextAndListsThatAreTooLong() {
    String tooLong = "x".repeat(AgentStepCoach.MAX_TEXT_LENGTH + 1);
    Coaching coaching =
        advise(
            advice("56:BEGINNER")
                .focus(List.of(tooLong, "2", "3", "4", "5"))
                .practice("y".repeat(AgentStepCoach.MAX_TEXT_LENGTH))
                .build());

    StepGuidance guidance = coaching.advice().get(JAVA_STEP.key()).guidance();
    assertThat(guidance.focus()).hasSize(AgentStepCoach.MAX_FOCUS_POINTS);
    assertThat(guidance.focus().getFirst()).hasSize(AgentStepCoach.MAX_TEXT_LENGTH).endsWith("x…");
    assertThat(guidance.practice()).hasSize(AgentStepCoach.MAX_TEXT_LENGTH).endsWith("y");
  }

  @Test
  void tidiesWhitespaceAndControlCharacters() {
    // PostgreSQL rejects NUL in JSON, so one would turn a good answer into a failed request.
    Coaching coaching = advise(advice("56:BEGINNER").practice("  Write\n\n a\u0000 test ").build());

    assertThat(coaching.advice().get(JAVA_STEP.key()).guidance().practice())
        .isEqualTo("Write a test");
  }

  @Test
  void saysSoWhenNothingInTheAnswerIsUsable() {
    String notice =
        "The AI coach's answer could not be used, so your steps keep their standard guidance.";

    assertThat(advise(advice("1:BEGINNER").build())).isEqualTo(Coaching.none(notice));
    assertThat(advise()).isEqualTo(Coaching.none(notice));

    llm.answer(new CoachingDraft(null));
    assertThat(coach.advise(learner, List.of(JAVA_STEP))).isEqualTo(Coaching.none(notice));
  }

  @ParameterizedTest
  @EnumSource
  void leavesStepsAloneAndSaysWhyWhenTheLlmFails(LlmException.Kind kind) {
    llm.alwaysFail(kind);

    Coaching coaching = coach.advise(learner, List.of(JAVA_STEP));

    assertThat(coaching.advice()).isEmpty();
    assertThat(coaching.notice()).contains(kind.description()).contains("standard guidance");
    if (kind.isRetryable()) {
      assertThat(coaching.notice()).contains("ask again");
    } else {
      assertThat(coaching.notice()).doesNotContain("ask again");
    }
  }

  @Test
  void doesNotBotherTheLlmWithoutSteps() {
    Coaching coaching = coach.advise(learner, List.of());

    assertThat(coaching.advice()).isEmpty();
    assertThat(coaching.notice()).isNull();
    assertThat(llm.calls()).isEmpty();
  }

  @Test
  void tellsTheModelAboutTheLearnerTheGoalAndTheSteps() {
    advise(advice("56:BEGINNER").build());

    LlmClient.Prompt prompt = llm.lastPrompt();
    assertThat(prompt.user())
        .contains(
            "- id 91: C#, ADVANCED, 6.0 years",
            "Move to the JVM",
            "- key 56:BEGINNER: Java from NONE to BEGINNER, standard estimate 10 hours",
            "- key 233:INTERMEDIATE: Git from BEGINNER to INTERMEDIATE");
    assertThat(prompt.system()).doesNotContain("Move to the JVM");
  }

  private Coaching advise(@Nullable StepAdvice... proposed) {
    llm.answer(new CoachingDraft(Arrays.asList(proposed)));
    return coach.advise(learner, List.of(JAVA_STEP, GIT_STEP));
  }

  private static Learner csharpDeveloper() {
    Learner learner = Learner.register(UUID.randomUUID(), "Ada", 5, AgentFixture.NOW);
    learner.rate(new LearnerSkill(CSHARP, Proficiency.ADVANCED, BigDecimal.valueOf(6)));
    learner.pursue(
        new Goal(GoalKind.STACK, "Move to the JVM", ""),
        new GoalAnalysis(GoalAnalysis.Source.RULES, "", null),
        List.of());
    return learner;
  }

  private static PathStep step(int skillId, Proficiency toLevel) {
    var standard =
        new StepGuidance(StepGuidance.Source.RULES, List.of("Focus"), "Practice", "Done", null);
    return new PathStep(
        new UUID(0, skillId), skillId, toLevel, 10, 10, PathStep.Status.PENDING, null, 1, standard);
  }

  private static AdviceBuilder advice(@Nullable String step) {
    return new AdviceBuilder(step);
  }

  /** Good advice for a step, of which a test spoils or sets only what it is about. */
  private static final class AdviceBuilder {

    private final @Nullable String step;
    private @Nullable List<String> focus = List.of("Syntax");
    private @Nullable String practice = "Try it";
    private String doneWhen = "It works";
    private String transferNote = "";
    private List<Integer> transferFrom = List.of();
    private int reduction;

    AdviceBuilder(@Nullable String step) {
      this.step = step;
    }

    AdviceBuilder focus(@Nullable List<String> points) {
      focus = points;
      return this;
    }

    AdviceBuilder practice(@Nullable String exercise) {
      practice = exercise;
      return this;
    }

    AdviceBuilder doneWhen(String finishLine) {
      doneWhen = finishLine;
      return this;
    }

    AdviceBuilder transfer(String note, int percent, Integer... fromSkillIds) {
      transferNote = note;
      reduction = percent;
      transferFrom = List.of(fromSkillIds);
      return this;
    }

    StepAdvice build() {
      return new StepAdvice(step, focus, practice, doneWhen, transferNote, transferFrom, reduction);
    }
  }
}
