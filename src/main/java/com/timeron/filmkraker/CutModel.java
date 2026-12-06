package com.timeron.filmkraker;

import javafx.beans.Observable;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Stan edycji filmu: długość, przycięcie od przodu/tyłu, wycięcia w środku i pozycja odtwarzania (w sekundach).
 */
public final class CutModel {

    /** Fragmenty krótsze niż ten próg są pomijane przy zapisie. */
    public static final double MIN_KEEP = 0.04;

    public record Range(double start, double end) {
        public double length() {
            return end - start;
        }

        public boolean contains(double t) {
            return t >= start && t < end;
        }
    }

    /** Edytowalny fragment do wycięcia ze środka filmu. */
    public static final class Segment {
        private final DoubleProperty start = new SimpleDoubleProperty();
        private final DoubleProperty end = new SimpleDoubleProperty();

        public Segment(double start, double end) {
            this.start.set(start);
            this.end.set(end);
        }

        public DoubleProperty startProperty() { return start; }
        public DoubleProperty endProperty() { return end; }
        public double getStart() { return start.get(); }
        public double getEnd() { return end.get(); }
        public void setStart(double v) { start.set(v); }
        public void setEnd(double v) { end.set(v); }

        public Range toRange() {
            return new Range(getStart(), getEnd());
        }
    }

    private final DoubleProperty duration = new SimpleDoubleProperty(0);
    private final DoubleProperty trimStart = new SimpleDoubleProperty(0);
    private final DoubleProperty trimEnd = new SimpleDoubleProperty(0);
    private final DoubleProperty playhead = new SimpleDoubleProperty(0);
    private final ObservableList<Segment> cuts =
            FXCollections.observableArrayList(s -> new Observable[]{s.startProperty(), s.endProperty()});

    /** Znaczniki (Ctrl+Spacja) - posortowane czasy w sekundach. Nie wpływają na zapis. */
    private final ObservableList<Double> markers = FXCollections.observableArrayList();

    public ObservableList<Double> getMarkers() { return markers; }

    /**
     * Dodaje znacznik w chwili t (z pominięciem duplikatów bliższych niż 10 ms).
     *
     * @return numer znacznika liczony od 1 albo -1, jeśli taki już istnieje
     */
    public int addMarker(double t) {
        double v = clamp(t, 0, getDuration());
        int i = 0;
        while (i < markers.size() && markers.get(i) < v) i++;
        if (i < markers.size() && Math.abs(markers.get(i) - v) < 0.01) return -1;
        if (i > 0 && Math.abs(markers.get(i - 1) - v) < 0.01) return -1;
        markers.add(i, v);
        return i + 1;
    }

    /** Najbliższy znacznik ściśle przed (dir &lt; 0) lub po (dir &gt; 0) chwili t, albo null. */
    public Double neighbourMarker(double t, int dir) {
        Double best = null;
        for (double m : markers) {
            if (dir < 0 && m < t - 1e-3) best = m;
            if (dir > 0 && m > t + 1e-3) return m;
        }
        return dir < 0 ? best : null;
    }

    public void reset(double newDuration) {
        cuts.clear();
        markers.clear();
        duration.set(Math.max(0, newDuration));
        trimStart.set(0);
        trimEnd.set(Math.max(0, newDuration));
        playhead.set(0);
    }

    public DoubleProperty durationProperty() { return duration; }
    public DoubleProperty trimStartProperty() { return trimStart; }
    public DoubleProperty trimEndProperty() { return trimEnd; }
    public DoubleProperty playheadProperty() { return playhead; }
    public ObservableList<Segment> getCuts() { return cuts; }

    public double getDuration() { return duration.get(); }
    public double getTrimStart() { return trimStart.get(); }
    public double getTrimEnd() { return trimEnd.get(); }
    public double getPlayhead() { return playhead.get(); }

    public void setTrimStart(double v) { trimStart.set(v); }
    public void setTrimEnd(double v) { trimEnd.set(v); }
    public void setPlayhead(double v) { playhead.set(clamp(v, 0, getDuration())); }

    /** Minimalny odstęp między uchwytami. */
    public double minGap() {
        return Math.min(0.1, Math.max(getDuration(), 0.001) / 50);
    }

    /** Fragmenty, które trafią do pliku wynikowego. */
    public List<Range> keepRanges() {
        List<Range> c = new ArrayList<>(cuts.size());
        for (Segment s : cuts) c.add(s.toRange());
        return computeKeep(getTrimStart(), getTrimEnd(), c);
    }

    public double outputDuration() {
        return keepRanges().stream().mapToDouble(Range::length).sum();
    }

    /**
     * Zakres [start, end] minus wszystkie wycięcia (mogą się nakładać i wychodzić poza zakres).
     */
    public static List<Range> computeKeep(double start, double end, List<Range> cuts) {
        List<Range> sorted = new ArrayList<>();
        for (Range c : cuts) {
            if (c.end() > c.start()) sorted.add(c);
        }
        sorted.sort(Comparator.comparingDouble(Range::start));

        List<Range> result = new ArrayList<>();
        double cursor = start;
        for (Range c : sorted) {
            if (cursor >= end) break;
            if (c.end() <= cursor) continue;
            if (c.start() >= end) break;
            if (c.start() > cursor) result.add(new Range(cursor, c.start()));
            cursor = Math.max(cursor, c.end());
        }
        if (cursor < end) result.add(new Range(cursor, end));
        result.removeIf(r -> r.length() < MIN_KEEP);
        return result;
    }

    public static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Format czasu: [H:]MM:SS.mmm */
    public static String fmt(double seconds) {
        long ms = Math.round(Math.max(0, seconds) * 1000);
        long h = ms / 3_600_000;
        long m = (ms / 60_000) % 60;
        long s = (ms / 1000) % 60;
        long milli = ms % 1000;
        return h > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d.%03d", h, m, s, milli)
                : String.format(Locale.ROOT, "%02d:%02d.%03d", m, s, milli);
    }
}
