package com.timeron.filmkraker;

import javafx.application.Application;

/** Punkt startowy (osobna klasa, aby JavaFX działało z classpath, także w .exe). */
public class Launcher {
    public static void main(String[] args) {
        Application.launch(FilmKrakerApp.class, args);
    }
}
