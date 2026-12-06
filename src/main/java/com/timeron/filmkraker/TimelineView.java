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
import javafx.scene.effect.DropShadow;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Paint;
import javafx.scene.paint.Stop;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.function.DoubleConsumer;

/**
 * Oś czasu: uchwyty na krańcach zakresu przycinają film od przodu i od tyłu, czerwone pola to fragmenty
 * wycinane ze środka (można je przesuwać i zmieniać ich krawędzie), biała linia to pozycja odtwarzania.
 */
public final class TimelineView extends Region {

    private static final double PAD = 18;
    private static final double TRACK_Y = 26;
    private static final double TRACK_H = 38;
    private static final double HANDLE_W = 16;
    private static final double FRAME = 3;
    private static final double RADIUS = 6;
    private static final double EDGE_HIT = 6;

    private static final Color BG = Color.web("#15181e");
    private static final Color TRACK = Color.web("#1b1f28");
    private static final Color ACCENT = Color.web("#7c6cff");
    private static final Color ACCENT_HI = Color.web("#9b8fff");
    private static final Paint KEEP = new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0, Color.web("#4b43c6")), new Stop(1, Color.web("#3a339e")));
    private static final Color KEEP_SHEEN = Color.rgb(255, 255, 255, 0.14);
    private static final Color OUTSIDE_HATCH = Color.rgb(255, 255, 255, 0.05);
    private static final Color OUTSIDE_DIM = Color.rgb(8, 9, 12, 0.45);
    private static final Color CUT_FILL = Color.rgb(242, 85, 107, 0.20);
    private static final Color CUT_FILL_SELECTED = Color.rgb(242, 85, 107, 0.32);
    private static final Color CUT_HATCH = Color.rgb(255, 122, 143, 0.45);
    private static final Color CUT_HATCH_SELECTED = Color.rgb(255, 150, 168, 0.65);
    private static final Color CUT_EDGE = Color.web("#ff7a8f");
    private static final Color TEXT = Color.web("#6b7385");
    private static final Color KEYFRAME = Color.rgb(255, 255, 255, 0.30);
    private static final Color KEYFRAME_MARK = Color.rgb(255, 255, 255, 0.85);
    private static final Color OVERHANG = Color.rgb(251, 191, 36, 0.38);
    private static final Color OVERHANG_EDGE = Color.web("#fbbf24");
    private static final Color MARKER = Color.web("#22d3ee");
    private static final Color MARKER_LINE = Color.rgb(34, 211, 238, 0.75);
    /** Odległość (px), z której uchwyty i wskaźnik "przyklejają się" do znacznika. */
    private static final double MARKER_SNAP = 7;

    private enum Drag { NONE, PLAYHEAD, TRIM_START, TRIM_END, CUT_START, CUT_END, CUT_MOVE }

    private final CutModel model;
    private final Canvas canvas = new Canvas();
    private final ObjectProperty<Segment> selectedCut = new SimpleObjectProperty<>();
    private final ContextMenu cutMenu = new ContextMenu();

    private DoubleConsumer onScrub = t -> {};
    private Runnable onScrubEnd = () -> {};

    private double[] keyframes;
    private boolean showOverhang;
    private Drag drag = Drag.NONE;
    private Drag hover = Drag.NONE;
    private Segment dragCut;
    private double dragGrab;
    private double dragTime;
    private Segment menuCut;
    private final ContextMenu markerMenu = new ContextMenu();
    private Double menuMarker;
    private Double hoverMarker;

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

        model.getMarkers().addListener(redraw);
        MenuItem removeMarker = new MenuItem("Usuń ten znacznik");
        removeMarker.setOnAction(e -> model.getMarkers().remove(menuMarker));
        MenuItem removeAll = new MenuItem("Usuń wszystkie znaczniki");
        removeAll.setOnAction(e -> model.getMarkers().clear());
        markerMenu.getItems().addAll(removeMarker, removeAll);

        setOnMousePressed(this::pressed);
        setOnMouseDragged(this::dragged);
        setOnMouseReleased(this::released);
        setOnMouseMoved(e -> {
            Hit h = hit(e.getX(), e.getY());
            setCursor(cursorFor(h));
            setHover(h.kind());
            Double m = markerNear(e.getX());
            if (!java.util.Objects.equals(m, hoverMarker)) {
                hoverMarker = m;
                draw();
            }
        });
        setOnMouseExited(e -> {
            setCursor(Cursor.DEFAULT);
            setHover(Drag.NONE);
            if (hoverMarker != null) {
                hoverMarker = null;
                draw();
            }
        });
    }

    private void setHover(Drag kind) {
        if (kind != hover) {
            hover = kind;
            draw();
        }
    }

    /** Wywoływane z czasem, który należy pokazać w podglądzie, w trakcie przeciągania. */
    public void setOnScrub(DoubleConsumer onScrub) { this.onScrub = onScrub; }

    public void setOnScrubEnd(Runnable onScrubEnd) { this.onScrubEnd = onScrubEnd; }

    public ObjectProperty<Segment> selectedCutProperty() { return selectedCut; }

    /** Czasy klatek kluczowych do pokazania na osi (posortowane) albo null, żeby je ukryć. */
    public void setKeyframes(double[] keyframes) {
        this.keyframes = keyframes;
        draw();
    }

    /** Czy pokazywać nadmiar, który tryb Szybki zachowa przed początkiem fragmentów. */
    public void setShowOverhang(boolean showOverhang) {
        this.showOverhang = showOverhang;
        draw();
    }

    /** Ostatnia klatka kluczowa nie późniejsza niż t (0, jeśli brak). */
    public static double previousKeyframe(double[] kf, double t) {
        int lo = 0, hi = kf.length - 1, found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (kf[mid] <= t + 1e-3) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return found >= 0 ? kf[found] : 0;
    }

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
            if (x >= xs - HANDLE_W - 2 && x <= xs + 2) return new Hit(Drag.TRIM_START, null);
            if (x >= xe - 2 && x <= xe + HANDLE_W + 2) return new Hit(Drag.TRIM_END, null);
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

    /** Znacznik najbliższy pozycji x (w promieniu MARKER_SNAP px) albo null. */
    private Double markerNear(double x) {
        if (model.getDuration() <= 0) return null;
        Double best = null;
        double bestDx = MARKER_SNAP;
        for (double m : model.getMarkers()) {
            double dx = Math.abs(xOf(m) - x);
            if (dx <= bestDx) {
                bestDx = dx;
                best = m;
            }
        }
        return best;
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
        markerMenu.hide();
        Hit h = hit(e.getX(), e.getY());
        if (h.kind() == Drag.NONE) return;
        if (e.getButton() == MouseButton.SECONDARY) {
            Double m = markerNear(e.getX());
            if (m != null) {
                menuMarker = m;
                markerMenu.show(this, e.getScreenX(), e.getScreenY());
            } else if (h.cut() != null) {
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
        if (drag != Drag.CUT_MOVE) {
            Double m = markerNear(x); // przyklejanie do znaczników
            if (m != null) t = m;
        }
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
        g.setEffect(null);
        g.setFill(BG);
        g.fillRect(0, 0, w, h);

        double tx = PAD, ty = TRACK_Y, tw = trackW(), th = TRACK_H;

        if (model.getDuration() <= 0) {
            g.setFill(TRACK);
            g.fillRoundRect(tx, ty, tw, th, 2 * RADIUS, 2 * RADIUS);
            g.setFill(TEXT);
            g.setFont(Font.font(12));
            g.setTextAlign(TextAlignment.CENTER);
            g.setTextBaseline(VPos.CENTER);
            g.fillText("Brak filmu", w / 2, ty + th / 2);
            return;
        }

        double xs = xOf(model.getTrimStart()), xe = xOf(model.getTrimEnd());

        // --- tor (wszystko przycięte do zaokrąglonego prostokąta)
        g.save();
        roundRectPath(g, tx, ty, tw, th, RADIUS);
        g.clip();

        g.setFill(TRACK);
        g.fillRect(tx, ty, tw, th);
        hatch(g, tx, xs, OUTSIDE_HATCH, 10);
        hatch(g, xe, tx + tw, OUTSIDE_HATCH, 10);

        // fragmenty, które zostaną
        for (Range r : model.keepRanges()) {
            double x0 = xOf(r.start()), x1 = xOf(r.end());
            g.setFill(KEEP);
            g.fillRect(x0, ty, x1 - x0, th);
            g.setFill(KEEP_SHEEN);
            g.fillRect(x0, ty, x1 - x0, 1);
        }

        // wycięcia ze środka
        for (Segment c : model.getCuts()) {
            double x0 = xOf(c.getStart()), x1 = xOf(c.getEnd());
            boolean sel = c == selectedCut.get();
            g.setFill(sel ? CUT_FILL_SELECTED : CUT_FILL);
            g.fillRect(x0, ty, x1 - x0, th);
            hatch(g, x0, x1, sel ? CUT_HATCH_SELECTED : CUT_HATCH, 8);
            g.setFill(CUT_EDGE);
            g.fillRect(x0, ty, 2, th);
            g.fillRect(x1 - 2, ty, 2, th);
        }

        // przyciemnienie poza zakresem
        g.setFill(OUTSIDE_DIM);
        g.fillRect(tx, ty, xs - tx, th);
        g.fillRect(xe, ty, tx + tw - xe, th);

        if (keyframes != null) drawKeyframes(g, tx, ty, tw, th);

        // znaczniki: linia przez tor
        g.setFill(MARKER_LINE);
        for (double m : model.getMarkers()) {
            g.fillRect(Math.round(xOf(m)) - 0.75, ty, 1.5, th);
        }
        g.restore();

        // znaczniki: chorągiewki nad torem
        for (double m : model.getMarkers()) {
            double xm = Math.round(xOf(m));
            boolean hot = hoverMarker != null && hoverMarker == m;
            double r = hot ? 6 : 4.5;
            g.setFill(MARKER);
            g.fillPolygon(new double[]{xm - r, xm + r, xm}, new double[]{ty - 3 - r * 1.4, ty - 3 - r * 1.4, ty - 1}, 3);
        }

        // obrys zaznaczonego wycięcia
        Segment sel = selectedCut.get();
        if (sel != null) {
            double x0 = xOf(sel.getStart()), x1 = xOf(sel.getEnd());
            g.setStroke(Color.WHITE);
            g.setLineWidth(1.5);
            g.strokeRoundRect(x0 + 0.75, ty + 0.75, x1 - x0 - 1.5, th - 1.5, 4, 4);
        }

        // --- ramka zakresu + uchwyty
        boolean active = isTrim(drag) || isTrim(hover);
        Color frame = active ? ACCENT_HI : ACCENT;
        g.setFill(frame);
        g.fillRect(xs, ty - FRAME, xe - xs, FRAME);
        g.fillRect(xs, ty + th, xe - xs, FRAME);
        trimHandle(g, xs, true, highlighted(Drag.TRIM_START));
        trimHandle(g, xe, false, highlighted(Drag.TRIM_END));

        // --- pozycja odtwarzania
        double xp = xOf(model.getPlayhead());
        g.setEffect(new DropShadow(6, Color.rgb(0, 0, 0, 0.6)));
        g.setStroke(Color.WHITE);
        g.setLineWidth(2);
        g.strokeLine(xp, ty - 6, xp, ty + th + 5);
        g.setFill(Color.WHITE);
        g.fillOval(xp - 5.5, ty - 15, 11, 11);
        g.setEffect(null);

        ticks(g);

        if (drag != Drag.NONE) {
            label(g, xOf(dragTime), CutModel.fmt(dragTime));
        } else if (hoverMarker != null) {
            int n = model.getMarkers().indexOf(hoverMarker) + 1;
            label(g, xOf(hoverMarker), "◆ " + n + "  " + CutModel.fmt(hoverMarker));
        }
    }

    /** Kreski klatek kluczowych i (w trybie Szybkim) nadmiar przed początkiem fragmentów. */
    private void drawKeyframes(GraphicsContext g, double tx, double ty, double tw, double th) {
        if (showOverhang) {
            for (Range r : model.keepRanges()) {
                double kf = previousKeyframe(keyframes, r.start());
                if (r.start() - kf < 0.02) continue;
                double x0 = xOf(kf), x1 = xOf(r.start());
                g.setFill(OVERHANG);
                g.fillRect(x0, ty, x1 - x0, th);
                g.setFill(OVERHANG_EDGE);
                g.fillRect(x0, ty, 2, th);
            }
        }
        // przy bardzo gęstych klatkach rysujemy co n-tą, żeby oś nie zamieniła się w jednolity pas
        double minGapPx = 3;
        double lastX = -1e9;
        g.setLineWidth(1);
        for (double t : keyframes) {
            double x = Math.round(xOf(t)) + 0.5;
            if (x < tx || x > tx + tw) continue;
            if (x - lastX < minGapPx) continue;
            lastX = x;
            g.setStroke(KEYFRAME);
            g.strokeLine(x, ty, x, ty + th);
            g.setFill(KEYFRAME_MARK);
            g.fillPolygon(new double[]{x - 3, x, x + 3, x}, new double[]{ty + th - 4, ty + th - 7, ty + th - 4, ty + th - 1}, 4);
        }
    }

    private static boolean isTrim(Drag d) {
        return d == Drag.TRIM_START || d == Drag.TRIM_END;
    }

    private boolean highlighted(Drag kind) {
        return drag == kind || (drag == Drag.NONE && hover == kind);
    }

    /** Uchwyt przycięcia: zaokrąglony na zewnątrz, prosty od strony zakresu, ze strzałką w środku. */
    private void trimHandle(GraphicsContext g, double edge, boolean left, boolean hot) {
        double y = TRACK_Y - FRAME, hh = TRACK_H + 2 * FRAME;
        double x = left ? edge - HANDLE_W : edge;
        Color c = hot ? ACCENT_HI : ACCENT;
        if (hot) g.setEffect(new DropShadow(14, ACCENT.deriveColor(0, 1, 1, 0.7)));
        g.setFill(c);
        g.fillRoundRect(x, y, HANDLE_W, hh, 12, 12);
        // prosta krawędź od strony zakresu
        // (z lekkim zachodzeniem na tor, żeby zakryć jego zaokrąglony róg)
        g.fillRect(left ? x + HANDLE_W / 2 : x - 3, y, HANDLE_W / 2 + 3, hh);
        g.setEffect(null);

        // delikatny połysk
        g.setFill(Color.rgb(255, 255, 255, 0.18));
        g.fillRect(left ? x + 3 : x, y, HANDLE_W - 3, 1.2);

        // strzałka ‹ / ›
        double cx = x + HANDLE_W / 2 + (left ? 0.5 : -0.5), cy = TRACK_Y + TRACK_H / 2;
        double d = left ? 1 : -1;
        g.setStroke(Color.WHITE);
        g.setLineWidth(2.2);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        g.strokePolyline(new double[]{cx + 2 * d, cx - 2 * d, cx + 2 * d}, new double[]{cy - 5, cy, cy + 5}, 3);
        g.setLineCap(StrokeLineCap.SQUARE);
    }

    private static void roundRectPath(GraphicsContext g, double x, double y, double w, double h, double r) {
        g.beginPath();
        g.moveTo(x + r, y);
        g.lineTo(x + w - r, y);
        g.arcTo(x + w, y, x + w, y + r, r);
        g.lineTo(x + w, y + h - r);
        g.arcTo(x + w, y + h, x + w - r, y + h, r);
        g.lineTo(x + r, y + h);
        g.arcTo(x, y + h, x, y + h - r, r);
        g.lineTo(x, y + r);
        g.arcTo(x, y, x + r, y, r);
        g.closePath();
    }

    private void hatch(GraphicsContext g, double x0, double x1, Color color, double spacing) {
        if (x1 - x0 <= 0) return;
        g.save();
        g.beginPath();
        g.rect(x0, TRACK_Y, x1 - x0, TRACK_H);
        g.clip();
        g.setStroke(color);
        g.setLineWidth(1.5);
        // linie zakotwiczone w siatce, żeby nie "pływały" przy przeciąganiu
        double start = Math.floor((x0 - TRACK_H) / spacing) * spacing;
        for (double x = start; x < x1; x += spacing) {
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
        g.setFill(ACCENT);
        g.fillRoundRect(lx, 0, tw, 17, 6, 6);
        g.setFill(Color.WHITE);
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(text, lx + tw / 2, 8.5);
    }
}
