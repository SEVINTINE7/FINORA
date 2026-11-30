package lk.finora.api.user;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * T74/D78: email-change code and change notice, plain text EN/SI, over the same FINORA_MAIL_* SMTP
 * transport as the T61 reset mail. No SMTP exception, recipient or code is logged.
 */
@Component
class ProfileChangeMailer {
    private static final Logger log = LoggerFactory.getLogger(ProfileChangeMailer.class);
    private final JavaMailSender sender;
    private final String from;
    private final boolean configured;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), task -> {
                Thread thread = new Thread(task, "finora-profile-mail");
                thread.setDaemon(true);
                return thread;
            });

    ProfileChangeMailer(JavaMailSender sender, @Value("${FINORA_MAIL_HOST:}") String host,
            @Value("${FINORA_MAIL_FROM:}") String from) {
        this.sender = sender;
        this.from = from;
        this.configured = !host.isBlank() && !from.isBlank();
    }

    /** The 6-digit code, sent to the new address. */
    void sendCode(String newEmail, String language, String code) {
        if ("SI".equals(language)) {
            deliver(newEmail, "FINORA - ඊමේල් ලිපිනය තහවුරු කිරීම",
                    "ඔබගේ නව ඊමේල් ලිපිනය තහවුරු කිරීමේ කේතය: " + code
                            + "\nමෙම කේතය මිනිත්තු 15කින් කල් ඉකුත් වේ.");
        } else {
            deliver(newEmail, "FINORA - Confirm your new email",
                    "Email change code: " + code + "\nExpires 15 minutes after the request.");
        }
    }

    /** Tells the old address that the sign-in email changed. The new address is not included. */
    void sendNotice(String oldEmail, String language) {
        if ("SI".equals(language)) {
            deliver(oldEmail, "FINORA - ඔබගේ ඊමේල් ලිපිනය වෙනස් කරන ලදී",
                    "ඔබගේ FINORA ගිණුමේ ඊමේල් ලිපිනය වෙනස් කරන ලදී."
                            + "\nඔබ මෙය නොකළේ නම්, යෙදුමේ සහාය හරහා අප හා සම්බන්ධ වන්න.");
        } else {
            deliver(oldEmail, "FINORA - Your email was changed",
                    "The sign-in email of your FINORA account was changed."
                            + "\nIf you did not do this, contact us through Support in the app.");
        }
    }

    private void deliver(String to, String subject, String text) {
        if (!configured) return;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            executor.execute(() -> {
                try {
                    sender.send(message);
                } catch (RuntimeException failed) {
                    // Mail exceptions can contain addresses and message content. Never log the exception.
                    log.warn("Profile change mail delivery failed");
                }
            });
        } catch (RejectedExecutionException busy) {
            log.warn("Profile change mail queue unavailable");
        }
    }

    @PreDestroy
    void close() { executor.shutdownNow(); }
}
