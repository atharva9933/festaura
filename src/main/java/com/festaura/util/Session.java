package com.festaura.util;

import com.festaura.model.User;

/** Holds whoever is currently logged in, for the lifetime of the app. */
public class Session {

    private static User currentUser;

    public static void setCurrentUser(User user) {
        currentUser = user;
    }

    public static User getCurrentUser() {
        return currentUser;
    }

    public static void clear() {
        currentUser = null;
    }
}
