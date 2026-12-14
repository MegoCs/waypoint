/**
 * The LLM integration. Two features use it: interpreting a free-text goal ({@code
 * AgentGoalInterpreter}) and tailoring path steps to a learner ({@code AgentStepCoach}).
 *
 * <p>Both follow the same rule: the LLM proposes, the service decides. Proposals are validated
 * against the skill graph and the learner's profile before anything is stored, and every call goes
 * through {@link io.github.megocs.waypoint.agent.AgentGateway}, which turns timeouts, outages and
 * refusals into a value the caller must handle. No other package knows which vendor is behind it.
 */
@NullMarked
package io.github.megocs.waypoint.agent;

import org.jspecify.annotations.NullMarked;
