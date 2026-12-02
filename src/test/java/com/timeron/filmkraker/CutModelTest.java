package com.timeron.filmkraker;

import com.timeron.filmkraker.CutModel.Range;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CutModelTest {

    @Test
    void noCutsKeepsTrimRange() {
        assertEquals(List.of(new Range(2, 8)), CutModel.computeKeep(2, 8, List.of()));
    }

    @Test
    void middleCutSplitsRange() {
        assertEquals(List.of(new Range(0, 3), new Range(5, 10)),
                CutModel.computeKeep(0, 10, List.of(new Range(3, 5))));
    }

    @Test
    void overlappingAndOutsideCutsAreMerged() {
        List<Range> keep = CutModel.computeKeep(2, 10, List.of(
                new Range(6, 8), new Range(0, 3), new Range(7, 9), new Range(12, 14)));
        assertEquals(List.of(new Range(3, 6), new Range(9, 10)), keep);
    }

    @Test
    void cutCoveringEverythingLeavesNothing() {
        assertTrue(CutModel.computeKeep(1, 5, List.of(new Range(0, 6))).isEmpty());
    }

    @Test
    void formatsTime() {
        assertEquals("01:05.250", CutModel.fmt(65.25));
        assertEquals("1:00:00.000", CutModel.fmt(3600));
    }
}
