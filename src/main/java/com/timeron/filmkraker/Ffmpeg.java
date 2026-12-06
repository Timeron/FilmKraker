package com.timeron.filmkraker;

import org.bytedeco.javacpp.Loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dostęp do programu ffmpeg: odnalezienie go, odczyt informacji o pliku i pobieranie pojedynczych klatek.
 */
public final class Ffmpeg {

    public record MediaInfo(double duration, boolean hasVideo, boolean hasAudio) {}

    private static final Pattern DURATION = Pattern.compile("Duration:\\s*(\\d+):(\\d{2}):(\\d{2}(?:\\.\\d+)?)");
    private static final Pattern VIDEO = Pattern.compile("Stream #\\S+.*?: Video:");
    private static final Pattern AUDIO = Pattern.compile("Stream #\\S+.*?: Audio:");

    private static CompletableFuture<String> executable;

    private Ffmpeg() {}

    /** Asynchronicznie lokalizuje ffmpeg (przy pierwszym wywołaniu rozpakowuje wbudowaną wersję). */
    public static synchronized CompletableFuture<String> executable() {
        if (executable == null) {
            executable = CompletableFuture.supplyAsync(Ffmpeg::locate);
        }
        return executable;
    }

    /** Ścieżka do ffmpeg - blokuje do czasu jej ustalenia. Nie wołać z wątku FX. */
    public static String exe() throws IOException {
        try {
            return executable().join();
        } catch (CompletionException e) {
            throw new IOException("Nie znaleziono programu FFmpeg: " + e.getCause().getMessage(), e.getCause());
        }
    }

    /** Katalog zasobów z programami FFmpeg w jarze platformy (bytedeco, wersja GPL). */
    private static final String BUNDLE_DIR = "org/bytedeco/ffmpeg/windows-x86_64-gpl/";

    private static Path bundleDir;

    /**
     * Wypakowuje ffmpeg.exe, ffprobe.exe i potrzebne im biblioteki DLL z jara do
     * %LOCALAPPDATA%\FilmKraker\&lt;nazwa jara&gt;\ (tylko przy pierwszym uruchomieniu lub zmianie wersji).
     * <p>
     * Programy są uruchamiane jako osobne procesy, więc - w przeciwieństwie do {@code Loader.load()} z javacpp -
     * nie ładujemy ok. 100 MB bibliotek FFmpeg (i ich wrapperów JNI) do pamięci aplikacji.
     */
    private static synchronized Path extractBundle() throws IOException {
        if (bundleDir != null) return bundleDir;
        java.net.URL url = Ffmpeg.class.getClassLoader().getResource(BUNDLE_DIR + "ffmpeg.exe");
        if (url == null) throw new IOException("brak " + BUNDLE_DIR + "ffmpeg.exe w classpath");
        java.net.JarURLConnection conn = (java.net.JarURLConnection) url.openConnection();
        conn.setUseCaches(false);
        try (java.util.jar.JarFile jar = conn.getJarFile()) {
            String jarName = Path.of(jar.getName()).getFileName().toString().replaceFirst("\\.jar$", "");
            String base = System.getenv("LOCALAPPDATA");
            Path dir = (base != null ? Path.of(base) : Path.of(System.getProperty("user.home"), "AppData", "Local"))
                    .resolve("FilmKraker").resolve(jarName);
            Files.createDirectories(dir);
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                java.util.jar.JarEntry e = entries.nextElement();
                String name = e.getName();
                if (e.isDirectory() || !name.startsWith(BUNDLE_DIR)) continue;
                String file = name.substring(BUNDLE_DIR.length());
                if (file.contains("/") || file.startsWith("jni")) continue; // wrappery JNI są zbędne
                Path target = dir.resolve(file);
                if (Files.isRegularFile(target) && Files.size(target) == e.getSize()) continue;
                Path tmp = dir.resolve(file + "." + ProcessHandle.current().pid() + ".tmp"); // 2 instancje naraz
                try (var in = jar.getInputStream(e)) {
                    Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }
            bundleDir = dir;
            return dir;
        }
    }

