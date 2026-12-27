package io.github.vojtechjanku.overpowered.user;

import io.github.vojtechjanku.overpowered.user.AccountLinks.NewLink;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the links by email, in plain text. Without a mail password (a local run, or a server whose
 * owner hasn't set email up) nothing is sent, and the pages don't offer it.
 */
@Component
class AccountMail {

    private static final Logger log = LoggerFactory.getLogger(AccountMail.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final boolean available;
    private final String siteUrl;
    private final String from;

    AccountMail(ObjectProvider<JavaMailSender> sender,
                @Value("${spring.mail.password:}") String password,
                @Value("${overpowered.site-url}") String siteUrl,
                @Value("${overpowered.mail-from}") String from) {
        this.sender = sender;
        this.available = !password.isBlank();
        this.siteUrl = siteUrl;
        this.from = from;
    }

    public boolean available() {
        return available;
    }

    /**
     * After the commit, so a link is never in a mailbox but not in the database. In the background:
     * the page answers at once, and equally fast whether or not there was somebody to write to.
     */
    @Async
    @TransactionalEventListener
    public void send(NewLink link) {
        var mail = new SimpleMailMessage();
        mail.setFrom("Overpowered <" + from + ">");
        mail.setTo(link.email());
        // The token comes after a #, which a browser never sends to a server, so it is in no log.
        switch (link.purpose()) {
            case CONFIRM_EMAIL -> {
                mail.setSubject("Overpowered: confirm your email");
                mail.setText("""
                        The player %s wants to use this address on Overpowered, to log in with it and \
                        to set a new password if they ever forget it.

                        Confirm it here, within a day:
                        %s/confirm-email.html#%s

                        If that isn't you, ignore this email.
                        """.formatted(link.username(), siteUrl, link.token()));
            }
            case RESET_PASSWORD -> {
                mail.setSubject("Overpowered: set a new password");
                mail.setText("""
                        Someone asked for a new password for the player %s on Overpowered.

                        Set it here, within an hour:
                        %s/reset.html#%s

                        If it wasn't you, ignore this email. Your password stays as it is.
                        """.formatted(link.username(), siteUrl, link.token()));
            }
        }
        try {
            sender.getObject().send(mail);
        } catch (MailException e) {
            // Without the link: whoever reads the log could use it.
            log.error("Could not send a {} email: {}", link.purpose(), e.getMessage());
        }
    }
}
