package io.github.megocs.waypoint.agent;

import io.github.megocs.waypoint.agent.AgentGoalInterpreter.GoalDraft;
import io.github.megocs.waypoint.agent.AgentGoalInterpreter.SkillTarget;
import io.github.megocs.waypoint.agent.AgentGoalInterpreter.TargetLevel;
import io.github.megocs.waypoint.agent.AgentStepCoach.CoachingDraft;
import io.github.megocs.waypoint.agent.AgentStepCoach.StepAdvice;
import io.github.megocs.waypoint.skill.Proficiency;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Plausible LLM answers for tests outside this package, which cannot see the shapes the agent
 * features ask for.
 */
public final class AgentAnswers {

  /** The response type to script when a goal is interpreted. */
  public static final Class<?> GOAL = GoalDraft.class;

  /** The response type to script when steps are tailored. */
  public static final Class<?> TAILORING = CoachingDraft.class;

  private static final Pattern STEP_KEY =
      Pattern.compile("^- key (\\d+:[A-Z]+):", Pattern.MULTILINE);

  private AgentAnswers() {}

  public static Object goal(String summary, Map<Integer, Proficiency> targets) {
    return new GoalDraft(
        summary,
        targets.entrySet().stream()
            .map(target ->
                new SkillTarget(
                    target.getKey(),
                    TargetLevel.valueOf(target.getValue().name()),
                    "Chosen by the AI"))
            .toList());
  }

  /** Advice for every step the prompt asks about, each with the same time saving. */
  public static Function<LlmClient.Prompt, Object> tailorEveryStep(
      String practice, int reductionPercent, Integer... transferFrom) {
    return prompt ->
        new CoachingDraft(
            stepKeysIn(prompt).stream()
                .map(key ->
                    new StepAdvice(
                        key,
                        List.of("What matters to you"),
                        practice,
                        "You can show it",
                        "Much of it is familiar",
                        List.of(transferFrom),
                        reductionPercent))
                .toList());
  }

  /** The steps a tailoring prompt asks about, in the form {@code 56:BEGINNER}. */
  public static List<String> stepKeysIn(LlmClient.Prompt prompt) {
    return STEP_KEY.matcher(prompt.user()).results().map(match -> match.group(1)).toList();
  }
}
