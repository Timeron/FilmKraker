package com.timeron.filmkraker;

import com.timeron.filmkraker.CutModel.Range;
import com.timeron.filmkraker.CutModel.Segment;
import javafx.beans.InvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.function.DoubleConsumer;

/**
 * Oś czasu: żółte uchwyty przycinają film od przodu i od tyłu, czerwone pola to fragmenty
 * wycinane ze środka (można je przesuwać i zmieniać ich krawędzie), biała linia to pozycja odtwarzania.
 */
public final class TimelineView extends Region {

    private static final double PAD = 18;
    private static final double TRACK_Y = 26;
    private static final double TRACK_H = 38;
    private static final double HANDLE_W = 11;
    private static final double EDGE_HIT = 6;

    private static final Color BG = Color.web("#18191c");
    private static final Color TRACK = Color.web("#2b2d31");
    private static final Color KEEP = Color.web("#2e8b57");
    private static final Color CUT = Color.web("#c0392b");
    private static final Color CUT_EDGE = Color.web("#ff7a6b");
    private static final Color TRIM = Color.web("#f0b429");
    private static final Color TEXT = Color.web("#8a8f98");

    private enum Drag { NONE, PLAYHEAD, TRIM_START, TRIM_END, CUT_START, CUT_END, CUT_MOVE }

    private final CutModel model;
    private final Canvas canvas = new Canvas();
    private final ObjectProperty<Segment> selectedCut = new SimpleObjectProperty<>();
    private final ContextMenu cutMenu = new ContextMenu();

    private DoubleConsumer onScrub = t -> {};
    private Runnable onScrubEnd = () -> {};

    private Drag drag = Drag.NONE;
    private Segment dragCut;
    private double dragGrab;
    private double dragTime;
    private Segment menuCut;

    public TimelineView(CutModel model) {
        this.model = model;
        getChildren().add(canvas);
        getStyleClass().add("timeline");
        setMinHeight(92);
        setPrefHeight(92);
        setMaxHeight(92);

        InvalidationListener redraw = o -> draw();
        model.durationProperty().addListener(redraw);
        model.trimStartProperty().addListener(redraw);
        model.trimEndProperty().addListener(redraw);
        model.playheadProperty().addListener(redraw);
        model.getCuts().addListener(redraw);
        selectedCut.addListener(redraw);
        model.getCuts().addListener((InvalidationListener) o -> {
            if (!model.getCuts().contains(selectedCut.get())) selectedCut.set(null);
        });

        MenuItem remove = new MenuItem("Usuń to wycięcie");
        remove.setOnAction(e -> model.getCuts().remove(menuCut));
        cutMenu.getItems().add(remove);

        setOnMousePressed(this::pressed);
        setOnMouseDragged(this::dragged);
        setOnMouseReleased(this::released);
        setOnMouseMoved(e -> setCursor(cursorFor(hit(e.getX(), e.getY()))));
        setOnMouseExited(e -> setCursor(Cursor.DEFAULT));
    }

    /** Wywoływane z czasem, który należy pokazać w podglądzie, w trakcie przeciągania. */
    public void setOnScrub(DoubleConsumer onScrub) { this.onScrub = onScrub; }

    public void setOnScrubEnd(Runnable onScrubEnd) { this.onScrubEnd = onScrubEnd; }

    public ObjectProperty<Segment> selectedCutProperty() { return selectedCut; }

    public boolean isDragging() { return drag != Drag.NONE; }

    @Override
    protected void layoutChildren() {
        canvas.setWidth(getWidth());
        canvas.setHeight(getHeight());
        draw();
    }

    // ---------------------------------------------------------------- geometry

    private double trackW() { return Math.max(1, getWidth() - 2 * PAD); }

    private double dur() { return Math.max(model.getDuration(), 1e-6); }

    private double xOf(double t) { return PAD + t / dur() * trackW(); }

    private double tOf(double x) { return CutModel.clamp((x - PAD) / trackW() * dur(), 0, model.getDuration()); }

    private record Hit(Drag kind, Segment cut) {}

    private Hit hit(double x, double y) {
        if (model.getDuration() <= 0) return new Hit(Drag.NONE, null);
        boolean inBand = y >= TRACK_Y - 10 && y <= TRACK_Y + TRACK_H + 10;
        boolean inTrack = y >= TRACK_Y && y <= TRACK_Y + TRACK_H;
        if (inBand) {
            double xs = xOf(model.getTrimStart());
            double xe = xOf(model.getTrimEnd());
            if (x >= xs - HANDLE_W - 2 && x <= xs + 3) return new Hit(Drag.TRIM_START, null);
            if (x >= xe - 3 && x <= xe + HANDLE_W + 2) return new Hit(Drag.TRIM_END, null);
        }
        if (inTrack) {
            Segment sel = selectedCut.get();
            if (sel != null) {
                Hit h = edgeHit(sel, x);
                if (h != null) return h;
            }
            for (int i = model.getCuts().size() - 1; i >= 0; i--) {
                Hit h = edgeHit(model.getCuts().get(i), x);
                if (h != null) return h;
            }
            for (int i = model.getCuts().size() - 1; i >= 0; i--) {
                Segment c = model.getCuts().get(i);
                if (x > xOf(c.getStart()) && x < xOf(c.getEnd())) return new Hit(Drag.CUT_MOVE, c);
            }
        }
        return new Hit(Drag.PLAYHEAD, null);
    }

