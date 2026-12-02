package com.timeron.filmkraker;

import com.timeron.filmkraker.CutModel.Range;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.DoubleConsumer;
import java.util.stream.Stream;

/**
 * Generuje przycięty plik przy pomocy ffmpeg. Wynik powstaje najpierw jako plik tymczasowy
 * i jest przenoszony pod docelową nazwę dopiero po pomyślnej weryfikacji.
 */
public final class Exporter {

    public enum Mode {
        FAST("Szybki (bez rekompresji, cięcie na klatkach kluczowych)"),
        PRECISE("Dokładny (z rekompresją)");

        private final String label;

        Mode(String label) { this.label = label; }

        @Override
        public String toString() { return label; }
    }

    /** Ustawienia kodowania trybu Dokładnego (wspólne dla zapisu i szacowania rozmiaru). */
    private static final List<String> VIDEO_ENCODE = List.of(
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p");
    private static final List<String> AUDIO_ENCODE = List.of("-c:a", "aac", "-b:a", "192k");

    private volatile boolean cancelled;
    private volatile Process current;

    public void cancel() {
        cancelled = true;
        Process p = current;
        if (p != null) p.destroyForcibly();
    }

    public void run(Path in, Path out, List<Range> keep, Mode mode, DoubleConsumer progress) throws Exception {
        if (keep.isEmpty()) throw new IllegalArgumentException("Po przycięciu nic nie zostaje.");
        Ffmpeg.MediaInfo info = Ffmpeg.probe(in);
        double expected = keep.stream().mapToDouble(Range::length).sum();
        Path tmp = out.resolveSibling(out.getFileName() + ".part");
        try {
            if (mode == Mode.PRECISE) {
                precise(in, tmp, keep, info.hasAudio(), expected, progress);
            } else {
                fast(in, tmp, keep, expected, progress);
            }
            checkCancelled();
            verify(tmp, info, expected, mode);
            try {
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
            }
            progress.accept(1);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void precise(Path in, Path tmp, List<Range> keep, boolean audio, double expected,
                         DoubleConsumer progress) throws Exception {
        int n = keep.size();
        StringBuilder f = new StringBuilder();
        f.append("[0:v]split=").append(n);
        for (int i = 0; i < n; i++) f.append("[vs").append(i).append(']');
        f.append(';');
        if (audio) {
            f.append("[0:a]asplit=").append(n);
            for (int i = 0; i < n; i++) f.append("[as").append(i).append(']');
            f.append(';');
        }
        for (int i = 0; i < n; i++) {
            Range r = keep.get(i);
            String s = Ffmpeg.num(r.start()), e = Ffmpeg.num(r.end());
            f.append("[vs").append(i).append("]trim=start=").append(s).append(":end=").append(e)
                    .append(",setpts=PTS-STARTPTS[v").append(i).append("];");
            if (audio) {
                f.append("[as").append(i).append("]atrim=start=").append(s).append(":end=").append(e)
                        .append(",asetpts=PTS-STARTPTS[a").append(i).append("];");
            }
        }
        for (int i = 0; i < n; i++) {
            f.append("[v").append(i).append(']');
            if (audio) f.append("[a").append(i).append(']');
        }
        f.append("concat=n=").append(n).append(":v=1:a=").append(audio ? 1 : 0).append("[outv]");
        if (audio) f.append("[outa]");

        List<String> args = new ArrayList<>(List.of("-i", in.toString(),
                "-filter_complex", f.toString(), "-map", "[outv]"));
        if (audio) {
            args.addAll(List.of("-map", "[outa]"));
            args.addAll(AUDIO_ENCODE);
        }
        args.addAll(VIDEO_ENCODE);
        args.addAll(List.of("-movflags", "+faststart", "-f", "mp4", tmp.toString()));
        ffmpeg(args, expected, progress);
    }

    private void fast(Path in, Path tmp, List<Range> keep, double expected, DoubleConsumer progress) throws Exception {
        if (keep.size() == 1) {
            Range r = keep.get(0);
            ffmpeg(copyArgs(in, r, tmp), expected, progress);
            return;
        }
        Path dir = Files.createTempDirectory("filmkraker");
        try {
            StringBuilder list = new StringBuilder();
            double done = 0;
            for (int i = 0; i < keep.size(); i++) {
                Range r = keep.get(i);
                Path part = dir.resolve("part" + i + ".mp4");
                double base = done;
                ffmpeg(copyArgs(in, r, part), r.length(),
                        p -> progress.accept(0.9 * (base + p * r.length()) / expected));
                done += r.length();
                list.append("file '").append(part.toString().replace('\\', '/').replace("'", "'\\''")).append("'\n");
            }
            Path listFile = dir.resolve("list.txt");
            Files.writeString(listFile, list, StandardCharsets.UTF_8);
            ffmpeg(List.of("-f", "concat", "-safe", "0", "-i", listFile.toString(),
                    "-map", "0", "-c", "copy", "-movflags", "+faststart", "-f", "mp4", tmp.toString()),
                    expected, p -> progress.accept(0.9 + 0.1 * p));
        } finally {
            try (Stream<Path> files = Files.walk(dir)) {
                files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static List<String> copyArgs(Path in, Range r, Path out) {
        return List.of("-ss", Ffmpeg.num(r.start()), "-i", in.toString(), "-t", Ffmpeg.num(r.length()),
                "-map", "0:v?", "-map", "0:a?", "-c", "copy", "-avoid_negative_ts", "make_zero",
                "-movflags", "+faststart", "-f", "mp4", out.toString());
    }

    private void ffmpeg(List<String> args, double expected, DoubleConsumer progress) throws Exception {
        checkCancelled();
        List<String> cmd = new ArrayList<>(List.of(Ffmpeg.exe(), "-hide_banner", "-nostdin", "-y",
                "-progress", "pipe:1", "-nostats"));
        cmd.addAll(args);
        Process p = new ProcessBuilder(cmd).start();
        current = p;
        List<String> log = Ffmpeg.newLog();
        Thread errReader = Ffmpeg.drain(p.getErrorStream(), log);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("out_time_us=") || line.startsWith("out_time_ms=")) {
                    try {
                        double sec = Long.parseLong(line.substring(line.indexOf('=') + 1).trim()) / 1e6;
                        if (expected > 0) progress.accept(Math.min(1, Math.max(0, sec / expected)));
                    } catch (NumberFormatException ignored) {
                        // "N/A" na początku kodowania
                    }
                }
            }
        }
        int code = p.waitFor();
        errReader.join(2000);
        current = null;
        checkCancelled();
        if (code != 0) {
            String details;
            synchronized (log) {
                details = String.join("\n", log.subList(Math.max(0, log.size() - 8), log.size()));
            }
            throw new IOException("FFmpeg zakończył się błędem (kod " + code + "):\n" + details);
        }
    }

    private static void verify(Path file, Ffmpeg.MediaInfo source, double expected, Mode mode) throws Exception {
        if (!Files.isRegularFile(file) || Files.size(file) == 0) {
            throw new IOException("Plik wynikowy nie powstał lub jest pusty.");
        }
        Ffmpeg.MediaInfo out = Ffmpeg.probe(file);
        if (source.hasVideo() && !out.hasVideo()) {
            throw new IOException("Plik wynikowy nie zawiera obrazu.");
        }
        if (out.duration() <= 0) {
            throw new IOException("Plik wynikowy ma zerową długość.");
        }
        if (mode == Mode.PRECISE && Math.abs(out.duration() - expected) > Math.max(1.0, expected * 0.05)) {
            throw new IOException(String.format("Nieoczekiwana długość pliku wynikowego: %s zamiast %s.",
                    CutModel.fmt(out.duration()), CutModel.fmt(expected)));
        }
    }

    /**
     * Szacuje, ile bajtów na sekundę filmu da zapis w trybie Dokładnym: koduje kilka krótkich
     * próbek z różnych miejsc filmu z tymi samymi ustawieniami co zapis i mierzy ich rozmiar.
     * Wynik jest przybliżony (zwykle lekko zawyżony, bo każda próbka zaczyna się od pełnej klatki).
     */
    public static double estimatePreciseBytesPerSecond(Path in) throws Exception {
        Ffmpeg.MediaInfo info = Ffmpeg.probe(in);
        double d = info.duration();
        double sampleLen = Math.min(3.0, d);
        double[] positions = d <= 3 * sampleLen + 1 ? new double[]{0} : new double[]{d * 0.2, d * 0.5, d * 0.8};
        Path tmp = Files.createTempFile("filmkraker-sample", ".mp4");
        try {
            long bytes = 0;
            double seconds = 0;
            for (double pos : positions) {
                double len = Math.min(sampleLen, d - pos);
                if (len <= 0.1) continue;
                List<String> cmd = new ArrayList<>(List.of(Ffmpeg.exe(), "-hide_banner", "-nostdin", "-y",
                        "-loglevel", "error", "-ss", Ffmpeg.num(pos), "-i", in.toString(), "-t", Ffmpeg.num(len),
                        "-map", "0:v:0"));
                if (info.hasAudio()) {
                    cmd.addAll(List.of("-map", "0:a:0"));
                    cmd.addAll(AUDIO_ENCODE);
                }
                cmd.addAll(VIDEO_ENCODE);
                cmd.addAll(List.of("-f", "mp4", tmp.toString()));
                Process p = new ProcessBuilder(cmd)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
                if (p.waitFor() != 0) throw new IOException("FFmpeg nie zakodował próbki.");
                bytes += Files.size(tmp);
                seconds += len;
            }
            if (seconds <= 0) throw new IOException("Film jest za krótki, żeby oszacować rozmiar.");
            return bytes / seconds;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void checkCancelled() {
        if (cancelled) throw new CancellationException("Anulowano");
    }
}
