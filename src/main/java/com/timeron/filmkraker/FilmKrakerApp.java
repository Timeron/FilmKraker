package com.timeron.filmkraker;

import com.timeron.filmkraker.CutModel.Range;
import com.timeron.filmkraker.CutModel.Segment;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.awt.Desktop;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public class FilmKrakerApp extends Application {

    private static final Set<String> VIDEO_EXT = Set.of("mp4", "m4v", "mov");
    private static final String PREFIX = "CUT_";

    private final CutModel model = new CutModel();
    private final BooleanProperty loaded = new SimpleBooleanProperty(false);
    private final BooleanProperty busy = new SimpleBooleanProperty(false);

    private Stage stage;
    private PreviewPane preview;
    private TimelineView timeline;
    private Path currentFile;
    private Exporter exporter;
    /** Komunikat pokazywany po wczytaniu kolejnego pliku (np. wynik zapisu). */
    private String pendingNotice;

    private final Label fileLabel = new Label("Brak pliku");
    private final Label timeLabel = new Label("00:00.000 / 00:00.000");
    private final Label summaryLabel = new Label();
    private final Label statusLabel = new Label();
    private final FlowPane cutChips = new FlowPane(6, 6);
    private final Button playButton = new Button("▶ Odtwórz");
    private final ToggleButton resultPreview = new ToggleButton("Podgląd wyniku");
    private final ComboBox<Exporter.Mode> modeBox = new ComboBox<>();
    private final CheckBox deleteOriginal = new CheckBox("Usuń oryginał po udanym zapisie (do Kosza)");
    private final ProgressBar progress = new ProgressBar(0);
    private final Button saveButton = new Button("Zapisz");
    private final Button cancelButton = new Button("Anuluj");

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        Ffmpeg.executable().exceptionally(e -> {
            Platform.runLater(() -> setStatus("Uwaga: nie znaleziono FFmpeg - zapis nie będzie możliwy. " + e.getMessage(), true));
            return null;
        });

        preview = new PreviewPane();
        timeline = new TimelineView(model);

        BorderPane root = new BorderPane();
        root.setTop(buildTopBar());
        root.setCenter(preview);
        root.setBottom(buildBottom());

        Scene scene = new Scene(root, 1180, 800);
        scene.getStylesheets().add(getClass().getResource("app.css").toExternalForm());
        setupDragAndDrop(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);

        wireModel();

        stage.setTitle("FilmKraker");
        stage.setMinWidth(820);
        stage.setMinHeight(600);
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> {
            if (exporter != null) exporter.cancel();
            preview.dispose();
        });
        stage.show();

        getParameters().getRaw().stream()
                .map(Path::of)
                .filter(Files::isRegularFile)
                .findFirst()
                .ifPresent(this::open);
    }

    // ------------------------------------------------------------------ UI

    private HBox buildTopBar() {
        Button open = new Button("Otwórz…");
        open.setOnAction(e -> chooseFile());
        open.disableProperty().bind(busy);
        fileLabel.getStyleClass().add("file-label");
        HBox.setHgrow(fileLabel, Priority.ALWAYS);
        fileLabel.setMaxWidth(Double.MAX_VALUE);
        HBox top = new HBox(12, open, fileLabel);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("panel");
        return top;
    }

    private VBox buildBottom() {
        // --- sterowanie odtwarzaniem i znacznikami
        playButton.setOnAction(e -> togglePlay());
        playButton.setMinWidth(110);
        playButton.disableProperty().bind(loaded.not().or(preview.playbackSupportedProperty().not()).or(busy));
        preview.playingProperty().addListener((o, a, b) -> playButton.setText(b ? "❚❚ Pauza" : "▶ Odtwórz"));

        timeLabel.getStyleClass().add("time-label");

        Button setStart = new Button("[ Początek tutaj");
        setStart.setTooltip(new Tooltip("Przytnij film od przodu w miejscu wskaźnika (klawisz I)"));
        setStart.setOnAction(e -> setTrimStartHere());
        Button setEnd = new Button("Koniec tutaj ]");
        setEnd.setTooltip(new Tooltip("Przytnij film od tyłu w miejscu wskaźnika (klawisz O)"));
        setEnd.setOnAction(e -> setTrimEndHere());
        Button addCut = new Button("✂ Wytnij fragment");
        addCut.setTooltip(new Tooltip("Dodaj fragment do wycięcia ze środka filmu, zaczynając od wskaźnika (klawisz X).\n"
                + "Przeciągnij czerwone pole lub jego krawędzie na osi czasu. Prawy klik - usuń."));
        addCut.setOnAction(e -> addCut());
        Button reset = new Button("Resetuj");
        reset.setTooltip(new Tooltip("Usuń wszystkie przycięcia i wycięcia"));
        reset.setOnAction(e -> {
            double d = model.getDuration();
            double p = model.getPlayhead();
            model.reset(d);
            model.setPlayhead(p);
        });
        resultPreview.setTooltip(new Tooltip("Podczas odtwarzania pomijaj fragmenty, które zostaną usunięte"));

        for (var b : List.of(setStart, setEnd, addCut, reset)) b.disableProperty().bind(loaded.not().or(busy));
        resultPreview.disableProperty().bind(loaded.not().or(busy));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox transport = new HBox(8, playButton, timeLabel, spacer, setStart, setEnd, addCut, reset, resultPreview);
        transport.setAlignment(Pos.CENTER_LEFT);

        timeline.disableProperty().bind(busy);

        summaryLabel.getStyleClass().add("summary");
        cutChips.setAlignment(Pos.CENTER_LEFT);
        Label hints = new Label("Spacja: odtwórz/pauza · ←/→: ±0,1 s (Shift: ±1 s, Ctrl: ±5 s) · I / O: początek / koniec · X: wytnij · Delete: usuń zaznaczone wycięcie");
        hints.getStyleClass().add("hints");

        // --- zapis
        modeBox.getItems().setAll(Exporter.Mode.values());
        modeBox.getSelectionModel().select(Exporter.Mode.PRECISE);
        modeBox.setTooltip(new Tooltip("Dokładny: cięcie co do klatki, wymaga ponownego kodowania (wolniej).\n"
                + "Szybki: kopiuje strumienie bez utraty jakości, ale cięcie wypada na najbliższej klatce kluczowej."));
        modeBox.disableProperty().bind(busy);
        deleteOriginal.disableProperty().bind(busy);

        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setVisible(false);
        HBox.setHgrow(progress, Priority.ALWAYS);

        saveButton.getStyleClass().add("primary");
        saveButton.setMnemonicParsing(false);
        saveButton.setOnAction(e -> save());
        saveButton.disableProperty().bind(loaded.not().or(busy));
        cancelButton.setOnAction(e -> {
            if (exporter != null) exporter.cancel();
        });
        cancelButton.visibleProperty().bind(busy);
        cancelButton.managedProperty().bind(busy);

        HBox exportRow = new HBox(10, new Label("Tryb:"), modeBox, deleteOriginal, progress, cancelButton, saveButton);
        exportRow.setAlignment(Pos.CENTER_LEFT);

        statusLabel.getStyleClass().add("status");
        statusLabel.setWrapText(true);

        VBox bottom = new VBox(8, transport, timeline, summaryLabel, cutChips, hints, exportRow, statusLabel);
        bottom.getStyleClass().add("panel");
        bottom.setPadding(new Insets(10, 14, 10, 14));
        return bottom;
    }

    private void wireModel() {
        InvalidationListener refresh = o -> refreshSummary();
        model.trimStartProperty().addListener(refresh);
        model.trimEndProperty().addListener(refresh);
        model.durationProperty().addListener(refresh);
        model.getCuts().addListener(refresh);
        timeline.selectedCutProperty().addListener(refresh);
        model.playheadProperty().addListener(o -> updateTimeLabel());
        model.durationProperty().addListener(o -> updateTimeLabel());

        timeline.setOnScrub(t -> {
            if (preview.isPlaying()) preview.pause();
            model.setPlayhead(t);
            preview.showFrame(t);
        });

        preview.setOnDuration(d -> {
            model.reset(d);
            loaded.set(d > 0);
            String note = preview.playbackSupportedProperty().get() ? ""
                    : " (Tylko podgląd stopklatek – JavaFX nie odtwarza tego formatu; zapis działa normalnie.)";
            String base = pendingNotice != null ? pendingNotice
                    : "Wczytano. Przeciągnij żółte uchwyty, aby przyciąć początek i koniec.";
            pendingNotice = null;
            setStatus(d > 0 ? base + note : "Nie udało się odczytać długości filmu.", d <= 0);
        });
        preview.setOnTime(this::onPlaybackTime);
        preview.setOnMessage(m -> setStatus(m, false));
        preview.setOnError(m -> {
            loaded.set(false);
            setStatus(m, true);
        });
        refreshSummary();
    }

    // ------------------------------------------------------------------ plik

    private void chooseFile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Wybierz film");
        fc.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Filmy MP4", "*.mp4", "*.MP4", "*.m4v", "*.mov"),
                new FileChooser.ExtensionFilter("Wszystkie pliki", "*.*"));
        if (currentFile != null && currentFile.getParent() != null && Files.isDirectory(currentFile.getParent())) {
            fc.setInitialDirectory(currentFile.getParent().toFile());
        }
        File f = fc.showOpenDialog(stage);
        if (f != null) open(f.toPath());
    }

    private void open(Path path) {
        if (busy.get()) return;
        if (!Files.isRegularFile(path)) {
            setStatus("Plik nie istnieje: " + path, true);
            return;
        }
        currentFile = path;
        loaded.set(false);
        model.reset(0);
        fileLabel.setText(path.toString());
        stage.setTitle("FilmKraker – " + path.getFileName());
        saveButton.setText("Zapisz jako " + outputFor(path).getFileName());
        setStatus("Wczytywanie…", false);
        preview.load(path);
    }

    private static boolean isVideo(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        return f.isFile() && dot >= 0 && VIDEO_EXT.contains(n.substring(dot + 1));
    }

    private void setupDragAndDrop(Scene scene) {
        scene.setOnDragOver(e -> {
            if (!busy.get() && e.getDragboard().hasFiles()
                    && e.getDragboard().getFiles().stream().anyMatch(FilmKrakerApp::isVideo)) {
                e.acceptTransferModes(TransferMode.COPY_OR_MOVE);
                preview.setDropHighlight(true);
            }
            e.consume();
        });
        scene.setOnDragExited(e -> preview.setDropHighlight(false));
        scene.setOnDragDropped((DragEvent e) -> {
            preview.setDropHighlight(false);
            Optional<File> f = e.getDragboard().hasFiles()
                    ? e.getDragboard().getFiles().stream().filter(FilmKrakerApp::isVideo).findFirst()
                    : Optional.empty();
            f.ifPresent(file -> open(file.toPath()));
            e.setDropCompleted(f.isPresent());
            e.consume();
        });
    }

    // ------------------------------------------------------------------ edycja

    private void setTrimStartHere() {
        double t = model.getPlayhead();
        if (t >= model.getTrimEnd() - model.minGap()) {
            setStatus("Początek musi być przed końcem.", true);
            return;
        }
        model.setTrimStart(t);
    }

    private void setTrimEndHere() {
        double t = model.getPlayhead();
        if (t <= model.getTrimStart() + model.minGap()) {
            setStatus("Koniec musi być po początku.", true);
            return;
        }
        model.setTrimEnd(t);
    }

    private void addCut() {
        double d = model.getDuration();
        if (d <= 0) return;
        double len = Math.max(model.minGap() * 2, Math.min(5, d * 0.1));
        double start = CutModel.clamp(model.getPlayhead(), 0, Math.max(0, d - len));
        Segment s = new Segment(start, Math.min(d, start + len));
        model.getCuts().add(s);
        timeline.selectedCutProperty().set(s);
        setStatus("Dodano wycięcie – dopasuj je, przeciągając czerwone pole lub jego krawędzie.", false);
    }

    private void refreshSummary() {
        if (model.getDuration() <= 0) {
            summaryLabel.setText("");
            cutChips.getChildren().clear();
            return;
        }
        List<Range> keep = model.keepRanges();
        double out = keep.stream().mapToDouble(Range::length).sum();
        summaryLabel.setText(String.format("Zakres: %s – %s    ·    Wycięć ze środka: %d    ·    Długość wyniku: %s (z %s)%s",
                CutModel.fmt(model.getTrimStart()), CutModel.fmt(model.getTrimEnd()), model.getCuts().size(),
                CutModel.fmt(out), CutModel.fmt(model.getDuration()),
                keep.isEmpty() ? "    ·    ⚠ nic nie zostaje!" : ""));

        cutChips.getChildren().clear();
        for (Segment s : model.getCuts()) {
            Label text = new Label("✂ " + CutModel.fmt(s.getStart()) + " – " + CutModel.fmt(s.getEnd()));
            Button remove = new Button("✕");
            remove.setTooltip(new Tooltip("Usuń to wycięcie"));
            remove.setOnAction(e -> model.getCuts().remove(s));
            HBox chip = new HBox(4, text, remove);
            chip.setAlignment(Pos.CENTER_LEFT);
            chip.getStyleClass().add("chip");
            if (s == timeline.selectedCutProperty().get()) chip.getStyleClass().add("selected");
            text.setOnMouseClicked(e -> {
                timeline.selectedCutProperty().set(s);
                model.setPlayhead(s.getStart());
                preview.showFrame(s.getStart());
            });
            cutChips.getChildren().add(chip);
        }
    }

    private void updateTimeLabel() {
        timeLabel.setText(CutModel.fmt(model.getPlayhead()) + " / " + CutModel.fmt(model.getDuration()));
    }

    // ------------------------------------------------------------------ odtwarzanie

    private void togglePlay() {
        if (!loaded.get()) return;
        if (preview.isPlaying()) {
            preview.pause();
            return;
        }
        double t = model.getPlayhead();
        if (t >= model.getDuration() - 0.05) t = model.getTrimStart();
        if (resultPreview.isSelected()) {
            Double next = nextKeepTime(t);
            t = next != null ? next : (model.keepRanges().isEmpty() ? t : model.keepRanges().get(0).start());
        }
        model.setPlayhead(t);
        preview.play(t);
    }

    /** Początek najbliższego zachowanego fragmentu od t (lub t, jeśli już w nim jesteśmy). */
    private Double nextKeepTime(double t) {
        for (Range r : model.keepRanges()) {
            if (r.contains(t)) return t;
            if (r.start() > t) return r.start();
        }
        return null;
    }

    private void onPlaybackTime(double t) {
        model.setPlayhead(t);
        if (!resultPreview.isSelected() || timeline.isDragging()) return;
        Double next = nextKeepTime(t);
        if (next == null) {
            preview.pause();
            model.setPlayhead(model.getTrimEnd());
            preview.showFrame(model.getTrimEnd());
        } else if (next - t > 0.02) {
            preview.jump(next);
        }
    }

    // ------------------------------------------------------------------ klawiatura

    private void onKey(KeyEvent e) {
        if (!loaded.get() || busy.get()) return;
        if (modeBox.isShowing()) return;
        double step = e.isShiftDown() ? 1 : e.isShortcutDown() ? 5 : 0.1;
        switch (e.getCode()) {
            case SPACE -> togglePlay();
            case LEFT, RIGHT -> {
                if (preview.isPlaying()) preview.pause();
                double t = model.getPlayhead() + (e.getCode() == KeyCode.LEFT ? -step : step);
                model.setPlayhead(t);
                preview.showFrame(model.getPlayhead());
            }
            case HOME -> { model.setPlayhead(model.getTrimStart()); preview.showFrame(model.getPlayhead()); }
            case END -> { model.setPlayhead(model.getTrimEnd()); preview.showFrame(model.getPlayhead()); }
            case I -> setTrimStartHere();
            case O -> setTrimEndHere();
            case X -> addCut();
            case DELETE, BACK_SPACE -> {
                Segment s = timeline.selectedCutProperty().get();
                if (s != null) model.getCuts().remove(s);
            }
            default -> { return; }
        }
        e.consume();
    }

    // ------------------------------------------------------------------ zapis

    private static Path outputFor(Path in) {
        String name = in.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return in.resolveSibling(PREFIX + base + ".mp4");
    }

    private void save() {
        if (!loaded.get() || busy.get()) return;
        List<Range> keep = model.keepRanges();
        if (keep.isEmpty()) {
            alert(Alert.AlertType.WARNING, "Nic do zapisania", "Po przycięciu nie zostaje żaden fragment filmu.");
            return;
        }
        Path in = currentFile;
        Path out = outputFor(in);
        if (Files.exists(out)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Plik " + out.getFileName() + " już istnieje. Zastąpić go?", ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Plik istnieje");
            confirm.initOwner(stage);
            if (confirm.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }
        boolean removeOriginal = deleteOriginal.isSelected();
        Exporter.Mode mode = modeBox.getValue();
        preview.pause();

        Exporter job = new Exporter();
        exporter = job;
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                job.run(in, out, keep, mode, p -> updateProgress(p, 1));
                return null;
            }
        };
        progress.progressProperty().bind(task.progressProperty());
        progress.setVisible(true);
        busy.set(true);
        setStatus("Zapisywanie " + out.getFileName() + "…", false);

        task.setOnSucceeded(e -> {
            finishExport();
            if (removeOriginal) {
                deleteOriginalAfterSuccess(in, out);
            } else {
                setStatus("Zapisano: " + out, false);
                alert(Alert.AlertType.INFORMATION, "Gotowe", "Zapisano przycięty film:\n" + out);
            }
        });
        task.setOnFailed(e -> {
            finishExport();
            Throwable ex = task.getException();
            if (ex instanceof java.util.concurrent.CancellationException) {
                setStatus("Anulowano zapis – oryginał pozostał bez zmian.", false);
                return;
            }
            setStatus("Błąd zapisu – oryginał pozostał bez zmian.", true);
            alertDetails("Błąd zapisu", "Nie udało się zapisać przyciętego filmu. Oryginalny plik nie został zmieniony.",
                    ex != null ? String.valueOf(ex.getMessage()) : "Nieznany błąd");
        });
        task.setOnCancelled(e -> {
            finishExport();
            setStatus("Anulowano zapis – oryginał pozostał bez zmian.", false);
        });
        Thread t = new Thread(task, "export");
        t.setDaemon(true);
        t.start();
    }

    private void finishExport() {
        exporter = null;
        busy.set(false);
        progress.progressProperty().unbind();
        progress.setVisible(false);
    }

    /** Usuwa oryginał dopiero po poprawnym zapisaniu kopii. */
    private void deleteOriginalAfterSuccess(Path original, Path output) {
        if (!Files.isRegularFile(output)) {
            setStatus("Nie znaleziono zapisanego pliku – oryginał NIE został usunięty.", true);
            return;
        }
        preview.dispose(); // Windows nie pozwala usunąć otwartego pliku
        busy.set(true);
        setStatus("Usuwanie oryginału…", false);
        Thread t = new Thread(() -> {
            String error = null;
            boolean trashed = false;
            for (int attempt = 0; attempt < 15; attempt++) {
                try {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)
                            && Desktop.getDesktop().moveToTrash(original.toFile())) {
                        trashed = true;
                    } else {
                        Files.deleteIfExists(original);
                    }
                    if (!Files.exists(original)) {
                        error = null;
                        break;
                    }
                    error = "Plik nadal istnieje.";
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            String finalError = error;
            boolean finalTrashed = trashed;
            Platform.runLater(() -> {
                busy.set(false);
                if (finalError == null) {
                    pendingNotice = "Zapisano i otwarto " + output.getFileName() + ". Oryginał "
                            + (finalTrashed ? "przeniesiono do Kosza." : "usunięto.");
                    open(output);
                } else {
                    pendingNotice = "Zapisano " + output.getFileName() + ", ale nie udało się usunąć oryginału.";
                    open(original);
                    alertDetails("Nie usunięto oryginału", "Przycięty film zapisano poprawnie:\n" + output
                            + "\n\nNie udało się jednak usunąć oryginału.", finalError);
                }
            });
        }, "delete-original");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------ komunikaty

    private void setStatus(String text, boolean error) {
        statusLabel.setText(text);
        statusLabel.getStyleClass().remove("status-error");
        if (error) statusLabel.getStyleClass().add("status-error");
    }

    private void alert(Alert.AlertType type, String header, String text) {
        Alert a = new Alert(type, text, ButtonType.OK);
        a.setHeaderText(header);
        a.initOwner(stage);
        a.showAndWait();
    }

    private void alertDetails(String header, String text, String details) {
        Alert a = new Alert(Alert.AlertType.ERROR, text, ButtonType.OK);
        a.setHeaderText(header);
        a.initOwner(stage);
        TextArea area = new TextArea(details);
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount(8);
        a.getDialogPane().setExpandableContent(area);
        a.getDialogPane().setExpanded(true);
        a.showAndWait();
    }

    @Override
    public void stop() {
        if (exporter != null) exporter.cancel();
    }
}
