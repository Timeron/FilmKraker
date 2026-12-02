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
        PRECISE("Dokładny (z rekompresją)"),
        FAST("Szybki (bez rekompresji, cięcie na klatkach kluczowych)");

        private final String label;

        Mode(String label) { this.label = label; }

        @Override
        public String toString() { return label; }
    }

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
        if (audio) args.addAll(List.of("-map", "[outa]", "-c:a", "aac", "-b:a", "192k"));
        args.addAll(List.of("-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p",
                "-movflags", "+faststart", "-f", "mp4", tmp.toString()));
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

    private void checkCancelled() {
        if (cancelled) throw new CancellationException("Anulowano");
    }
}
