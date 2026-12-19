package dev.arjunkadam.stocksense.alerts;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class AlertsConfig {

  @Bean
  @ConditionalOnMissingBean(EmailSender.class)
  EmailSender emailSender() {
    return new LoggingEmailSender();
  }
}
