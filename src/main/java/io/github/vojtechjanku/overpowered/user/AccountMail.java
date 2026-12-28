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
                mail.setSubject("Confirm your email address for Overpowered");
                mail.setText("""
                        Hello %s,

                        Please confirm that this email address belongs to your Overpowered account:

                        %s/confirm-email.html#%s

                        The link works once and expires in 24 hours. After that step, you can use \
                        this address to log in and to reset your password.

                        If you didn't request this, you can ignore this email. The address won't be \
                        added to any account unless you confirm it.
                        %s""".formatted(link.username(), siteUrl, link.token(), signature()));
            }
            case RESET_PASSWORD -> {
                mail.setSubject("Reset your Overpowered password");
                mail.setText("""
                        Hello %s,

                        We received a request to reset the password for your Overpowered account. To \
                        choose a new password, open this link:

                        %s/reset.html#%s

                        The link works once and expires in 1 hour.

                        If you didn't request this, you can ignore this email. Your password will \
                        stay the same.
                        %s""".formatted(link.username(), siteUrl, link.token(), signature()));
            }
        }
        try {
            sender.getObject().send(mail);
        } catch (MailException e) {
            // Without the link: whoever reads the log could use it.
            log.error("Could not send a {} email: {}", link.purpose(), e.getMessage());
        }
    }

    /** The end of every email. */
    private String signature() {
        return """

                Overpowered
                %s

                This is an automated message. Replies to this address are not read.
                """.formatted(siteUrl);
    }
}
