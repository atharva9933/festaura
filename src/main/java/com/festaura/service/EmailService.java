package com.festaura.service;

import com.festaura.dao.EmailLogDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Registration;
import com.festaura.model.User;
import com.festaura.util.AppConfig;
import jakarta.activation.DataHandler;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;

import java.util.List;
import java.util.Properties;

/**
 * Feature 19 emails. Sending never throws: every attempt, good or bad, lands in email_logs,
 * so a mail outage can't break registration or status changes.
 */
public class EmailService {

    public static final String TRIGGER_REGISTRATION = "REGISTRATION_CONFIRMED";
    public static final String TRIGGER_STATUS = "EVENT_STATUS_CHANGED";
    public static final String TRIGGER_ENTRY_PASS = "ENTRY_PASS";
    public static final String TRIGGER_ID_CARD = "ID_CARD";
    public static final String TRIGGER_RESULT = "RESULT_DECLARED";
    public static final String TRIGGER_TEAM_REQUEST = "TEAM_REQUEST";
    public static final String TRIGGER_SCHEDULE = "SCHEDULE_CHANGED";

    public record Attachment(String filename, String mimeType, byte[] data) {
    }

    public record MailMessage(String to, String subject, String body, List<Attachment> attachments) {
        public MailMessage(String to, String subject, String body) {
            this(to, subject, body, List.of());
        }
    }

    /** Delivers one message or throws; swapped for a fake in tests. */
    public interface MailTransport {
        void send(MailMessage message) throws Exception;
    }

    /** Used when SMTP isn't configured. */
    public static class NotConfiguredTransport implements MailTransport {
        public static final String REASON = "SMTP not configured (see email.properties.example)";

        @Override
        public void send(MailMessage message) {
            throw new IllegalStateException(REASON);
        }
    }

    /** Real delivery through jakarta.mail. */
    public static class SmtpTransport implements MailTransport {
        private final Properties config;

        public SmtpTransport(Properties config) {
            this.config = config;
        }

