package dev.arjunkadam.stocksense.stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.arjunkadam.stocksense.common.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class StockServiceTest {

  private static StockService.Command cmd(MovementType type, Long from, Long to, String qty) {
    return new StockService.Command(type, 1L, from, to, qty == null ? null : new BigDecimal(qty), null, null, null);
  }

  @ParameterizedTest(name = "{0} from={1} to={2} qty={3} valid={4}")
  @CsvSource(nullValues = "-", value = {
      "IN,         -, 1, 1,     true",
      "IN,         1, 1, 1,     false",
      "IN,         1, -, 1,     false",
      "OUT,        1, -, 2.5,   true",
      "OUT,        -, 1, 1,     false",
      "TRANSFER,   1, 2, 1,     true",
      "TRANSFER,   1, 1, 1,     false",
      "TRANSFER,   -, 2, 1,     false",
      "ADJUSTMENT, 1, -, 1,     true",
      "ADJUSTMENT, -, 1, 1,     true",
      "ADJUSTMENT, 1, 2, 1,     false",
      "ADJUSTMENT, -, -, 1,     false",
      "IN,         -, 1, 0,     false",
      "IN,         -, 1, -3,    false",
      "IN,         -, 1, 0.0005, false",
      "IN,         -, 1, -,     false",
  })
  void validatesMovementShape(MovementType type, Long from, Long to, String qty, boolean valid) {
    var c = cmd(type, from, to, qty);
    if (valid) {
      assertThatCode(() -> StockService.validateShape(c)).doesNotThrowAnyException();
    } else {
      assertThatThrownBy(() -> StockService.validateShape(c)).isInstanceOf(ApiException.class)
          .extracting(e -> ((ApiException) e).getStatus().value()).isEqualTo(400);
    }
  }

  @Test
  void stockLevelKeepsReservedWithinQuantity() {
    StockLevel level = new StockLevel(new StockKey(1L, 2L));
    Instant t = Instant.now();
    level.add(new BigDecimal("10"), t);
    level.reserve(new BigDecimal("4"), t);
    assertThat(level.available()).isEqualByComparingTo("6");
    level.remove(new BigDecimal("3"), true, t);
    assertThat(level.getQuantity()).isEqualByComparingTo("7");
    assertThat(level.getReserved()).isEqualByComparingTo("1");
    level.release(new BigDecimal("5"), t);
    assertThat(level.getReserved()).isEqualByComparingTo("0");
  }

  @Test
  void stockKeysSortByProductThenWarehouse() {
    assertThat(new StockKey(1L, 9L)).isLessThan(new StockKey(2L, 1L));
    assertThat(new StockKey(2L, 1L)).isLessThan(new StockKey(2L, 3L));
  }
}
