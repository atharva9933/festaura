package com.festaura.service;

import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.User;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailServiceTest {

    record LogEntry(String to, String subject, String trigger, boolean sent, String error) {
    }

    static class FakeLogDAO extends EmailLogDAO {
        final List<LogEntry> entries = new ArrayList<>();
        boolean failing;

        @Override
        public void insert(String recipient, String subject, String triggerType, boolean sent, String error) {
            if (failing) throw new RuntimeException("db down");
            entries.add(new LogEntry(recipient, subject, triggerType, sent, error));
        }
    }

    static class FakeRegistrationDAO extends RegistrationDAO {
        final List<Registration> active = new ArrayList<>();

        @Override
        public List<Registration> findActiveByEvent(int eventId) {
            return active;
        }
    }

    static class RecordingTransport implements EmailService.MailTransport {
        final List<EmailService.MailMessage> sent = new ArrayList<>();
        String failFor;

        @Override
        public void send(EmailService.MailMessage m) throws Exception {
            if (m.to().equals(failFor)) throw new Exception("550 mailbox unavailable");
            sent.add(m);
        }
    }

    private final FakeLogDAO log = new FakeLogDAO();
    private final FakeRegistrationDAO regs = new FakeRegistrationDAO();
    private final RecordingTransport transport = new RecordingTransport();
    private final EmailService svc = new EmailService(transport, log, regs);

    private static User user(String name, String email) {
        User u = new User();
        u.setFullName(name);
        u.setEmail(email);
        return u;
    }

    private static Event event() {
        Event e = new Event();
        e.setEventId(3);
        e.setName("CodeBlitz");
        e.setStatus(EventStatus.REG_OPEN);
        return e;
    }

    private static Registration reg(String name, String email) {
        Registration r = new Registration();
        r.setParticipantName(name);
        r.setParticipantEmail(email);
        return r;
    }

    @Test
    void successfulSendIsLoggedAsSent() {
        assertTrue(svc.sendRegistrationConfirmation(user("Asha", "asha@x.com"), event()));
        assertEquals(1, transport.sent.size());
        assertTrue(transport.sent.get(0).body().contains("CodeBlitz"));
        assertEquals(new LogEntry("asha@x.com", "Registration confirmed: CodeBlitz",
                EmailService.TRIGGER_REGISTRATION, true, null), log.entries.get(0));
    }

    @Test
    void transportFailureIsLoggedNotThrown() {
        transport.failFor = "bad@x.com";
        assertFalse(svc.send(new EmailService.MailMessage("bad@x.com", "Hi", "body"), "T"));
        LogEntry e = log.entries.get(0);
        assertFalse(e.sent());
        assertEquals("550 mailbox unavailable", e.error());
    }

    @Test
    void missingRecipientIsFailureNotCrash() {
        assertFalse(svc.send(new EmailService.MailMessage(" ", "Hi", "body"), "T"));
        assertFalse(svc.send(new EmailService.MailMessage(null, "Hi", "body"), "T"));
        assertEquals(0, transport.sent.size());
        assertEquals("No recipient address", log.entries.get(0).error());
    }

    @Test
    void logFailureDoesNotHideSendResult() {
        log.failing = true;
        assertTrue(svc.send(new EmailService.MailMessage("a@x.com", "Hi", "body"), "T"));
    }

    @Test
    void statusChangeEmailsEveryRegistrantAndCountsDeliveries() {
        regs.active.add(reg("A", "a@x.com"));
        regs.active.add(reg("B", "bad@x.com"));
        regs.active.add(reg("C", "c@x.com"));
        transport.failFor = "bad@x.com";

        int delivered = svc.notifyStatusChange(event(), EventStatus.REG_CLOSED);

        assertEquals(2, delivered);
        assertEquals(3, log.entries.size());
        assertTrue(log.entries.stream().allMatch(e -> e.trigger().equals(EmailService.TRIGGER_STATUS)));
        assertEquals("CodeBlitz is now: Registration Closed", transport.sent.get(0).subject());
    }

    @Test
    void entryPassCarriesPngAttachment() {
        byte[] png = {1, 2, 3};
        assertTrue(svc.sendEntryPass(user("Asha", "asha@x.com"), png));
        EmailService.Attachment a = transport.sent.get(0).attachments().get(0);
        assertEquals("image/png", a.mimeType());
        assertEquals(3, a.data().length);
        assertEquals(EmailService.TRIGGER_ENTRY_PASS, log.entries.get(0).trigger());
    }

    @Test
    void blankSmtpHostMeansNotConfiguredAndNothingIsSent() {
        Properties empty = new Properties();
        EmailService.MailTransport t = EmailService.transportFrom(empty);
        assertInstanceOf(EmailService.NotConfiguredTransport.class, t);

        EmailService unconfigured = new EmailService(t, log, regs);
        assertFalse(unconfigured.isConfigured());
        assertFalse(unconfigured.sendEntryPass(user("A", "a@x.com"), new byte[]{1}));
        assertEquals(EmailService.NotConfiguredTransport.REASON, log.entries.get(0).error());

        Properties smtp = new Properties();
        smtp.setProperty("smtp.host", "smtp.example.com");
        assertInstanceOf(EmailService.SmtpTransport.class, EmailService.transportFrom(smtp));
    }
}
