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
import javafx.scene.control.ButtonBar;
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
import javafx.scene.layout.StackPane;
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
    /** Zapis tylko zmieni nazwę pliku (brak przycięć, zmieniona ocena). */
    private final BooleanProperty renameOnly = new SimpleBooleanProperty(false);

    // ocena w gwiazdkach = liczba znaków "+" na końcu nazwy pliku
    static final int MAX_STARS = 5;
    private final javafx.beans.property.IntegerProperty rating = new javafx.beans.property.SimpleIntegerProperty(0);
    private int initialRating;
    private final Button[] starButtons = new Button[MAX_STARS];
    private int hoverStars = -1;

    private Stage stage;
    private PreviewPane preview;
    private TimelineView timeline;
    private Path currentFile;
    private Exporter exporter;
    /** Komunikat pokazywany po wczytaniu kolejnego pliku (np. wynik zapisu). */
    private String pendingNotice;

    private static final int TITLE_BAR_RGB = 0x15181E;

    private final Label fileLabel = new Label("Nie wybrano pliku");
    private final Label fileMeta = new Label();
    private final Button closeFileButton = new Button();
    private final Label timeCurrent = new Label("00:00.000");
    private final Label timeTotal = new Label("/ 00:00.000");
    private final Label statRange = new Label("–");
    private final Label statCuts = new Label("0");
    private final Label statOut = new Label("–");
    private final Label statSize = new Label("–");
    private final Tooltip statSizeTip = new Tooltip();
    private final Label statSaved = new Label("–");
    private final Tooltip statSavedTip = new Tooltip();
    private long fileSize;
    private Path preciseRateFile;
    private Double preciseRate;
    private boolean preciseEstimating;
    private boolean keyframesLoading;
    private boolean keyframesAnnounce;
    private final Label statusLabel = new Label();
    private final FlowPane cutChips = new FlowPane(8, 8);
    private final Region playIcon = Icons.icon(Icons.PLAY, 16);
    private final Button playButton = new Button();
    private final ComboBox<String> speedBox = new ComboBox<>();
    private double speed = 1.0;
    private final ToggleButton resultPreview = new ToggleButton("Podgląd wyniku");
    private final ToggleButton keyframesToggle = new ToggleButton("Klatki kluczowe");
    private Path keyframesFile;
    private double[] keyframesCache;
    private Ffmpeg.PacketIndex packetIndex;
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

        StackPane previewCard = new StackPane(preview);
        previewCard.getStyleClass().add("preview-card");
        VBox.setVgrow(previewCard, Priority.ALWAYS);
        VBox center = new VBox(12, previewCard, buildEditorCard());
        center.getStyleClass().add("workspace");

        BorderPane root = new BorderPane();
        root.setTop(buildTopBar());
        root.setCenter(center);
        root.setBottom(buildFooter());

        var screen = javafx.stage.Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(root,
                Math.min(1200, screen.getWidth() - 40),
                Math.min(860, screen.getHeight() - 60));
        scene.setFill(javafx.scene.paint.Color.web("#0e1014"));
        scene.getStylesheets().add(css());
        setupDragAndDrop(scene);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);

        wireModel();

        stage.setTitle(AppInfo.title());
        stage.getIcons().setAll(appIcons());
        stage.setMinWidth(820);
        stage.setMinHeight(600);
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> {
            if (exporter != null) exporter.cancel();
            preview.dispose();
        });
        stage.show();
        WindowsTheme.darkTitleBar(stage, TITLE_BAR_RGB);

        getParameters().getRaw().stream()
                .map(Path::of)
                .filter(Files::isRegularFile)
                .findFirst()
                .ifPresent(this::open);
    }

    // ------------------------------------------------------------------ UI

    private String css() {
        return getClass().getResource("app.css").toExternalForm();
    }

    private HBox buildTopBar() {
        Region logo = Icons.icon(Icons.FILM, 20);
        logo.getStyleClass().add("brand-icon");
        Label brand = new Label("Film");
        brand.getStyleClass().add("brand");
        Label brand2 = new Label("Kraker");
        brand2.getStyleClass().addAll("brand", "brand-accent");
        Label version = new Label("v" + AppInfo.VERSION);
        version.getStyleClass().add("version-badge");
        version.setTooltip(new Tooltip("Wersja " + AppInfo.VERSION
                + (AppInfo.BUILD_DATE.isEmpty() ? "" : "\nZbudowano: " + AppInfo.BUILD_DATE)));
        HBox brandBox = new HBox(8, logo, new HBox(brand, brand2), version);
        brandBox.setAlignment(Pos.CENTER_LEFT);

        fileLabel.getStyleClass().add("file-name");
        fileLabel.setTooltip(new Tooltip("Otwórz plik przyciskiem lub przeciągnij go na okno"));
        fileMeta.getStyleClass().add("file-meta");
        closeFileButton.setGraphic(Icons.icon(Icons.CLOSE, 9));
        closeFileButton.getStyleClass().add("file-close");
        closeFileButton.setTooltip(new Tooltip("Zamknij film (Ctrl+W)\nEsc zamyka od razu, bez pytania"));
        closeFileButton.setFocusTraversable(false);
        closeFileButton.setOnAction(e -> closeFile(true));
        closeFileButton.disableProperty().bind(busy);
        closeFileButton.setVisible(false);
        closeFileButton.managedProperty().bind(closeFileButton.visibleProperty());
        HBox filePill = new HBox(10, Icons.icon(Icons.FILM, 13), fileLabel, fileMeta, closeFileButton);
        filePill.setAlignment(Pos.CENTER_LEFT);
        filePill.getStyleClass().add("file-pill");
        filePill.setMinWidth(0);
        fileLabel.setMinWidth(0);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button open = new Button("Otwórz film", Icons.icon(Icons.FOLDER, 15));
        open.getStyleClass().add("accent-outline");
        open.setOnAction(e -> chooseFile());
        open.disableProperty().bind(busy);

        HBox top = new HBox(18, brandBox, filePill, buildRating(), spacer, open);
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("top-bar");
        return top;
    }

    private VBox buildEditorCard() {
        // --- odtwarzanie
        playButton.setGraphic(playIcon);
        playButton.getStyleClass().add("play-button");
        playButton.setTooltip(new Tooltip("Odtwórz / pauza (Spacja)"));
        playButton.setOnAction(e -> togglePlay());
        playButton.disableProperty().bind(loaded.not().or(preview.playbackSupportedProperty().not()).or(busy));
        preview.playingProperty().addListener((o, a, b) -> Icons.setShape(playIcon, b ? Icons.PAUSE : Icons.PLAY));

        timeCurrent.getStyleClass().add("time-current");
        timeTotal.getStyleClass().add("time-total");
        HBox time = new HBox(8, timeCurrent, timeTotal);
        time.setAlignment(Pos.BASELINE_LEFT);

        // --- prędkość odtwarzania: lista lub własna wartość (0,1–8×)
        speedBox.getItems().setAll("0.5x", "1x", "1.5x", "2x", "4x");
        speedBox.setEditable(true);
        speedBox.setValue("1x");
        speedBox.setPrefWidth(92);
        speedBox.getStyleClass().add("speed-box");
        speedBox.setTooltip(new Tooltip("Prędkość odtwarzania – wybierz z listy albo wpisz własną (0,1–8)"
                + " i naciśnij Enter.\nSkróty: [  wolniej,  ]  szybciej,  \\  normalna prędkość."));
        speedBox.disableProperty().bind(loaded.not().or(preview.playbackSupportedProperty().not()).or(busy));
        speedBox.valueProperty().addListener((o, a, v) -> {
            if (v == null) return;
            Double r = parseSpeed(v);
            if (r == null) {
                setStatus("Nieprawidłowa prędkość „" + v + "” – podaj liczbę od 0,1 do 8, np. 3 lub 2,5x.", true);
                Platform.runLater(() -> speedBox.setValue(formatSpeed(speed)));
                return;
            }
            applySpeed(r);
            String norm = formatSpeed(r);
            if (!norm.equals(v)) Platform.runLater(() -> speedBox.setValue(norm));
        });
        // po wybraniu/wpisaniu wartości oddaj klawiaturę skrótom aplikacji
        speedBox.setOnAction(e -> Platform.runLater(() -> timeline.requestFocus()));

        // --- narzędzia
        Button setStart = tool("Początek", Icons.TRIM_START,
                "Przytnij film od przodu w miejscu wskaźnika (klawisz I)");
        setStart.setOnAction(e -> setTrimStartHere());
        Button setEnd = tool("Koniec", Icons.TRIM_END,
                "Przytnij film od tyłu w miejscu wskaźnika (klawisz O)");
        setEnd.setOnAction(e -> setTrimEndHere());
        setStart.getStyleClass().add("seg-left");
        setEnd.getStyleClass().add("seg-right");
        HBox trimGroup = new HBox(1, setStart, setEnd);

        Button addCut = tool("Wytnij fragment", Icons.SCISSORS,
                "Dodaj fragment do wycięcia ze środka filmu, zaczynając od wskaźnika (klawisz X).\n"
                        + "Przeciągnij czerwone pole lub jego krawędzie na osi czasu. Prawy klik – usuń.");
        addCut.getStyleClass().add("danger-soft");
        addCut.setOnAction(e -> addCut());
        Button reset = tool(null, Icons.RESET, "Resetuj – usuń wszystkie przycięcia i wycięcia");
        reset.setOnAction(e -> {
            double d = model.getDuration();
            double p = model.getPlayhead();
            List<Double> marks = List.copyOf(model.getMarkers()); // znaczniki to notatki – zostają
            model.reset(d);
            model.getMarkers().setAll(marks);
            model.setPlayhead(p);
        });
        resultPreview.setGraphic(Icons.icon(Icons.EYE, 15));
        resultPreview.setTooltip(new Tooltip("Podczas odtwarzania pomijaj fragmenty, które zostaną usunięte"));

        for (var b : List.of(setStart, setEnd, addCut, reset)) b.disableProperty().bind(loaded.not().or(busy));
        resultPreview.disableProperty().bind(loaded.not().or(busy));

        keyframesToggle.setGraphic(Icons.icon(Icons.KEYFRAME, 13));
        keyframesToggle.setTooltip(new Tooltip("Pokaż klatki kluczowe na osi czasu (białe kreski).\n"
                + "W trybie Szybkim film może być przycięty tylko na klatce kluczowej –\n"
                + "żółte pola pokazują nadmiar, który zostanie zachowany przed początkiem fragmentu."));
        keyframesToggle.disableProperty().bind(loaded.not().or(busy));
        keyframesToggle.selectedProperty().addListener((o, was, on) -> {
            if (on) loadKeyframes(true);
            else timeline.setKeyframes(null);
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox transport = new HBox(12, playButton, time, speedBox, spacer, trimGroup, addCut, resultPreview, keyframesToggle, reset);
        transport.setAlignment(Pos.CENTER_LEFT);

        timeline.disableProperty().bind(busy);

        // --- podsumowanie
        HBox stats = new HBox(10,
                stat("Zakres", statRange, false),
                stat("Wycięcia", statCuts, false),
                stat("Długość wyniku", statOut, true),
                stat("Szacowany rozmiar", statSize, false),
                stat("Oszczędność", statSaved, false));
        statSizeTip.setShowDelay(javafx.util.Duration.millis(300));
        Tooltip.install(statSize.getParent(), statSizeTip);
        statSavedTip.setShowDelay(javafx.util.Duration.millis(300));
        Tooltip.install(statSaved.getParent(), statSavedTip);
        stats.setAlignment(Pos.CENTER_LEFT);
        stats.setMinWidth(Region.USE_PREF_SIZE);
        cutChips.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(cutChips, Priority.ALWAYS);
        HBox summary = new HBox(16, stats, cutChips);
        summary.setAlignment(Pos.CENTER_LEFT);

        Label hints = new Label("Spacja  odtwórz/pauza   ·   Ctrl+Spacja  znacznik   ·   , / .  poprzedni / następny znacznik   ·   [ / ]  prędkość   ·   ← →  ±0,1 s  (Shift ±1 s, Ctrl ±5 s)\n"
                + "I / O  początek / koniec   ·   X  wytnij   ·   Delete  usuń zaznaczone wycięcie   ·   0–5  ocena   ·   Esc / Ctrl+W  zamknij film");
        hints.getStyleClass().add("hints");

        VBox card = new VBox(12, transport, timeline, summary, hints);
        card.getStyleClass().add("card");
        return card;
    }

    private static Button tool(String text, String svg, String tooltip) {
        Button b = new Button(text, Icons.icon(svg, 15));
        b.setTooltip(new Tooltip(tooltip));
        b.setMnemonicParsing(false);
        if (text == null) b.getStyleClass().add("icon-only");
        return b;
    }

    private static VBox stat(String caption, Label value, boolean highlight) {
        Label c = new Label(caption.toUpperCase(Locale.ROOT));
        c.getStyleClass().add("stat-caption");
        value.getStyleClass().add("stat-value");
        VBox box = new VBox(2, c, value);
        box.getStyleClass().add("stat");
        if (highlight) box.getStyleClass().add("highlight");
        return box;
    }

    /** Ocena filmu w gwiazdkach (0–5). Kliknięcie tej samej gwiazdki ponownie kasuje ocenę. */
    private HBox buildRating() {
        Label caption = new Label("Ocena");
        caption.getStyleClass().add("field-caption");
        HBox stars = new HBox(2);
        stars.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < MAX_STARS; i++) {
            int n = i + 1;
            Button b = new Button(null, Icons.icon(Icons.STAR, 16));
            b.getStyleClass().add("star");
            b.setFocusTraversable(false);
            b.setMnemonicParsing(false);
            Tooltip tip = new Tooltip(n + " " + (n == 1 ? "gwiazdka" : n < 5 ? "gwiazdki" : "gwiazdek")
                    + " – dopisze \"" + "+".repeat(n) + "\" na końcu nazwy pliku (klawisz " + n + ")"
                    + "\nKliknij ponownie, aby usunąć ocenę (klawisz 0)");
            tip.setShowDelay(javafx.util.Duration.millis(400));
            b.setTooltip(tip);
            b.setOnAction(e -> setRating(rating.get() == n ? 0 : n));
            b.setOnMouseEntered(e -> { hoverStars = n; paintStars(); });
            b.setOnMouseExited(e -> { hoverStars = -1; paintStars(); });
            b.disableProperty().bind(loaded.not().or(busy));
            starButtons[i] = b;
            stars.getChildren().add(b);
        }
        rating.addListener((o, a, v) -> {
            paintStars();
            updateSaveButton();
        });
        paintStars();
        HBox box = new HBox(8, caption, stars);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMinWidth(Region.USE_PREF_SIZE);
        return box;
    }

    private void paintStars() {
        int shown = hoverStars > 0 ? hoverStars : rating.get();
        for (int i = 0; i < MAX_STARS; i++) {
            var cls = starButtons[i].getStyleClass();
            cls.removeAll("on", "preview");
            if (i < shown) cls.add(hoverStars > 0 ? "preview" : "on");
        }
    }

    private void setRating(int stars) {
        if (!loaded.get() || busy.get()) return;
        rating.set(Math.max(0, Math.min(MAX_STARS, stars)));
        if (renameOnly.get()) {
            setStatus("Ocena zmieniona – zapisz, aby zmienić nazwę pliku na " + renameTarget(currentFile, rating.get()).getFileName() + ".", false);
        }
    }

    private VBox buildFooter() {
        modeBox.getItems().setAll(Exporter.Mode.values());
        modeBox.getSelectionModel().select(Exporter.Mode.FAST);
        modeBox.setTooltip(new Tooltip("Dokładny: cięcie co do klatki, wymaga ponownego kodowania (wolniej).\n"
                + "Szybki: kopiuje strumienie bez utraty jakości, ale cięcie wypada na najbliższej klatce kluczowej."));
        modeBox.disableProperty().bind(busy);
        modeBox.valueProperty().addListener((o, a, m) -> {
            timeline.setShowOverhang(m == Exporter.Mode.FAST);
            refreshSummary();
        });
        timeline.setShowOverhang(modeBox.getValue() == Exporter.Mode.FAST);
        deleteOriginal.disableProperty().bind(busy.or(renameOnly));
        Label modeCaption = new Label("Tryb zapisu");
        modeCaption.getStyleClass().add("field-caption");

        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setVisible(false);
        HBox.setHgrow(progress, Priority.ALWAYS);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        spacer.visibleProperty().bind(progress.visibleProperty().not());
        spacer.managedProperty().bind(progress.visibleProperty().not());
        progress.managedProperty().bind(progress.visibleProperty());

        saveButton.setGraphic(Icons.icon(Icons.SAVE, 16));
        saveButton.getStyleClass().add("primary");
        saveButton.setMnemonicParsing(false);
        saveButton.setOnAction(e -> save());
        saveButton.disableProperty().bind(loaded.not().or(busy));
        cancelButton.setOnAction(e -> {
            if (exporter != null) exporter.cancel();
        });
        cancelButton.visibleProperty().bind(busy);
        cancelButton.managedProperty().bind(busy);

        HBox row = new HBox(14, modeCaption, modeBox, deleteOriginal, spacer, progress, cancelButton, saveButton);
        row.setAlignment(Pos.CENTER_LEFT);

        statusLabel.getStyleClass().add("status");
        statusLabel.setWrapText(true);

        VBox footer = new VBox(8, row, statusLabel);
        footer.getStyleClass().add("footer");
        return footer;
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
                    : "Wczytano. Przeciągnij uchwyty na krańcach osi czasu, aby przyciąć początek i koniec.";
            pendingNotice = null;
            setStatus(d > 0 ? base + note : "Nie udało się odczytać długości filmu.", d <= 0);
            if (d > 0) loadKeyframes(keyframesToggle.isSelected());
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
        fileLabel.setText(path.getFileName().toString());
        fileLabel.getTooltip().setText(path.toString());
        fileMeta.setText("");
        stage.setTitle(AppInfo.title() + " – " + path.getFileName());
        initialRating = Math.min(MAX_STARS, trailingPluses(baseName(path)));
        rating.set(initialRating);
        updateSaveButton();
        keyframesFile = null;
        keyframesCache = null;
        packetIndex = null;
        keyframesLoading = false;
        preciseRateFile = null;
        preciseRate = null;
        preciseEstimating = false;
        try {
            fileSize = Files.size(path);
        } catch (Exception e) {
            fileSize = 0;
        }
        timeline.setKeyframes(null);
        closeFileButton.setVisible(true);
        setStatus("Wczytywanie…", false);
        preview.load(path);
    }

    /** Czy użytkownik zmienił zaznaczenie (przycięcie lub wycięcia) otwartego filmu. */
    private boolean hasEdits() {
        double d = model.getDuration();
        if (d <= 0) return false;
        return !model.getCuts().isEmpty()
                || model.getTrimStart() > 0.0005
                || model.getTrimEnd() < d - 0.0005;
    }

    /**
     * Zamyka (odmontowuje) wczytany film i przywraca ekran startowy.
     *
     * @param ask czy pytać o potwierdzenie, gdy są zaznaczone przycięcia lub wycięcia
     */
    private void closeFile(boolean ask) {
        if (busy.get() || currentFile == null) return;
        if (ask && hasEdits()) {
            ButtonType close = new ButtonType("Zamknij film", ButtonBar.ButtonData.OK_DONE);
            ButtonType keep = new ButtonType("Anuluj", ButtonBar.ButtonData.CANCEL_CLOSE);
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Zaznaczone przycięcia i wycięcia zostaną utracone.", close, keep);
            confirm.setHeaderText("Zamknąć film " + currentFile.getFileName() + "?");
            styled(confirm);
            if (confirm.showAndWait().orElse(keep) != close) return;
        }
        Path closed = currentFile;
        preview.clear();
        currentFile = null;
        loaded.set(false);
        model.getCuts().clear();
        model.reset(0);
        timeline.selectedCutProperty().set(null);
        fileLabel.setText("Nie wybrano pliku");
        fileLabel.getTooltip().setText("Otwórz plik przyciskiem lub przeciągnij go na okno");
        fileMeta.setText("");
        closeFileButton.setVisible(false);
        stage.setTitle(AppInfo.title());
        initialRating = 0;
        rating.set(0);
        updateSaveButton();
        keyframesFile = null;
        keyframesCache = null;
        packetIndex = null;
        keyframesLoading = false;
        keyframesAnnounce = false;
        preciseRateFile = null;
        preciseRate = null;
        preciseEstimating = false;
        fileSize = 0;
        timeline.setKeyframes(null);
        refreshSummary();
        setStatus("Zamknięto " + closed.getFileName() + ". Przeciągnij nowy film na okno lub użyj przycisku Otwórz film.", false);
    }

    /**
     * Odczytuje (w tle) klatki kluczowe otwartego filmu. Są potrzebne do szacowania rozmiaru,
     * a na osi czasu pokazywane tylko po włączeniu przycisku "Klatki kluczowe".
     *
     * @param announce czy pokazać podsumowanie w wierszu komunikatów
     */
    private void loadKeyframes(boolean announce) {
        Path file = currentFile;
        if (file == null || !loaded.get()) return;
        if (file.equals(keyframesFile) && keyframesCache != null) {
            showKeyframes(announce);
            return;
        }
        keyframesAnnounce |= announce;
        if (keyframesLoading) return;
        keyframesLoading = true;
        if (announce) setStatus("Odczytywanie klatek kluczowych…", false);
        Thread t = new Thread(() -> {
            try {
                Ffmpeg.PacketIndex index = Ffmpeg.packetIndex(file);
                Platform.runLater(() -> {
                    if (!file.equals(currentFile)) return;
                    keyframesLoading = false;
                    keyframesFile = file;
                    keyframesCache = index.keyframes();
                    packetIndex = index;
                    showKeyframes(keyframesAnnounce);
                    keyframesAnnounce = false;
                    refreshSummary();
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    if (!file.equals(currentFile)) return;
                    keyframesLoading = false;
                    if (keyframesAnnounce || keyframesToggle.isSelected()) {
                        keyframesToggle.setSelected(false);
                        setStatus("Nie udało się odczytać klatek kluczowych: " + e.getMessage(), true);
                    }
                    keyframesAnnounce = false;
                });
            }
        }, "keyframes");
        t.setDaemon(true);
        t.start();
    }

    private void showKeyframes(boolean announce) {
        if (!keyframesToggle.isSelected()) return;
        timeline.setKeyframes(keyframesCache);
        if (announce) setStatus(keyframesSummary(keyframesCache), false);
    }

    private String keyframesSummary(double[] kf) {
        if (kf.length == 0) return "Nie znaleziono klatek kluczowych w tym pliku.";
        double maxGap = 0;
        for (int i = 1; i < kf.length; i++) maxGap = Math.max(maxGap, kf[i] - kf[i - 1]);
        maxGap = Math.max(maxGap, model.getDuration() - kf[kf.length - 1]);
        String text = String.format("Klatki kluczowe: %d, średnio co %.1f s (najdłuższy odstęp %.1f s).",
                kf.length, model.getDuration() / kf.length, maxGap);
        if (modeBox.getValue() == Exporter.Mode.FAST) {
            text += " Żółte pola to nadmiar, który tryb Szybki zachowa przed początkiem fragmentu.";
        }
        return text;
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
        updateSaveButton();
        if (model.getDuration() <= 0) {
            statRange.setText("–");
            statCuts.setText("0");
            statOut.setText("–");
            statSize.setText("–");
            setSavings(null);
            cutChips.getChildren().clear();
            return;
        }
        List<Range> keep = model.keepRanges();
        double out = keep.stream().mapToDouble(Range::length).sum();
        fileMeta.setText(CutModel.fmt(model.getDuration()) + (fileSize > 0 ? "  ·  " + formatBytes(fileSize) : ""));
        statRange.setText(CutModel.fmt(model.getTrimStart()) + "  –  " + CutModel.fmt(model.getTrimEnd()));
        statCuts.setText(String.valueOf(model.getCuts().size()));
        statOut.setText(keep.isEmpty() ? "nic nie zostaje!" : CutModel.fmt(out));
        updateSizeEstimate(keep, out);

        cutChips.getChildren().clear();
        for (Segment s : model.getCuts()) {
            Label text = new Label(CutModel.fmt(s.getStart()) + " – " + CutModel.fmt(s.getEnd()),
                    Icons.icon(Icons.SCISSORS, 12));
            Button remove = new Button(null, Icons.icon(Icons.CLOSE, 9));
            remove.setTooltip(new Tooltip("Usuń to wycięcie"));
            remove.setOnAction(e -> model.getCuts().remove(s));
            HBox chip = new HBox(6, text, remove);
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

    /** Szacowany rozmiar pliku wynikowego dla bieżącego trybu zapisu. */
    private void updateSizeEstimate(List<Range> keep, double outDuration) {
        double d = model.getDuration();
        if (keep.isEmpty() || d <= 0 || fileSize <= 0) {
            statSize.setText(keep.isEmpty() ? "0 B" : "–");
            statSizeTip.setText("");
            setSavings(keep.isEmpty() && fileSize > 0 ? 0.0 : null);
            return;
        }
        if (modeBox.getValue() == Exporter.Mode.FAST) {
            // strumienie są kopiowane bez zmian, a każdy fragment zaczyna się od wcześniejszej
            // klatki kluczowej (nadmiar); jeśli znamy indeks pakietów - sumujemy dokładne rozmiary
            boolean kfKnown = currentFile != null && currentFile.equals(keyframesFile) && keyframesCache != null;
            double effective = 0;
            long packetBytes = 0;
            for (Range r : keep) {
                double start = kfKnown ? TimelineView.previousKeyframe(keyframesCache, r.start()) : r.start();
                effective += r.end() - start;
                if (kfKnown && packetIndex != null) packetBytes += packetIndex.bytesBetween(start, r.end());
            }
            double bytes = kfKnown && packetIndex != null
                    ? packetBytes * 1.003 + 4096          // + nagłówki kontenera MP4 (ok. 0,3%)
                    : fileSize * Math.min(1.0, effective / d);
            statSize.setText("≈ " + formatBytes((long) bytes) + "  (" + percent(bytes) + ")");
            setSavings(bytes);
            statSizeTip.setText((packetIndex != null && kfKnown
                    ? "Tryb Szybki kopiuje dane bez zmian – policzono rzeczywisty rozmiar zachowanych fragmentów."
                    : "Tryb Szybki kopiuje dane bez zmian – szacunek proporcjonalny do długości.")
                    + (kfKnown && effective - outDuration > 0.05
                    ? String.format("%nUwzględniono nadmiar do klatek kluczowych: +%s.", CutModel.fmt(effective - outDuration))
                    : "")
                    + "\nOryginał: " + formatBytes(fileSize) + ".");
        } else {
            Path file = currentFile;
            if (file != null && file.equals(preciseRateFile) && preciseRate != null) {
                double bytes = preciseRate * outDuration;
                statSize.setText("≈ " + formatBytes((long) bytes) + "  (" + percent(bytes) + ")");
                setSavings(bytes);
                statSizeTip.setText("Tryb Dokładny koduje film od nowa – rozmiar oszacowano na podstawie"
                        + "\nkilku zakodowanych próbek. Rzeczywisty wynik może się różnić o kilkanaście procent."
                        + "\nOryginał: " + formatBytes(fileSize) + ".");
            } else {
                statSize.setText("obliczanie…");
                statSaved.setText("obliczanie…");
                statSaved.getStyleClass().removeAll("saved-plus", "saved-minus");
                statSavedTip.setText("");
                statSizeTip.setText("Kodowanie krótkich próbek, żeby oszacować rozmiar w trybie Dokładnym…");
                estimatePreciseRate();
            }
        }
    }

    /**
     * Pokazuje, ile miejsca zaoszczędzi zapis względem oryginału.
     *
     * @param outBytes szacowany rozmiar wyniku albo {@code null}, gdy nieznany
     */
    private void setSavings(Double outBytes) {
        statSaved.getStyleClass().removeAll("saved-plus", "saved-minus");
        if (outBytes == null || fileSize <= 0) {
            statSaved.setText("–");
            statSavedTip.setText("");
            return;
        }
        double saved = fileSize - outBytes;
        if (saved >= 0) {
            statSaved.setText("≈ " + formatBytes((long) saved) + "  (" + percent(saved) + ")");
            statSaved.getStyleClass().add("saved-plus");
            statSavedTip.setText("Tyle miejsca zwolni się na dysku, jeśli zachowasz tylko przycięty plik"
                    + "\n(np. z opcją usunięcia oryginału). Oryginał: " + formatBytes(fileSize) + ".");
        } else {
            statSaved.setText("brak  (+" + formatBytes((long) -saved) + ")");
            statSaved.getStyleClass().add("saved-minus");
            statSavedTip.setText("Przycięty plik będzie większy od oryginału o ok. " + formatBytes((long) -saved) + "."
                    + "\nW trybie Szybkim zwykle przez powtórzone fragmenty przy rzadkich klatkach kluczowych,"
                    + "\nw Dokładnym – przez kodowanie w wysokiej jakości.");
        }
    }

    /** W tle koduje próbki filmu, żeby oszacować rozmiar w trybie Dokładnym. */
    private void estimatePreciseRate() {
        Path file = currentFile;
        if (file == null || preciseEstimating || busy.get()) return;
        preciseEstimating = true;
        Thread t = new Thread(() -> {
            Double rate = null;
            try {
                rate = Exporter.estimatePreciseBytesPerSecond(file);
            } catch (Exception ignored) {
            }
            Double result = rate;
            Platform.runLater(() -> {
                if (!file.equals(currentFile)) return;
                preciseEstimating = false;
                preciseRateFile = file;
                preciseRate = result;
                if (result == null) {
                    statSize.setText("nieznany");
                    setSavings(null);
                    statSizeTip.setText("Nie udało się oszacować rozmiaru w trybie Dokładnym.");
                } else {
                    refreshSummary();
                }
            });
        }, "size-estimate");
        t.setDaemon(true);
        t.start();
    }

    private String percent(double bytes) {
        return Math.round(100.0 * bytes / fileSize) + "%";
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format("%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(mb < 10 ? "%.1f MB" : "%.0f MB", mb);
        return String.format("%.2f GB", mb / 1024.0);
    }

    private void updateTimeLabel() {
        timeCurrent.setText(CutModel.fmt(model.getPlayhead()));
        timeTotal.setText("/ " + CutModel.fmt(model.getDuration()));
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
        if (busy.get() || modeBox.isShowing() || speedBox.isShowing()) return;
        // wpisywanie prędkości: klawisze trafiają do pola tekstowego, nie do skrótów
        if (stage.getScene().getFocusOwner() instanceof javafx.scene.control.TextInputControl) {
            if (e.getCode() == KeyCode.ESCAPE) {
                speedBox.getEditor().setText(formatSpeed(speed));
                timeline.requestFocus();
                e.consume();
            }
            return;
        }
        boolean esc = e.getCode() == KeyCode.ESCAPE && !e.isShortcutDown() && !e.isShiftDown() && !e.isAltDown();
        if (esc || e.getCode() == KeyCode.W && e.isShortcutDown()) {
            if (currentFile != null && !timeline.isDragging()) {
                e.consume();
                closeFile(!esc); // Esc zamyka od razu, bez pytania
            }
            return;
        }
        if (!loaded.get()) return;
        double step = e.isShiftDown() ? 1 : e.isShortcutDown() ? 5 : 0.1;
        switch (e.getCode()) {
            case SPACE -> {
                if (e.isShortcutDown()) addMarkerNow();
                else togglePlay();
            }
            case COMMA, PERIOD -> {
                Double m = model.neighbourMarker(model.getPlayhead(), e.getCode() == KeyCode.COMMA ? -1 : 1);
                if (m == null) return;
                if (preview.isPlaying()) preview.pause();
                model.setPlayhead(m);
                preview.showFrame(m);
            }
            case OPEN_BRACKET, CLOSE_BRACKET -> stepSpeed(e.getCode() == KeyCode.CLOSE_BRACKET ? 1 : -1);
            case BACK_SLASH -> speedBox.setValue("1x");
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
            case DIGIT0, DIGIT1, DIGIT2, DIGIT3, DIGIT4, DIGIT5,
                 NUMPAD0, NUMPAD1, NUMPAD2, NUMPAD3, NUMPAD4, NUMPAD5 -> {
                if (e.isShortcutDown() || e.isAltDown()) return;
                String d = e.getCode().getName();
                setRating(d.charAt(d.length() - 1) - '0');
            }
            case DELETE, BACK_SPACE -> {
                Segment s = timeline.selectedCutProperty().get();
                if (s != null) model.getCuts().remove(s);
            }
            default -> { return; }
        }
        e.consume();
    }

    // ------------------------------------------------------------------ prędkość i znaczniki

    private static final double[] SPEED_STEPS = {0.25, 0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4, 6, 8};

    /** "2", "2x", "2,5", "1.5×" → liczba; null, jeśli nie da się odczytać lub poza zakresem. */
    static Double parseSpeed(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT).replace(',', '.').replace("×", "").replace("x", "").trim();
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || v < PreviewPane.MIN_RATE - 1e-9 || v > PreviewPane.MAX_RATE + 1e-9) return null;
            return v;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static String formatSpeed(double v) {
        String s = String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        return s + "x";
    }

    private void applySpeed(double r) {
        speed = r;
        preview.setRate(r);
        if (loaded.get()) setStatus("Prędkość odtwarzania: " + formatSpeed(r).replace('.', ',') + ".", false);
    }

    /** Następna / poprzednia typowa prędkość (klawisze [ i ]). */
    private void stepSpeed(int dir) {
        if (speedBox.isDisabled()) return;
        double next = speed;
        if (dir > 0) {
            for (double s : SPEED_STEPS) if (s > speed + 1e-6) { next = s; break; }
        } else {
            for (int i = SPEED_STEPS.length - 1; i >= 0; i--) if (SPEED_STEPS[i] < speed - 1e-6) { next = SPEED_STEPS[i]; break; }
        }
        speedBox.setValue(formatSpeed(next));
    }

    /** Ctrl+Spacja: znacznik dokładnie w chwili naciśnięcia (także w trakcie odtwarzania). */
    private void addMarkerNow() {
        double t = preview.currentTime(model.getPlayhead());
        int n = model.addMarker(t);
        if (n < 0) {
            setStatus("W tym miejscu już jest znacznik (" + CutModel.fmt(t) + ").", false);
        } else {
            setStatus("Znacznik " + n + " w " + CutModel.fmt(t) + "   ·   , / .  skok do poprzedniego / następnego,"
                    + " prawy przycisk na znaczniku – usuń. Uchwyty i wskaźnik przyklejają się do znaczników.", false);
        }
    }

    // ------------------------------------------------------------------ zapis

    /** Nazwa pliku bez rozszerzenia. */
    static String baseName(Path p) {
        String name = p.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Rozszerzenie z kropką (np. ".mp4") albo pusty napis. */
    static String extension(Path p) {
        String name = p.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    static int trailingPluses(String base) {
        int n = 0;
        while (n < base.length() && base.charAt(base.length() - 1 - n) == '+') n++;
        return n;
    }

    /** Podstawa nazwy z liczbą znaków "+" na końcu ustawioną na {@code stars} (istniejące są zastępowane). */
    static String withRating(String base, int stars) {
        String stripped = base.substring(0, base.length() - trailingPluses(base));
        if (stripped.isEmpty()) stripped = base; // nazwa złożona z samych "+": nie ruszamy jej
        else stripped = stripped + "+".repeat(stars);
        return stripped;
    }

    static Path outputFor(Path in, int stars) {
        return in.resolveSibling(PREFIX + withRating(baseName(in), stars) + ".mp4");
    }

    static Path renameTarget(Path in, int stars) {
        return in.resolveSibling(withRating(baseName(in), stars) + extension(in));
    }

    /** Tekst przycisku zapisu: przycięta kopia albo sama zmiana nazwy (gdy zmieniono tylko ocenę). */
    private void updateSaveButton() {
        if (currentFile == null) {
            renameOnly.set(false);
            saveButton.setText("Zapisz");
            return;
        }
        boolean rename = !hasEdits() && rating.get() != initialRating;
        renameOnly.set(rename);
        saveButton.setText(rename
                ? "Zmień nazwę na " + renameTarget(currentFile, rating.get()).getFileName()
                : "Zapisz jako " + outputFor(currentFile, rating.get()).getFileName());
    }

    /** Zmienia tylko nazwę oryginału (bez kopiowania filmu), dopisując ocenę w postaci znaków "+". */
    private void renameOriginal() {
        Path in = currentFile;
        Path target = renameTarget(in, rating.get());
        if (target.getFileName().toString().equals(in.getFileName().toString())) return;
        boolean sameFile = target.toString().equalsIgnoreCase(in.toString()); // np. tylko wielkość liter
        if (!sameFile && Files.exists(target)) {
            alert(Alert.AlertType.WARNING, "Plik istnieje",
                    "Nie można zmienić nazwy – plik " + target.getFileName() + " już istnieje.");
            return;
        }
        preview.dispose(); // Windows nie pozwala zmienić nazwy otwartego pliku
        busy.set(true);
        setStatus("Zmiana nazwy…", false);
        Thread t = new Thread(() -> {
            String error = null;
            for (int attempt = 0; attempt < 15; attempt++) {
                try {
                    Files.move(in, target);
                    error = null;
                    break;
                } catch (Exception ex) {
                    error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
                }
                try {
                    Thread.sleep(200);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            String finalError = error;
            Platform.runLater(() -> {
                busy.set(false);
                if (finalError == null) {
                    pendingNotice = "Zmieniono nazwę na " + target.getFileName() + ".";
                    open(target);
                } else {
                    pendingNotice = "Nie udało się zmienić nazwy – plik pozostał bez zmian.";
                    open(in);
                    alertDetails("Nie zmieniono nazwy", "Nie udało się zmienić nazwy pliku:\n" + in, finalError);
                }
            });
        }, "rename");
        t.setDaemon(true);
        t.start();
    }

    private void save() {
        if (!loaded.get() || busy.get()) return;
        if (renameOnly.get()) {
            renameOriginal();
            return;
        }
        List<Range> keep = model.keepRanges();
        if (keep.isEmpty()) {
            alert(Alert.AlertType.WARNING, "Nic do zapisania", "Po przycięciu nie zostaje żaden fragment filmu.");
            return;
        }
        Path in = currentFile;
        Path out = outputFor(in, rating.get());
        if (Files.exists(out)) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Plik " + out.getFileName() + " już istnieje. Zastąpić go?", ButtonType.YES, ButtonType.NO);
            confirm.setHeaderText("Plik istnieje");
            styled(confirm);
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

    /** Ciemny motyw dla okien dialogowych. */
    private static List<javafx.scene.image.Image> icons;

    /** Ikona aplikacji w kilku rozmiarach (okno, pasek zadań, Alt+Tab). */
    static List<javafx.scene.image.Image> appIcons() {
        if (icons == null) {
            icons = new java.util.ArrayList<>();
            for (int s : new int[]{16, 24, 32, 48, 64, 128, 256}) {
                var url = FilmKrakerApp.class.getResource("icon-" + s + ".png");
                if (url != null) icons.add(new javafx.scene.image.Image(url.toExternalForm()));
            }
        }
        return icons;
    }

    private void styled(Alert a) {
        a.initOwner(stage);
        a.setTitle("FilmKraker");
        if (a.getDialogPane().getScene().getWindow() instanceof Stage s) s.getIcons().setAll(appIcons());
        a.getDialogPane().getStylesheets().add(css());
        a.setOnShown(e -> Platform.runLater(() ->
                WindowsTheme.darkTitleBar((Stage) a.getDialogPane().getScene().getWindow(), TITLE_BAR_RGB)));
        String svg = switch (a.getAlertType()) {
            case ERROR -> Icons.CLOSE;
            case WARNING -> "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z";
            case CONFIRMATION -> "M11 18h2v-2h-2v2zm1-16C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm0-14c-2.21 0-4 1.79-4 4h2c0-1.1.9-2 2-2s2 .9 2 2c0 2-3 1.75-3 5h2c0-2.25 3-2.5 3-5 0-2.21-1.79-4-4-4z";
            default -> "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z";
        };
        StackPane badge = new StackPane(Icons.icon(svg, 22));
        badge.getStyleClass().addAll("dialog-badge", a.getAlertType().name().toLowerCase(Locale.ROOT));
        a.setGraphic(badge);
    }

    private void alert(Alert.AlertType type, String header, String text) {
        Alert a = new Alert(type, text, ButtonType.OK);
        a.setHeaderText(header);
        styled(a);
        a.showAndWait();
    }

    private void alertDetails(String header, String text, String details) {
        Alert a = new Alert(Alert.AlertType.ERROR, text, ButtonType.OK);
        a.setHeaderText(header);
        styled(a);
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
