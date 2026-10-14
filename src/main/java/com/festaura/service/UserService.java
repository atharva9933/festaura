package com.festaura.service;

import com.festaura.dao.UserDAO;
import com.festaura.model.Role;
import com.festaura.model.User;

import java.util.List;
import java.util.regex.Pattern;

public class UserService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^[0-9+\\- ]{7,20}$");
    public static final int MIN_PASSWORD_LENGTH = 8;

    private final UserDAO userDAO;

    public UserService() {
        this(new UserDAO());
    }

    public UserService(UserDAO userDAO) {
        this.userDAO = userDAO;
    }

    /** Returns the user, or null when the email/password don't match. */
    public User login(String email, String password) {
        String e = trim(email);
        if (e.isEmpty() || password == null || password.isEmpty()) {
            throw new ValidationException("Please enter both email and password.");
        }
        return userDAO.authenticate(e, password);
    }

    /** Self-service sign-up from the login screen (Screen 6). */
    public User registerParticipant(String fullName, String email, String phone,
                                    String password, String confirmPassword, Integer collegeId) {
        return create(fullName, email, phone, password, confirmPassword, Role.PARTICIPANT, collegeId);
    }

    /** Super Admin creates coordinator / event manager / judge / volunteer / sponsor accounts. */
    public User createUser(User actor, String fullName, String email, String phone,
                           String password, Role role, Integer collegeId) {
        if (actor == null || actor.getRole() != Role.SUPER_ADMIN) {
            throw new ValidationException("Only the Super Admin can create accounts.");
        }
        return create(fullName, email, phone, password, password, role, collegeId);
    }

    public List<User> participantsOfCollege(int collegeId) {
        return userDAO.findByCollegeAndRole(collegeId, Role.PARTICIPANT);
    }

    public int countParticipants() {
        return userDAO.countByRole(Role.PARTICIPANT);
    }

    private User create(String fullName, String email, String phone, String password,
                        String confirmPassword, Role role, Integer collegeId) {
        String error = validateAccount(fullName, email, phone, password, confirmPassword, role, collegeId);
        if (error != null) throw new ValidationException(error);
        String normalizedEmail = trim(email).toLowerCase();
        if (userDAO.emailExists(normalizedEmail)) {
            throw new ValidationException("An account with this email already exists.");
        }
        User user = new User();
        user.setFullName(trim(fullName));
        user.setEmail(normalizedEmail);
        user.setPhone(trim(phone).isEmpty() ? null : trim(phone));
        user.setRole(role);
        user.setCollegeId(collegeId);
        return userDAO.insert(user, password);
    }

    /** Returns a user-facing error, or null when the input is valid. */
    public static String validateAccount(String fullName, String email, String phone, String password,
                                         String confirmPassword, Role role, Integer collegeId) {
        String name = trim(fullName);
        String mail = trim(email);
        String tel = trim(phone);
        if (name.isEmpty()) return "Full name is required.";
        if (name.length() > 150) return "Full name is too long.";
        if (!EMAIL.matcher(mail).matches() || mail.length() > 150) return "Enter a valid email address.";
        if (!tel.isEmpty() && !PHONE.matcher(tel).matches()) return "Enter a valid phone number.";
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            return "Password must be at least " + MIN_PASSWORD_LENGTH + " characters.";
        }
        if (!password.equals(confirmPassword)) return "Passwords do not match.";
        if (role == null) return "Choose a role.";
        if ((role == Role.PARTICIPANT || role == Role.COORDINATOR) && collegeId == null) {
            return "Choose a college.";
        }
        return null;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