    /** Ścieżka do wbudowanego programu (ffmpeg.exe / ffprobe.exe) albo null. */
    private static String bundled(String exe) throws IOException {
        Path p = extractBundle().resolve(exe);
        return Files.isRegularFile(p) ? p.toString() : null;
    }

    private static String locate() {
        Throwable bundledError = null;
        try {
            String path = bundled("ffmpeg.exe");
            if (path != null) return path;
        } catch (Throwable t) {
            bundledError = t;
        }
        try {
            // zapasowo: dotychczasowy mechanizm javacpp (ładuje biblioteki do procesu)
            String path = Loader.load(org.bytedeco.ffmpeg.ffmpeg.class);
            if (path != null && Files.isRegularFile(Path.of(path))) return path;
        } catch (Throwable t) {
            if (bundledError == null) bundledError = t;
        }
        // Zapasowo: ffmpeg.exe obok aplikacji albo w PATH
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null) {
            Path local = Path.of(appPath).getParent().resolve("ffmpeg.exe");
            if (Files.isRegularFile(local)) return local.toString();
        }
        if (runs("ffmpeg")) return "ffmpeg";
        throw new IllegalStateException("brak wbudowanego FFmpeg i brak ffmpeg w PATH"
                + (bundledError != null ? " (" + bundledError + ")" : ""));
    }

    private static boolean runs(String cmd) {
        try {
            Process p = new ProcessBuilder(cmd, "-version")
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static MediaInfo probe(Path file) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(exe(), "-hide_banner", "-nostdin", "-i", file.toString())
                .redirectErrorStream(true)
                .start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        Matcher m = DURATION.matcher(out);
        if (!m.find()) {
            throw new IOException("Nie można odczytać pliku wideo.\n" + tail(out, 6));
        }
        double duration = Integer.parseInt(m.group(1)) * 3600
                + Integer.parseInt(m.group(2)) * 60
                + Double.parseDouble(m.group(3));
        return new MediaInfo(duration, VIDEO.matcher(out).find(), AUDIO.matcher(out).find());
    }

    // ------------------------------------------------------------ klatki kluczowe (ffprobe)

    private static CompletableFuture<String> probeExecutable;

    private static synchronized CompletableFuture<String> probeExecutable() {
        if (probeExecutable == null) {
            probeExecutable = CompletableFuture.supplyAsync(Ffmpeg::locateProbe);
        }
        return probeExecutable;
    }

    private static String locateProbe() {
        try {
            String path = bundled("ffprobe.exe");
            if (path != null) return path;
        } catch (Throwable ignored) {
        }
        try {
            String path = Loader.load(org.bytedeco.ffmpeg.ffprobe.class);
            if (path != null && Files.isRegularFile(Path.of(path))) return path;
        } catch (Throwable ignored) {
        }
        try {
            Path sibling = Path.of(exe()).resolveSibling("ffprobe.exe");
            if (Files.isRegularFile(sibling)) return sibling.toString();
        } catch (Exception ignored) {
        }
        if (runs("ffprobe")) return "ffprobe";
        throw new IllegalStateException("nie znaleziono programu ffprobe");
    }

    /**
     * Indeks pakietów pliku: klatki kluczowe pierwszego strumienia wideo oraz skumulowany rozmiar
     * danych obrazu i dźwięku w czasie. Pozwala dokładnie policzyć, ile bajtów zajmie dowolny
     * zakres filmu skopiowany bez rekompresji.
     *
     * @param keyframes czasy klatek kluczowych (s, posortowane)
     * @param times     czasy pakietów wideo i audio (s, posortowane)
     * @param cumBytes  cumBytes[i] = suma rozmiarów pakietów 0..i-1 (długość = times.length + 1)
     */
    public record PacketIndex(double[] keyframes, double[] times, long[] cumBytes) {

        /** Liczba bajtów danych wideo i audio z przedziału [from, to). */
        public long bytesBetween(double from, double to) {
            if (to <= from) return 0;
            return cumBytes[lowerBound(to)] - cumBytes[lowerBound(from)];
        }

        private int lowerBound(double t) {
            int lo = 0, hi = times.length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (times[mid] < t) lo = mid + 1;
                else hi = mid;
            }
            return lo;
        }
    }

    /**
     * Czyta tylko nagłówki pakietów (bez dekodowania obrazu), więc działa szybko także dla długich filmów.
     */
    public static PacketIndex packetIndex(Path file) throws IOException, InterruptedException {
        String probe;
        try {
            probe = probeExecutable().join();
        } catch (CompletionException e) {
            throw new IOException("Nie znaleziono programu ffprobe: " + e.getCause().getMessage(), e.getCause());
        }
        // kolejność pól w CSV: pakiet = stream_index,pts_time,size,flags; strumień = index,codec_type; format = start_time
        Process p = new ProcessBuilder(probe, "-v", "error",
                "-show_entries", "packet=stream_index,pts_time,size,flags:stream=index,codec_type:format=start_time",
                "-of", "csv=p=0", file.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        record Pkt(int stream, double time, long size, boolean key) {}
        List<Pkt> packets = new ArrayList<>();
        java.util.Map<Integer, String> types = new java.util.HashMap<>();
        double start = 0;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.trim().split(",");
                try {
                    if (f.length >= 4) {
                        packets.add(new Pkt(Integer.parseInt(f[0]), Double.parseDouble(f[1]),
                                Long.parseLong(f[2]), f[3].contains("K")));
                    } else if (f.length == 2) {
                        types.put(Integer.parseInt(f[0]), f[1]);
                    } else if (f.length == 1 && !f[0].isEmpty()) {
                        start = Double.parseDouble(f[0]);
                    }
                } catch (NumberFormatException ignored) {
                    // "N/A" (np. pakiety bez znacznika czasu)
                }
            }
        }
        int exit = p.waitFor();
        int video = types.entrySet().stream()
                .filter(e -> "video".equals(e.getValue()))
                .mapToInt(java.util.Map.Entry::getKey)
                .min().orElse(-1);
        if (video < 0 || (exit != 0 && packets.isEmpty())) {
            throw new IOException("ffprobe nie odczytał pakietów wideo.");
        }
        double offset = start;
        double[] keyframes = packets.stream()
                .filter(k -> k.stream() == video && k.key())
                .mapToDouble(k -> Math.max(0, k.time() - offset))
                .sorted().distinct().toArray();
        List<Pkt> media = packets.stream()
                .filter(k -> {
                    String t = types.get(k.stream());
                    return "video".equals(t) || "audio".equals(t);
                })
                .sorted(java.util.Comparator.comparingDouble(Pkt::time))
                .toList();
        double[] times = new double[media.size()];
        long[] cum = new long[media.size() + 1];
        for (int i = 0; i < media.size(); i++) {
            times[i] = Math.max(0, media.get(i).time() - offset);
            cum[i + 1] = cum[i] + media.get(i).size();
        }
        return new PacketIndex(keyframes, times, cum);
    }

    /** Zwraca klatkę z chwili {@code t} jako PNG. */
    public static byte[] grabFrame(Path file, double t, int maxWidth) throws IOException, InterruptedException {
        List<String> cmd = List.of(exe(), "-hide_banner", "-nostdin", "-loglevel", "error",
                "-ss", num(t), "-i", file.toString(),
                "-frames:v", "1",
                "-vf", "scale='min(" + maxWidth + ",iw)':-2",
                "-f", "image2pipe", "-c:v", "png", "-");
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] data = p.getInputStream().readAllBytes();
        p.waitFor();
        return data;
    }

    static String num(double v) {
        return String.format(Locale.ROOT, "%.3f", Math.max(0, v));
    }

    static String tail(String text, int lines) {
        String[] all = text.strip().split("\\R");
        int from = Math.max(0, all.length - lines);
        return String.join("\n", List.of(all).subList(from, all.length));
    }

    /** Czyta strumień linia po linii w tle i zapamiętuje ostatnie linie (np. stderr ffmpeg). */
    static Thread drain(java.io.InputStream in, List<String> lastLines) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    synchronized (lastLines) {
                        lastLines.add(line);
                        if (lastLines.size() > 40) lastLines.remove(0);
                    }
                }
            } catch (IOException ignored) {
            }
        }, "ffmpeg-stderr");
        t.setDaemon(true);
        t.start();
        return t;
    }

    static List<String> newLog() {
        return new ArrayList<>();
    }
}
