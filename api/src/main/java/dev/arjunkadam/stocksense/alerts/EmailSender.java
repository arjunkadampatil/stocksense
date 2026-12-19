package dev.arjunkadam.stocksense.alerts;

import java.util.List;

/** Outgoing email. The default implementation only logs; plug in SMTP or an email API by providing another bean. */
public interface EmailSender {

  void send(List<String> to, String subject, String body);
}