        @Override
        public void send(MailMessage m) throws Exception {
            Properties p = new Properties();
            p.put("mail.smtp.host", config.getProperty("smtp.host").trim());
            p.put("mail.smtp.port", config.getProperty("smtp.port", "587").trim());
            p.put("mail.smtp.starttls.enable", config.getProperty("smtp.starttls", "true").trim());
            p.put("mail.smtp.connectiontimeout", "10000");
            p.put("mail.smtp.timeout", "15000");
            String user = config.getProperty("smtp.user", "").trim();
            String password = config.getProperty("smtp.password", "");
            Session session;
            if (user.isEmpty()) {
                session = Session.getInstance(p);
            } else {
                p.put("mail.smtp.auth", "true");
                session = Session.getInstance(p, new Authenticator() {
                    @Override
                    protected PasswordAuthentication getPasswordAuthentication() {
                        return new PasswordAuthentication(user, password);
                    }
                });
            }
            MimeMessage msg = new MimeMessage(session);
            msg.setFrom(new InternetAddress(config.getProperty("mail.from", user)));
            msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(m.to(), false));
            msg.setSubject(m.subject(), "UTF-8");
            MimeMultipart parts = new MimeMultipart();
            MimeBodyPart text = new MimeBodyPart();
            text.setText(m.body(), "UTF-8");
            parts.addBodyPart(text);
            for (Attachment a : m.attachments()) {
                MimeBodyPart part = new MimeBodyPart();
                part.setDataHandler(new DataHandler(new ByteArrayDataSource(a.data(), a.mimeType())));
                part.setFileName(a.filename());
                parts.addBodyPart(part);
            }
            msg.setContent(parts);
            Transport.send(msg);
        }
    }

    private final MailTransport transport;
    private final EmailLogDAO logDAO;
    private final RegistrationDAO registrationDAO;

    public EmailService() {
        this(transportFrom(AppConfig.loadEmailProperties()), new EmailLogDAO(), new RegistrationDAO());
    }

    public EmailService(MailTransport transport, EmailLogDAO logDAO, RegistrationDAO registrationDAO) {
        this.transport = transport;
        this.logDAO = logDAO;
        this.registrationDAO = registrationDAO;
    }

    static MailTransport transportFrom(Properties config) {
        String host = config.getProperty("smtp.host", "").trim();
        return host.isEmpty() ? new NotConfiguredTransport() : new SmtpTransport(config);
    }

    public boolean isConfigured() {
        return !(transport instanceof NotConfiguredTransport);
    }

    /** Sends and logs one message. Returns whether it was delivered; never throws. */
    public boolean send(MailMessage message, String trigger) {
        boolean sent = false;
        String error = null;
        if (message.to() == null || message.to().isBlank()) {
            error = "No recipient address";
        } else {
            try {
                transport.send(message);
                sent = true;
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
        }
        try {
            logDAO.insert(message.to() == null ? "" : message.to(), message.subject(), trigger, sent, error);
        } catch (RuntimeException e) {
            // the log is best-effort; the send result is what callers care about
        }
        return sent;
    }

    public boolean sendRegistrationConfirmation(User participant, Event event) {
        String body = "Hi " + participant.getFullName() + ",\n\n"
                + "You are registered for " + event.getName() + ".\n"
                + "When: " + when(event) + "\n"
                + "Venue: " + (event.getVenueName() == null ? "to be announced" : event.getVenueName()) + "\n\n"
                + "Your QR entry pass is available on your FestAura dashboard under \"My QR Pass\".\n\n"
                + "See you at the fest!\nTeam FestAura";
        return send(new MailMessage(participant.getEmail(), "Registration confirmed: " + event.getName(), body),
                TRIGGER_REGISTRATION);
    }

    /** Tells every active registrant that the event moved to a new status; returns how many were delivered. */
    public int notifyStatusChange(Event event, EventStatus newStatus) {
        List<Registration> recipients = registrationDAO.findActiveByEvent(event.getEventId());
        int delivered = 0;
        for (Registration r : recipients) {
            String body = "Hi " + r.getParticipantName() + ",\n\n"
                    + "The status of " + event.getName() + " has changed to: " + newStatus.getLabel() + ".\n"
                    + "When: " + when(event) + "\n\nTeam FestAura";
            if (send(new MailMessage(r.getParticipantEmail(),
                    event.getName() + " is now: " + newStatus.getLabel(), body), TRIGGER_STATUS)) {
                delivered++;
            }
        }
        return delivered;
    }

    public boolean sendEntryPass(User participant, byte[] qrPng) {
        String body = "Hi " + participant.getFullName() + ",\n\n"
                + "Your FestAura entry pass is attached. Show the QR code to the volunteer at the gate.\n\n"
                + "Team FestAura";
        return send(new MailMessage(participant.getEmail(), "Your FestAura entry pass", body,
                List.of(new Attachment("festaura-pass.png", "image/png", qrPng))), TRIGGER_ENTRY_PASS);
    }

    public boolean sendIdCard(User participant, byte[] pdf) {
        String body = "Hi " + participant.getFullName() + ",\n\n"
                + "Your FestAura ID card is attached. Keep it handy together with your QR pass.\n\n"
                + "Team FestAura";
        return send(new MailMessage(participant.getEmail(), "Your FestAura ID card", body,
                List.of(new Attachment("festaura-id-card.pdf", "application/pdf", pdf))), TRIGGER_ID_CARD);
    }

    /** Tells every active registrant that the event moved; returns how many were delivered. */
    public int notifyScheduleChange(Event event) {
        int delivered = 0;
        for (Registration r : registrationDAO.findActiveByEvent(event.getEventId())) {
            String body = "Hi " + r.getParticipantName() + ",\n\n"
                    + "The schedule of " + event.getName() + " has changed.\n"
                    + "New time: " + when(event) + "\n"
                    + "Venue: " + (event.getVenueName() == null ? "to be announced" : event.getVenueName()) + "\n\nTeam FestAura";
            if (send(new MailMessage(r.getParticipantEmail(), "Schedule change: " + event.getName(), body), TRIGGER_SCHEDULE)) {
                delivered++;
            }
        }
        return delivered;
    }

    /** Tells a team captain that someone asked to join. */
    public boolean sendTeamRequest(User captain, String requesterName, String teamName, String eventName) {
        String body = "Hi " + captain.getFullName() + ",\n\n"
                + requesterName + " would like to join your team \"" + teamName + "\" for " + eventName + ".\n"
                + "Open \"Find a Team\" on your FestAura dashboard to accept or decline.\n\nTeam FestAura";
        return send(new MailMessage(captain.getEmail(), "Team request for " + eventName, body), TRIGGER_TEAM_REQUEST);
    }

    /** Tells a winner their position and attaches the certificate. */
    public boolean sendResult(String name, String email, String eventName, int position, String code, byte[] pdf) {
        String body = "Hi " + name + ",\n\n"
                + "Congratulations! You finished " + CertificateService.ordinal(position).toLowerCase()
                + " in " + eventName + ".\n"
                + "Your certificate is attached. Certificate ID: " + code + "\n\n"
                + "Team FestAura";
        return send(new MailMessage(email, "Results: " + eventName, body,
                List.of(new Attachment("festaura-certificate.pdf", "application/pdf", pdf))), TRIGGER_RESULT);
    }

    private static String when(Event e) {
        if (e.getSlotDate() == null) return "to be announced";
        return e.getSlotDate() + (e.getStartTime() == null ? "" : " " + e.getStartTime());
    }
}
