package com.timeron.filmkraker;

import java.io.InputStream;
import java.util.Properties;

/**
 * Wersja i data budowania aplikacji. Plik version.properties uzupełnia Maven
 * (filtrowanie zasobów) wartościami z pom.xml.
 */
public final class AppInfo {

    public static final String NAME = "FilmKraker";
    public static final String VERSION;
    public static final String BUILD_DATE;

    static {
        Properties p = new Properties();
        try (InputStream in = AppInfo.class.getResourceAsStream("version.properties")) {
            if (in != null) p.load(in);
        } catch (Exception ignored) {
        }
        VERSION = clean(p.getProperty("version"), "dev");
        BUILD_DATE = clean(p.getProperty("buildDate"), "");
    }

    private AppInfo() {}

    /** Pomija wartości niepodstawione przez Mavena (np. przy uruchomieniu z IDE bez Mavena). */
    private static String clean(String value, String fallback) {
        if (value == null || value.isBlank() || value.contains("${")) return fallback;
        return value.trim();
    }

    /** Np. "FilmKraker 1.0.3". */
    public static String title() {
        return NAME + " " + VERSION;
    }
}
