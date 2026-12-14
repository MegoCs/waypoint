package io.github.megocs.waypoint.agent;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a demo or a drill switch LLM failures on and off. The controller only exists when fault
 * injection is enabled by configuration, so anywhere else the endpoint is simply not there.
 */
@RestController
@RequestMapping("/api/v1/agent/fault-injection")
@ConditionalOnBooleanProperty("waypoint.agent.fault-injection.enabled")
@Tag(name = "Agent")
class FaultInjectionController {

  private final FaultInjector faults;
  private final AgentGateway agent;

  FaultInjectionController(FaultInjector faults, AgentGateway agent) {
    this.faults = faults;
    this.agent = agent;
  }

  record InjectFaultRequest(@NotNull FaultInjector.Fault fault) {}

  @PutMapping
  @Operation(summary = "Simulate an LLM failure, or stop simulating one")
  AgentStatus injectFault(@Valid @RequestBody InjectFaultRequest request) {
    faults.inject(request.fault());
    return agent.status();
  }
}
