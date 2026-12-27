package io.github.vojtechjanku.overpowered;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Every email the app sends in a test. Emails go out in the background, so a test waits for one. */
public class TestMailbox extends JavaMailSenderImpl {

    private static final Pattern TOKEN = Pattern.compile("\\.html#(\\S+)");

    private final BlockingQueue<SimpleMailMessage> sent = new LinkedBlockingQueue<>();

    @Override
    public void send(SimpleMailMessage message) {
        sent.add(new SimpleMailMessage(message));
    }

    /** The next email to {@code address}. Emails to others are dropped on the way: they are of earlier tests. */
    public SimpleMailMessage next(String address) throws InterruptedException {
        for (SimpleMailMessage mail; (mail = sent.poll(10, TimeUnit.SECONDS)) != null; ) {
            if (address.equals(mail.getTo()[0])) {
                return mail;
            }
        }
        throw new AssertionError("No email came to " + address);
    }

    /** The secret part of the link in the next email to {@code address}. */
    public String nextToken(String address) throws InterruptedException {
        return tokenIn(next(address));
    }

    public static String tokenIn(SimpleMailMessage mail) {
        Matcher matcher = TOKEN.matcher(mail.getText());
        if (!matcher.find()) {
            throw new AssertionError("No link in: " + mail.getText());
        }
        return matcher.group(1);
    }
}
