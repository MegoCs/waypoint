package io.github.megocs.waypoint.agent;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/agent")
@Tag(name = "Agent", description = "Whether the LLM is in use, and failure drills")
class AgentController {

  private final AgentGateway agent;

  AgentController(AgentGateway agent) {
    this.agent = agent;
  }

  @GetMapping
  @Operation(summary = "Whether the agent features can currently use the LLM")
  AgentStatus getAgentStatus() {
    return agent.status();
  }
}
