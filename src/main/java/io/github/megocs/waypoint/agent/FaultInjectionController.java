package io.github.megocs.waypoint.agent;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a demo or a drill switch simulated LLM failures on and off. The endpoint does not exist
 * unless fault injection is enabled by configuration, so a default deployment answers 404.
 */
@RestController
@RequestMapping("/api/v1/agent/fault-injection")
@ConditionalOnProperty(name = "waypoint.agent.fault-injection.enabled", havingValue = "true")
@Tag(name = "Agent")
class FaultInjectionController {

  private final FaultInjector faults;
  private final AgentGateway agent;

  FaultInjectionController(FaultInjector faults, AgentGateway agent) {
    this.faults = faults;
    this.agent = agent;
  }

  record InjectFaultRequest(FaultInjector.@NotNull Fault fault) {}

  @PutMapping
  @Operation(summary = "Simulate an LLM outage or timeout, or stop simulating")
  AgentStatus injectFault(@Valid @RequestBody InjectFaultRequest request) {
    faults.inject(request.fault());
    return agent.status();
  }
}
