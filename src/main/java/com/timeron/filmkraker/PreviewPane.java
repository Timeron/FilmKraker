package com.timeron.filmkraker;

import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.util.Duration;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Podgląd filmu. Normalnie korzysta z odtwarzacza JavaFX; jeśli JavaFX nie obsługuje kodeka,
 * przełącza się na pokazywanie stopklatek generowanych przez ffmpeg (bez odtwarzania).
 */
public final class PreviewPane extends StackPane {

    private final MediaView mediaView = new MediaView();
    private final ImageView imageView = new ImageView();
    private final VBox hint = new VBox(10);
    private final BooleanProperty playing = new SimpleBooleanProperty(false);
    private final BooleanProperty playbackSupported = new SimpleBooleanProperty(false);

    private MediaPlayer player;
    private Path file;
    private double rate = 1.0;
    private boolean frameMode;
    private long generation;

    private DoubleConsumer onDuration = d -> {};
    private DoubleConsumer onTime = t -> {};
    private Consumer<String> onMessage = m -> {};
    private Consumer<String> onError = m -> {};

    // ograniczanie liczby skoków odtwarzacza podczas przeciągania suwaka
    private Double pendingSeek;
    private long lastSeek;

    /*
     * "Uspokojenie" podglądu: skok wykonany w trakcie, gdy dekoder JavaFX jeszcze pracuje
     * (wstępne dekodowanie po otwarciu pliku albo poprzedni skok przy szybkim przeciąganiu),
     * potrafi zostawić na ekranie klatkę złą lub uszkodzoną (złożoną na złej klatce odniesienia).
     * Dlatego chwilę po ostatnim żądaniu ponawiamy skok do tej samej pozycji - wtedy dekoder
     * zaczyna od czystej klatki kluczowej i pokazuje poprawny obraz.
     */
    private static final long SETTLE_NANOS = 350_000_000L;
    private double lastRequested;
    private long lastRequestNanos;
    private boolean settled = true;

