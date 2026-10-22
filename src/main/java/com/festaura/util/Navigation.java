package com.festaura.util;

import com.festaura.model.Role;
import com.festaura.model.User;

/** Role-based landing screens (Screens 2, 5, 7, 14 and the judge/volunteer/sponsor views). */
public final class Navigation {

    private Navigation() {
    }

    public static String homeFxml(Role role) {
        return switch (role) {
            case SUPER_ADMIN -> "/fxml/dashboard_super_admin.fxml";
            case COORDINATOR -> "/fxml/dashboard_coordinator.fxml";
            case EVENT_MANAGER -> "/fxml/dashboard_event_manager.fxml";
            case PARTICIPANT -> "/fxml/dashboard_participant.fxml";
            case JUDGE, VOLUNTEER, SPONSOR -> "/fxml/dashboard_role.fxml";
        };
    }

    public static String homeTitle(Role role) {
        return "FestAura — " + role.name().replace('_', ' ');
    }

    public static void goHome() {
        User u = Session.getCurrentUser();
        if (u == null) {
            logout();
        } else {
            SceneManager.switchScene(homeFxml(u.getRole()), homeTitle(u.getRole()));
        }
    }

    public static void openSettings() {
        SceneManager.switchScene("/fxml/settings.fxml", "FestAura — Settings");
    }

    public static void logout() {
        Session.clear();
        SceneManager.switchScene("/fxml/login.fxml", "FestAura — Login");
    }
}
