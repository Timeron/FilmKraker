package com.timeron.filmkraker;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RatingNameTest {

    @Test
    void addsPlusesForStars() {
        assertEquals("Wakacje+++", FilmKrakerApp.withRating("Wakacje", 3));
        assertEquals("Wakacje", FilmKrakerApp.withRating("Wakacje", 0));
    }

    @Test
    void replacesExistingPluses() {
        assertEquals("Wakacje++", FilmKrakerApp.withRating("Wakacje+++++", 2));
        assertEquals("Wakacje+++++", FilmKrakerApp.withRating("Wakacje+", 5));
        assertEquals("Wakacje", FilmKrakerApp.withRating("Wakacje++", 0));
        assertEquals("C++ kurs+", FilmKrakerApp.withRating("C++ kurs", 1));
    }

    @Test
    void countsTrailingPluses() {
        assertEquals(0, FilmKrakerApp.trailingPluses("film"));
        assertEquals(3, FilmKrakerApp.trailingPluses("film+++"));
        assertEquals(1, FilmKrakerApp.trailingPluses("a+b+"));
    }

    @Test
    void outputAndRenameNames() {
        Path in = Path.of("dir", "Wakacje 2026++.mov");
        assertEquals("CUT_Wakacje 2026++++.mp4", FilmKrakerApp.outputFor(in, 4).getFileName().toString());
        assertEquals("Wakacje 2026+.mov", FilmKrakerApp.renameTarget(in, 1).getFileName().toString());
        assertEquals("Wakacje 2026.mov", FilmKrakerApp.renameTarget(in, 0).getFileName().toString());
    }
}
