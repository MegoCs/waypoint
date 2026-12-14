package io.github.megocs.waypoint.agent;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/agent")
@Tag(name = "Agent")
class AgentController {

  private final AgentGateway agent;

  AgentController(AgentGateway agent) {
    this.agent = agent;
  }

  @GetMapping
  @Operation(summary = "Tell whether the LLM is answering or rules are standing in for it")
  AgentStatus getAgentStatus() {
    return agent.status();
  }
}
