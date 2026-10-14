package com.festaura.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Optional settings from the git-ignored email.properties; missing file means empty settings. */
public final class AppConfig {

    private AppConfig() {
    }

    public static Properties loadEmailProperties() {
        Properties props = new Properties();
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream("email.properties")) {
            if (in != null) props.load(in);
        } catch (IOException e) {
            // treat an unreadable file like a missing one: log-only mode
        }
        return props;
    }
}
