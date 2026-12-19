package dev.arjunkadam.stocksense.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import dev.arjunkadam.stocksense.alerts.LoggingEmailSender;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProductCsvServiceTest {

  @Test
  void neutralisesSpreadsheetFormulas() {
    assertThat(ProductCsvService.cell("=1+1")).isEqualTo("'=1+1");
    assertThat(ProductCsvService.cell("+91 512")).isEqualTo("'+91 512");
    assertThat(ProductCsvService.cell("-5")).isEqualTo("'-5");
    assertThat(ProductCsvService.cell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
    assertThat(ProductCsvService.cell("MS sheet")).isEqualTo("MS sheet");
    assertThat(ProductCsvService.cell("")).isEmpty();
    assertThat(ProductCsvService.cell(null)).isNull();
  }

  @Test
  void loggingEmailSenderNeverThrows() {
    new LoggingEmailSender().send(List.of("a@b.example"), "subject", "body");
  }
}
