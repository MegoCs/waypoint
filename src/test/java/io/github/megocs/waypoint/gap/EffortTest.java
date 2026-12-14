package io.github.megocs.waypoint.gap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EffortTest {

  @Test
  void evenTheShortestStepTakesAnHour() {
    assertThat(Effort.of(1, transfer(50)).estimatedHours()).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(ints = {-10, 0, 51, 100})
  void aTransferSavesSomethingButNeverMoreThanHalf(int percent) {
    assertThatIllegalArgumentException().isThrownBy(() -> transfer(percent));
  }

  private static Effort.Transfer transfer(int percent) {
    return new Effort.Transfer(List.of(1), percent, "Shared ideas");
  }
}
