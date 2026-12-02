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

    private static String locate() {
        Throwable bundledError = null;
        try {
            String path = Loader.load(org.bytedeco.ffmpeg.ffmpeg.class);
            if (path != null && Files.isRegularFile(Path.of(path))) return path;
        } catch (Throwable t) {
            bundledError = t;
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