    private Hit edgeHit(Segment c, double x) {
        if (Math.abs(x - xOf(c.getStart())) <= EDGE_HIT) return new Hit(Drag.CUT_START, c);
        if (Math.abs(x - xOf(c.getEnd())) <= EDGE_HIT) return new Hit(Drag.CUT_END, c);
        return null;
    }

    private static Cursor cursorFor(Hit h) {
        return switch (h.kind()) {
            case TRIM_START, TRIM_END, CUT_START, CUT_END -> Cursor.H_RESIZE;
            case CUT_MOVE -> Cursor.MOVE;
            case PLAYHEAD -> Cursor.HAND;
            default -> Cursor.DEFAULT;
        };
    }

    // ---------------------------------------------------------------- mouse

    private void pressed(MouseEvent e) {
        cutMenu.hide();
        Hit h = hit(e.getX(), e.getY());
        if (h.kind() == Drag.NONE) return;
        if (e.getButton() == MouseButton.SECONDARY) {
            if (h.cut() != null) {
                menuCut = h.cut();
                selectedCut.set(h.cut());
                cutMenu.show(this, e.getScreenX(), e.getScreenY());
            }
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) return;
        drag = h.kind();
        dragCut = h.cut();
        if (dragCut != null) {
            selectedCut.set(dragCut);
            dragGrab = tOf(e.getX()) - dragCut.getStart();
        } else if (drag == Drag.PLAYHEAD) {
            selectedCut.set(null);
        }
        if (drag == Drag.PLAYHEAD) {
            apply(e.getX());
        } else {
            dragTime = switch (drag) {
                case TRIM_START -> model.getTrimStart();
                case TRIM_END -> model.getTrimEnd();
                case CUT_START, CUT_MOVE -> dragCut.getStart();
                case CUT_END -> dragCut.getEnd();
                default -> model.getPlayhead();
            };
            onScrub.accept(dragTime);
            draw();
        }
    }

    private void dragged(MouseEvent e) {
        if (drag != Drag.NONE) apply(e.getX());
    }

    private void released(MouseEvent e) {
        if (drag == Drag.NONE) return;
        drag = Drag.NONE;
        dragCut = null;
        draw();
        onScrubEnd.run();
    }

    private void apply(double x) {
        double t = tOf(x);
        double gap = model.minGap();
        double d = model.getDuration();
        switch (drag) {
            case PLAYHEAD -> dragTime = t;
            case TRIM_START -> {
                dragTime = CutModel.clamp(t, 0, model.getTrimEnd() - gap);
                model.setTrimStart(dragTime);
            }
            case TRIM_END -> {
                dragTime = CutModel.clamp(t, model.getTrimStart() + gap, d);
                model.setTrimEnd(dragTime);
            }
            case CUT_START -> {
                dragTime = CutModel.clamp(t, 0, dragCut.getEnd() - gap);
                dragCut.setStart(dragTime);
            }
            case CUT_END -> {
                dragTime = CutModel.clamp(t, dragCut.getStart() + gap, d);
                dragCut.setEnd(dragTime);
            }
            case CUT_MOVE -> {
                double len = dragCut.getEnd() - dragCut.getStart();
                double s = CutModel.clamp(t - dragGrab, 0, d - len);
                dragCut.setStart(s);
                dragCut.setEnd(s + len);
                dragTime = s;
            }
            default -> { return; }
        }
        onScrub.accept(dragTime);
        draw();
    }

    // ---------------------------------------------------------------- drawing

