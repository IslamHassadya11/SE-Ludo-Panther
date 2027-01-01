package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the admin activity log (security audit): entries come back newest first with their values, the file can be
 * neither read nor changed outside the game, a changed file is noticed and kept aside, and the log keeps a limited
 * number of entries.
 */
class ActivityLogTest {

    @TempDir
    Path dir;

    private ActivityLog log() {
        return new ActivityLog(dir, Clock.fixed(Instant.parse("2026-12-14T09:30:00Z"), ZoneOffset.UTC));
    }

    /**
     * What is recorded comes back, newest first, with its time and values; a new log object reads the same file.
     */
    @Test
    void entriesComeBackNewestFirst() {
        ActivityLog log = log();
        assertTrue(log.entries().isEmpty());
        assertTrue(log.record(ActivityLog.Kind.LOGIN));
        assertTrue(log.record(ActivityLog.Kind.QUESTION_ADDED, 82, "What is a unit test?"));
        List<ActivityLog.Entry> entries = log().entries();
        assertEquals(2, entries.size());
        assertEquals(ActivityLog.Kind.QUESTION_ADDED, entries.get(0).kind());
        assertEquals(List.of("82", "What is a unit test?"), entries.get(0).values());
        assertEquals(ActivityLog.Kind.LOGIN, entries.get(1).kind());
        assertEquals(Instant.parse("2026-12-14T09:30:00Z"), entries.get(1).time());
        assertEquals("", entries.get(1).value(0));
    }

    /**
     * The file is encrypted: neither the kinds of entries nor their values can be read in it.
     */
    @Test
    void theFileCannotBeRead() throws IOException {
        ActivityLog log = log();
        log.record(ActivityLog.Kind.QUESTION_DELETED, 7, "Which pattern adds responsibilities?");
        String raw = new String(Files.readAllBytes(dir.resolve(ActivityLog.FILE)), StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("QUESTION_DELETED"));
        assertFalse(raw.contains("pattern"));
    }

    /**
     * A file that was changed outside the game is kept aside, and a new log starts by saying so; nothing that was
     * changed is shown.
     */
    @Test
    void aChangedFileIsNoticed() throws IOException {
        ActivityLog log = log();
        log.record(ActivityLog.Kind.LOGIN_FAILED, 1);
        Path file = dir.resolve(ActivityLog.FILE);
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 3] ^= 0x20;
        Files.write(file, bytes);
        List<ActivityLog.Entry> entries = log.entries();
        assertEquals(1, entries.size());
        assertEquals(ActivityLog.Kind.LOG_DAMAGED, entries.get(0).kind());
        assertTrue(Files.exists(dir.resolve(ActivityLog.FILE + ".damaged")), "the changed file is kept");
        log.record(ActivityLog.Kind.LOGIN);
        assertEquals(List.of(ActivityLog.Kind.LOGIN, ActivityLog.Kind.LOG_DAMAGED),
                log.entries().stream().map(ActivityLog.Entry::kind).toList());
    }

    /**
     * Only the newest entries are kept, and long values are cut so the log stays small.
     */
    @Test
    void theLogStaysSmall() {
        ActivityLog log = log();
        for (int i = 0; i < ActivityLog.MAX_ENTRIES + 5; i++) {
            log.record(ActivityLog.Kind.QUESTION_EDITED, i, "x");
        }
        List<ActivityLog.Entry> entries = log.entries();
        assertEquals(ActivityLog.MAX_ENTRIES, entries.size());
        assertEquals(String.valueOf(ActivityLog.MAX_ENTRIES + 4), entries.get(0).value(0));
        log.record(ActivityLog.Kind.QUESTION_ADDED, 1, "a\tvery\nlong text ".repeat(40));
        String kept = log.entries().get(0).value(1);
        assertTrue(kept.length() <= 120, kept.length() + " characters");
        assertFalse(kept.contains("\n") || kept.contains("\t"));
    }
}
