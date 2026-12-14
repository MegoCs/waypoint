package io.github.megocs.waypoint.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class FaultInjectorTest {

  private final FaultInjector faults = injector(true);

  @Test
  void letsCallsThroughUntilAFaultIsInjected() {
    assertThat(faults.current()).isEqualTo(FaultInjector.Fault.NONE);
    assertThatCode(faults::beforeCall).doesNotThrowAnyException();
  }

  @Test
  void anOutageFailsCallsAtOnceUntilItIsCleared() {
    faults.inject(FaultInjector.Fault.OUTAGE);
    assertThatExceptionOfType(LlmException.class)
        .isThrownBy(faults::beforeCall)
        .returns(LlmException.Kind.SERVER_ERROR, LlmException::kind);

    faults.inject(FaultInjector.Fault.NONE);
    assertThatCode(faults::beforeCall).doesNotThrowAnyException();
  }

  @Test
  void aTimeoutEndsEarlyWhenTheCallIsCancelled() {
    faults.inject(FaultInjector.Fault.TIMEOUT);

    Thread.currentThread().interrupt(); // what the gateway does at its deadline
    assertThatExceptionOfType(LlmException.class)
        .isThrownBy(faults::beforeCall)
        .returns(LlmException.Kind.TIMEOUT, LlmException::kind);
    assertThat(Thread.interrupted()).isTrue();
  }

  @Test
  void refusesToInjectWhenNotEnabled() {
    FaultInjector disabled = injector(false);

    assertThat(disabled.isEnabled()).isFalse();
    assertThatIllegalStateException().isThrownBy(() -> disabled.inject(FaultInjector.Fault.OUTAGE));
    assertThatCode(disabled::beforeCall).doesNotThrowAnyException();
  }

  private static FaultInjector injector(boolean enabled) {
    Duration unused = Duration.ofSeconds(1);
    return new FaultInjector(AgentFixture.properties(unused, unused, enabled));
  }
}
