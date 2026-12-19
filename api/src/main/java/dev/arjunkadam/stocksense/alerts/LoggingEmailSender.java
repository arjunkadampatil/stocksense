package dev.arjunkadam.stocksense.alerts;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sends nothing: records what would have been sent, so alerts work without an email provider. */
public class LoggingEmailSender implements EmailSender {

  private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

  @Override
  public void send(List<String> to, String subject, String body) {
    log.info("Email not sent (no provider configured) to={} subject=\"{}\"", to, subject);
  }
}
