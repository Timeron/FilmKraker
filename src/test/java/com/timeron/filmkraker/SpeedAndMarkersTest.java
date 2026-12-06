package com.timeron.filmkraker;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SpeedAndMarkersTest {

    @Test
    void parsesSpeedInManyForms() {
        assertEquals(2.0, FilmKrakerApp.parseSpeed("2"));
        assertEquals(2.0, FilmKrakerApp.parseSpeed("2x"));
        assertEquals(2.5, FilmKrakerApp.parseSpeed("2,5"));
        assertEquals(1.5, FilmKrakerApp.parseSpeed(" 1.5 X "));
        assertEquals(3.0, FilmKrakerApp.parseSpeed("3×"));
        assertEquals(8.0, FilmKrakerApp.parseSpeed("8"));
        assertEquals(0.1, FilmKrakerApp.parseSpeed("0.1"));
    }

    @Test
    void rejectsInvalidSpeed() {
        assertNull(FilmKrakerApp.parseSpeed(""));
        assertNull(FilmKrakerApp.parseSpeed("abc"));
        assertNull(FilmKrakerApp.parseSpeed("0"));
        assertNull(FilmKrakerApp.parseSpeed("9"));
        assertNull(FilmKrakerApp.parseSpeed("-2"));
    }

    @Test
    void formatsSpeed() {
        assertEquals("1x", FilmKrakerApp.formatSpeed(1));
        assertEquals("1.5x", FilmKrakerApp.formatSpeed(1.5));
        assertEquals("0.25x", FilmKrakerApp.formatSpeed(0.25));
        assertEquals("4x", FilmKrakerApp.formatSpeed(4));
    }

    @Test
    void markersStaySortedWithoutDuplicates() {
        CutModel m = new CutModel();
        m.reset(60);
        assertEquals(1, m.addMarker(30));
        assertEquals(1, m.addMarker(10));
        assertEquals(3, m.addMarker(45.123));
        assertEquals(-1, m.addMarker(30.004));
        assertEquals(List.of(10.0, 30.0, 45.123), m.getMarkers());
        assertEquals(30.0, m.neighbourMarker(20, 1));
        assertEquals(10.0, m.neighbourMarker(20, -1));
        assertEquals(30.0, m.neighbourMarker(45.123, -1));
        assertNull(m.neighbourMarker(45.123, 1));
        assertNull(m.neighbourMarker(10, -1));
        m.reset(60);
        assertEquals(0, m.getMarkers().size());
    }
}
