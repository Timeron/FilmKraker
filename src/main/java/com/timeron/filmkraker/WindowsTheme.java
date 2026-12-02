package com.timeron.filmkraker;

import javafx.stage.Stage;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Ciemny pasek tytułu okna w Windows 10/11 (DwmSetWindowAttribute). Na innych systemach nic nie robi.
 */
final class WindowsTheme {

    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    private static final int DWMWA_CAPTION_COLOR = 35;      // Windows 11
    private static final int DWMWA_BORDER_COLOR = 34;       // Windows 11

    private static MethodHandle findWindow;
    private static MethodHandle setAttribute;
    private static boolean unavailable;

    private WindowsTheme() {}

    /** Wywołać po {@code stage.show()}. {@code rgb} to kolor paska, np. 0x15181E. */
    static void darkTitleBar(Stage stage, int rgb) {
        if (unavailable || !System.getProperty("os.name", "").startsWith("Windows")) return;
        String title = stage.getTitle();
        try {
            init();
            // okno znajdujemy po chwilowo unikalnym tytule
            String marker = "FilmKraker-" + UUID.randomUUID();
            stage.setTitle(marker);
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment name = arena.allocateFrom(marker, StandardCharsets.UTF_16LE);
                MemorySegment hwnd = (MemorySegment) findWindow.invokeExact(MemorySegment.NULL, name);
                if (hwnd.address() == 0) return;
                set(arena, hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, 1);
                int bgr = ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF);
                set(arena, hwnd, DWMWA_CAPTION_COLOR, bgr);
                set(arena, hwnd, DWMWA_BORDER_COLOR, bgr);
            }
        } catch (Throwable t) {
            unavailable = true;
        } finally {
            stage.setTitle(title);
        }
    }

    private static void set(Arena arena, MemorySegment hwnd, int attr, int value) throws Throwable {
        MemorySegment v = arena.allocateFrom(JAVA_INT, value);
        int ignored = (int) setAttribute.invokeExact(hwnd, attr, v, 4);
    }

    private static synchronized void init() {
        if (findWindow != null) return;
        Linker linker = Linker.nativeLinker();
        SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
        SymbolLookup dwm = SymbolLookup.libraryLookup("dwmapi", Arena.global());
        findWindow = linker.downcallHandle(user32.find("FindWindowW").orElseThrow(),
                FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS));
        setAttribute = linker.downcallHandle(dwm.find("DwmSetWindowAttribute").orElseThrow(),
                FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));
    }
}
