package lk.finora.api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class ProfileChangeMailerTest {
    @Test void codeAndNoticeInEnglishAndSinhala() {
        JavaMailSender sender = mock(JavaMailSender.class);
        var mailer = new ProfileChangeMailer(sender, "smtp.example.test", "no-reply@example.test");
        try {
            mailer.sendCode("new@example.test", "EN", "012345");
            mailer.sendCode("nava@example.test", "SI", "987654");
            mailer.sendNotice("old@example.test", "EN");
            mailer.sendNotice("parana@example.test", "SI");
            var captured = ArgumentCaptor.forClass(SimpleMailMessage.class);
            verify(sender, timeout(5000).times(4)).send(captured.capture());
            var m = captured.getAllValues();
            assertThat(m.get(0).getTo()).containsExactly("new@example.test");
            assertThat(m.get(0).getText()).isEqualTo("Email change code: 012345\nExpires 15 minutes after the request.");
            assertThat(m.get(1).getText()).contains("987654", "15", "ඊමේල්");
            assertThat(m.get(2).getTo()).containsExactly("old@example.test");
            assertThat(m.get(2).getText()).contains("was changed").doesNotContain("@");
            assertThat(m.get(3).getText()).contains("ඊමේල්").doesNotContain("@");
            assertThat(m).allSatisfy(message -> assertThat(message.getFrom()).isEqualTo("no-reply@example.test"));
        } finally { mailer.close(); }
    }

    @Test void missingConfigurationNeverSendsMail() {
        JavaMailSender sender = mock(JavaMailSender.class);
        var mailer = new ProfileChangeMailer(sender, "", "no-reply@example.test");
        try {
            mailer.sendCode("new@example.test", "EN", "012345");
            mailer.sendNotice("old@example.test", "EN");
        } finally { mailer.close(); }
        verifyNoInteractions(sender);
    }
}