    private void draw() {
        double w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setFill(BG);
        g.fillRect(0, 0, w, h);
        g.setFill(TRACK);
        g.fillRoundRect(PAD, TRACK_Y, trackW(), TRACK_H, 8, 8);

        if (model.getDuration() <= 0) {
            g.setFill(TEXT);
            g.setFont(Font.font(12));
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            g.fillText("Brak filmu", w / 2, TRACK_Y + TRACK_H / 2);
            return;
        }

        // fragmenty, które zostaną
        g.setFill(KEEP);
        for (Range r : model.keepRanges()) {
            g.fillRect(xOf(r.start()), TRACK_Y, xOf(r.end()) - xOf(r.start()), TRACK_H);
        }

        // wycięcia ze środka
        for (Segment c : model.getCuts()) {
            double x0 = xOf(c.getStart()), x1 = xOf(c.getEnd());
            g.setFill(CUT.deriveColor(0, 1, 1, 0.8));
            g.fillRect(x0, TRACK_Y, x1 - x0, TRACK_H);
            hatch(g, x0, x1);
            g.setFill(CUT_EDGE);
            g.fillRect(x0 - 1.5, TRACK_Y, 3, TRACK_H);
            g.fillRect(x1 - 1.5, TRACK_Y, 3, TRACK_H);
            if (c == selectedCut.get()) {
                g.setStroke(Color.WHITE);
                g.setLineWidth(2);
                g.strokeRect(x0, TRACK_Y + 1, x1 - x0, TRACK_H - 2);
            }
        }

        // przyciemnienie poza zakresem przycięcia
        double xs = xOf(model.getTrimStart()), xe = xOf(model.getTrimEnd());
        g.setFill(Color.rgb(0, 0, 0, 0.6));
        g.fillRect(PAD, TRACK_Y, xs - PAD, TRACK_H);
        g.fillRect(xe, TRACK_Y, PAD + trackW() - xe, TRACK_H);

        // uchwyty przycięcia
        trimHandle(g, xs - HANDLE_W, true);
        trimHandle(g, xe, false);

        // pozycja odtwarzania
        double xp = xOf(model.getPlayhead());
        g.setStroke(Color.WHITE);
        g.setLineWidth(2);
        g.strokeLine(xp, TRACK_Y - 6, xp, TRACK_Y + TRACK_H + 4);
        g.setFill(Color.WHITE);
        g.fillPolygon(new double[]{xp - 6, xp + 6, xp}, new double[]{TRACK_Y - 12, TRACK_Y - 12, TRACK_Y - 4}, 3);

        ticks(g);

        if (drag != Drag.NONE) {
            label(g, xOf(dragTime), CutModel.fmt(dragTime));
        }
    }

    private void trimHandle(GraphicsContext g, double x, boolean left) {
        double y = TRACK_Y - 6, hh = TRACK_H + 12;
        g.setFill(TRIM);
        g.fillRoundRect(x, y, HANDLE_W, hh, 5, 5);
        // "wsporniki" jak w nawiasie [ ]
        double armX = left ? x + HANDLE_W - 1 : x - 5;
        g.fillRect(armX, y, 6, 3);
        g.fillRect(armX, y + hh - 3, 6, 3);
        g.setStroke(Color.web("#5a4300"));
        g.setLineWidth(1);
        double cx = x + HANDLE_W / 2;
        for (int i = -1; i <= 1; i++) {
            g.strokeLine(cx - 2.5, TRACK_Y + TRACK_H / 2 + i * 4, cx + 2.5, TRACK_Y + TRACK_H / 2 + i * 4);
        }
    }

    private void hatch(GraphicsContext g, double x0, double x1) {
        g.save();
        g.beginPath();
        g.rect(x0, TRACK_Y, x1 - x0, TRACK_H);
        g.clip();
        g.setStroke(Color.rgb(0, 0, 0, 0.35));
        g.setLineWidth(2);
        for (double x = x0 - TRACK_H; x < x1; x += 9) {
            g.strokeLine(x, TRACK_Y + TRACK_H, x + TRACK_H, TRACK_Y);
        }
        g.restore();
    }

    private void ticks(GraphicsContext g) {
        double[] steps = {0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600};
        double pxPerSec = trackW() / dur();
        double step = steps[steps.length - 1];
        for (double s : steps) {
            if (s * pxPerSec >= 80) { step = s; break; }
        }
        double y = TRACK_Y + TRACK_H + 8;
        g.setFont(Font.font("Consolas", 11));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.TOP);
        g.setStroke(TEXT);
        g.setFill(TEXT);
        g.setLineWidth(1);
        int count = (int) Math.floor(dur() / step);
        for (int i = 0; i <= count; i++) {
            double t = i * step;
            double x = Math.round(xOf(t)) + 0.5;
            g.strokeLine(x, y, x, y + 4);
            g.fillText(shortTime(t, step), x, y + 6);
        }
    }

    private static String shortTime(double t, double step) {
        long totalTenths = Math.round(t * 10);
        long m = totalTenths / 600, s = (totalTenths / 10) % 60, tenths = totalTenths % 10;
        if (m >= 60) return String.format("%d:%02d:%02d", m / 60, m % 60, s);
        return step < 1 ? String.format("%d:%02d.%d", m, s, tenths) : String.format("%d:%02d", m, s);
    }

    private void label(GraphicsContext g, double x, String text) {
        g.setFont(Font.font("Consolas", FontWeight.BOLD, 12));
        double tw = text.length() * 7.2 + 12;
        double lx = CutModel.clamp(x - tw / 2, 2, getWidth() - tw - 2);
        g.setFill(Color.web("#3d8bfd"));
        g.fillRoundRect(lx, 0, tw, 17, 6, 6);
        g.setFill(Color.WHITE);
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(text, lx + tw / 2, 8.5);
    }
}
