package com.festaura.service;

import com.festaura.dao.UserDAO;
import com.festaura.model.User;
import com.festaura.util.AppConfig;
import com.festaura.util.PasswordUtil;

import java.nio.file.Path;
import java.nio.file.Paths;

/** Account and environment settings: change password, e-mail status, test e-mail. Never exposes credentials. */
public class SettingsService {

    private final UserDAO userDAO;
    private final EmailService email;

    public SettingsService() {
        this(new UserDAO(), new EmailService());
    }

    public SettingsService(UserDAO userDAO, EmailService email) {
        this.userDAO = userDAO;
        this.email = email;
    }

    /** Verifies the current password, then stores a hash of the new one. */
    public void changePassword(User me, String current, String next, String confirm) {
        if (current == null || current.isEmpty()) throw new ValidationException("Enter your current password.");
        String error = validateNewPassword(current, next, confirm);
        if (error != null) throw new ValidationException(error);
        User stored = userDAO.findById(me.getUserId());
        if (stored == null || !PasswordUtil.verify(current, stored.getPasswordHash())) {
            throw new ValidationException("Your current password is not correct.");
        }
        String hash = PasswordUtil.hash(next);
        userDAO.updatePassword(me.getUserId(), hash);
        me.setPasswordHash(hash);
    }

    /** User-facing problem with the new password, or null when it is fine. */
    public static String validateNewPassword(String current, String next, String confirm) {
        if (next == null || next.length() < UserService.MIN_PASSWORD_LENGTH) {
            return "New password must be at least " + UserService.MIN_PASSWORD_LENGTH + " characters.";
        }
        if (!next.equals(confirm)) return "The two new passwords don't match.";
        if (next.equals(current)) return "Choose a password different from the current one.";
        return null;
    }

    /** One line describing e-mail delivery; shows the host only, never the username or password. */
    public String emailStatus() {
        if (!email.isConfigured()) {
            return "Not configured: emails are only logged. Copy email.properties.example to email.properties to enable sending.";
        }
        return "Configured: sending through " + AppConfig.loadEmailProperties().getProperty("smtp.host", "").trim();
    }

    /** Sends a short message to the user's own address so they can check the setup. */
    public boolean sendTestEmail(User me) {
        return email.send(new EmailService.MailMessage(me.getEmail(), "FestAura test email",
                "Hi " + me.getFullName() + ",\n\nThis is a test message from FestAura. Email sending works.\n\nTeam FestAura"),
                "TEST");
    }

    public static Path dataFolder() {
        return Paths.get(System.getProperty("user.home"), ".festaura");
    }
}