    // stopklatki z ffmpeg: zawsze realizowane jest tylko najnowsze żądanie
    private final ExecutorService grabber = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "frame-grabber");
        t.setDaemon(true);
        return t;
    });
    private final AtomicReference<Double> requestedFrame = new AtomicReference<>();
    private final AtomicBoolean grabberBusy = new AtomicBoolean();

    public PreviewPane() {
        getStyleClass().add("preview");
        setMinSize(1, 1);
        mediaView.setPreserveRatio(true);
        mediaView.fitWidthProperty().bind(widthProperty());
        mediaView.fitHeightProperty().bind(heightProperty());
        imageView.setPreserveRatio(true);
        imageView.fitWidthProperty().bind(widthProperty());
        imageView.fitHeightProperty().bind(heightProperty());
        Region dropIcon = Icons.icon(Icons.UPLOAD, 30);
        StackPane iconCircle = new StackPane(dropIcon);
        iconCircle.getStyleClass().add("drop-icon");
        Label title = new Label("Upuść tutaj plik MP4");
        title.getStyleClass().add("drop-title");
        Label sub = new Label("albo kliknij „Otwórz film” w prawym górnym rogu");
        sub.getStyleClass().add("drop-sub");
        hint.getChildren().addAll(iconCircle, title, sub);
        hint.setAlignment(Pos.CENTER);
        hint.getStyleClass().add("drop-zone");
        hint.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        getChildren().addAll(mediaView, imageView, hint);

        Rectangle clip = new Rectangle();
        clip.setArcWidth(24);
        clip.setArcHeight(24);
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        setClip(clip);

        new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (pendingSeek != null && player != null && now - lastSeek > 40_000_000L) {
                    MediaPlayer.Status st = player.getStatus();
                    if (st == MediaPlayer.Status.READY || st == MediaPlayer.Status.PAUSED
                            || st == MediaPlayer.Status.PLAYING || st == MediaPlayer.Status.STOPPED) {
                        player.seek(Duration.seconds(pendingSeek));
                        pendingSeek = null;
                        lastSeek = now;
                    }
                }
                if (!settled && pendingSeek == null && player != null && !playing.get()
                        && now - lastRequestNanos > SETTLE_NANOS) {
                    MediaPlayer.Status st = player.getStatus();
                    if (st == MediaPlayer.Status.READY || st == MediaPlayer.Status.PAUSED
                            || st == MediaPlayer.Status.STOPPED) {
                        player.seek(Duration.seconds(lastRequested));
                        settled = true;
                    }
                }
            }
        }.start();
    }

    public void setOnDuration(DoubleConsumer c) { onDuration = c; }
    public void setOnTime(DoubleConsumer c) { onTime = c; }
    public void setOnMessage(Consumer<String> c) { onMessage = c; }
    public void setOnError(Consumer<String> c) { onError = c; }

    public ReadOnlyBooleanProperty playingProperty() { return playing; }
    public ReadOnlyBooleanProperty playbackSupportedProperty() { return playbackSupported; }
    public boolean isPlaying() { return playing.get(); }

    public void setDropHighlight(boolean on) {
        if (on) {
            if (!getStyleClass().contains("drop-active")) getStyleClass().add("drop-active");
        } else {
            getStyleClass().remove("drop-active");
        }
    }

    public void load(Path path) {
        dispose();
        long gen = ++generation;
        file = path;
        frameMode = false;
        hint.setVisible(false);
        imageView.setImage(null);
        imageView.setVisible(false);
        mediaView.setVisible(true);
        try {
            Media media = new Media(path.toUri().toString());
            MediaPlayer p = new MediaPlayer(media);
            player = p;
            p.setRate(rate);
            media.setOnError(() -> fallback(gen, media.getError()));
            p.setOnError(() -> fallback(gen, p.getError()));
            p.setOnReady(() -> {
                if (gen != generation || frameMode) return;
                playbackSupported.set(true);
                onDuration.accept(media.getDuration().toSeconds());
                showFrame(0);
                // dodatkowe ponowienie po pełnym rozruchu odtwarzacza (wstępne dekodowanie trwa różnie długo)
                PauseTransition again = new PauseTransition(Duration.millis(1200));
                again.setOnFinished(e -> {
                    if (gen == generation && !playing.get()) showFrame(lastRequested);
                });
                again.play();
            });
            p.currentTimeProperty().addListener((o, a, b) -> {
                if (gen == generation && playing.get()) onTime.accept(b.toSeconds());
            });
            p.setOnEndOfMedia(() -> {
                p.pause();
                playing.set(false);
            });
            mediaView.setMediaPlayer(p);
            // Niektóre pliki (np. H.264 4:4:4, HEVC) JavaFX po cichu ignoruje - wtedy też przechodzimy na FFmpeg.
            PauseTransition watchdog = new PauseTransition(Duration.seconds(10));
            watchdog.setOnFinished(e -> {
                if (gen == generation && !playbackSupported.get()) fallback(gen, null);
            });
            watchdog.play();
        } catch (MediaException e) {
            fallback(gen, e);
        }
    }

    /** JavaFX nie umie odtworzyć pliku - przechodzimy na stopklatki z ffmpeg. */
    private void fallback(long gen, MediaException error) {
        if (gen != generation || frameMode) return;
        System.err.println("[FilmKraker] Odtwarzacz JavaFX niedostępny dla " + file + ": "
                + (error != null ? error.getMessage() : "brak odpowiedzi (timeout)"));
        frameMode = true;
        if (player != null) {
            player.dispose();
            player = null;
        }
        mediaView.setMediaPlayer(null);
        mediaView.setVisible(false);
        imageView.setVisible(true);
        playing.set(false);
        playbackSupported.set(false);
        onMessage.accept("Odtwarzanie niedostępne dla tego kodeka - podgląd stopklatek przez FFmpeg.");
        Path f = file;
        Thread t = new Thread(() -> {
            try {
                double d = Ffmpeg.probe(f).duration();
                Platform.runLater(() -> {
                    if (gen != generation) return;
                    onDuration.accept(d);
                    showFrame(0);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (gen == generation) onError.accept("Nie można otworzyć pliku: "
                            + (error != null ? error.getMessage() : "") + "\n" + e.getMessage());
                });
            }
        }, "probe");
        t.setDaemon(true);
        t.start();
    }

    /** Pokazuje stopklatkę z danej chwili (wywoływane często podczas przeciągania suwaka). */
    public void showFrame(double t) {
        if (file == null) return;
        if (frameMode) {
            requestedFrame.set(t);
            if (grabberBusy.compareAndSet(false, true)) grabber.submit(this::grabLoop);
        } else {
            pendingSeek = t;
            lastRequested = t;
            lastRequestNanos = System.nanoTime();
            settled = false;
        }
    }

    private void grabLoop() {
        while (true) {
            Double t;
            while ((t = requestedFrame.getAndSet(null)) != null) {
                Path f = file;
                long gen = generation;
                try {
                    byte[] png = Ffmpeg.grabFrame(f, t, 1280);
                    if (png.length > 0) {
                        Image img = new Image(new ByteArrayInputStream(png));
                        Platform.runLater(() -> {
                            if (gen == generation) imageView.setImage(img);
                        });
                    }
                } catch (Exception ignored) {
                }
            }
            grabberBusy.set(false);
            if (requestedFrame.get() == null || !grabberBusy.compareAndSet(false, true)) return;
        }
    }

    public void play(double from) {
        if (player == null || frameMode) return;
        pendingSeek = null;
        settled = true;
        player.seek(Duration.seconds(from));
        player.play();
        playing.set(true);
    }

    /** Najmniejsza i największa prędkość obsługiwana przez odtwarzacz JavaFX. */
    public static final double MIN_RATE = 0.1, MAX_RATE = 8.0;

    /** Prędkość odtwarzania (1 = normalna); działa także w trakcie odtwarzania. */
    public void setRate(double r) {
        rate = Math.max(MIN_RATE, Math.min(MAX_RATE, r));
        if (player != null) player.setRate(rate);
    }

    /**
     * Dokładna bieżąca pozycja odtwarzacza (s). W trakcie odtwarzania odczytywana wprost z odtwarzacza,
     * a nie z ostatniego (nieco opóźnionego) powiadomienia o czasie.
     */
    public double currentTime(double fallback) {
        if (player != null && playing.get()) {
            double t = player.getCurrentTime().toSeconds();
            if (!Double.isNaN(t)) return t;
        }
        return fallback;
    }

    /** Skok w trakcie odtwarzania (np. przeskoczenie wyciętego fragmentu). */
    public void jump(double t) {
        if (player != null) player.seek(Duration.seconds(t));
    }

    public void pause() {
        if (player != null) player.pause();
        playing.set(false);
    }

    /** Zwalnia plik (ważne przed jego usunięciem w Windows). */
    public void dispose() {
        generation++;
        playing.set(false);
        playbackSupported.set(false);
        pendingSeek = null;
        settled = true;
        if (player != null) {
            player.dispose();
            player = null;
        }
        mediaView.setMediaPlayer(null);
        imageView.setImage(null);
        file = null;
    }

    public void clear() {
        dispose();
        hint.setVisible(true);
    }
}
