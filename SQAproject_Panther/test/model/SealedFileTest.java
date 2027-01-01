package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Template Method pattern (NFR-21) of the admin's sealed files: the steps of loading and saving are fixed
 * in {@link SealedFile}; a subclass only fills them in. A small test subclass records which steps were called.
 */
class SealedFileTest {

    @TempDir
    Path dir;

    /**
     * A sealed file that keeps one number and records which of its steps ran.
     */
    private static final class NumberFile extends SealedFile<Integer> {

        final List<String> steps = new ArrayList<>();

        NumberFile(Path file) {
            super(file, "test-number");
        }

        @Override
        protected String[] sealedFields() {
            return new String[]{"number"};
        }

        @Override
        protected Integer decode(Properties p) {
            steps.add("decode");
            return Integer.parseInt(p.getProperty("number"));
        }

        @Override
        protected Properties encode(Integer value) {
            steps.add("encode");
            Properties p = new Properties();
            p.setProperty("number", value.toString());
            return p;
        }

        @Override
        protected Integer whenMissing() {
            steps.add("missing");
            return -1;
        }

        @Override
        protected Integer whenTampered() {
            steps.add("tampered");
            return -2;
        }

        @Override
        protected String comment() {
            return "Test file";
        }

        @Override
        protected boolean isOlderFormat(Properties p) {
            return p.getProperty("oldNumber") != null;
        }

        @Override
        protected Integer readOlderFormat(Properties p) {
            steps.add("older");
            return Integer.parseInt(p.getProperty("oldNumber")) * 10;
        }
    }

    /**
     * No file: the subclass says what that means.
     */
    @Test
    void missingFile() {
        NumberFile file = new NumberFile(dir.resolve("n.properties"));
        assertFalse(file.exists());
        assertEquals(-1, (int) file.load());
        assertEquals(List.of("missing"), file.steps);
    }

    /**
     * What was saved is read back, after the seal was checked.
     */
    @Test
    void savedValueIsReadBack() {
        NumberFile file = new NumberFile(dir.resolve("n.properties"));
        file.save(42);
        assertTrue(file.exists());
        assertEquals(42, (int) file.load());
        assertEquals(List.of("encode", "decode"), file.steps);
    }

    /**
     * A value changed by hand breaks the seal: the subclass is told the file was tampered with, and decode never runs.
     */
    @Test
    void changedValueBreaksTheSeal() throws IOException {
        Path path = dir.resolve("n.properties");
        NumberFile file = new NumberFile(path);
        file.save(42);
        String text = Files.readString(path, StandardCharsets.UTF_8).replace("number=42", "number=43");
        Files.writeString(path, text, StandardCharsets.UTF_8);
        file.steps.clear();
        assertEquals(-2, (int) file.load());
        assertEquals(List.of("tampered"), file.steps);
    }

    /**
     * A removed seal, and a seal copied from another kind of file, are refused too.
     */
    @Test
    void missingOrForeignSealIsRefused() throws IOException {
        Path path = dir.resolve("n.properties");
        Files.writeString(path, "number=7\n", StandardCharsets.UTF_8);
        assertEquals(-2, (int) new NumberFile(path).load());
        Files.writeString(path, "number=7\nseal=" + FileProtection.seal("admin-throttle", "7") + "\n",
                StandardCharsets.UTF_8);
        assertEquals(-2, (int) new NumberFile(path).load());
    }

    /**
     * A sealed value that cannot be decoded counts as tampered.
     */
    @Test
    void undecodableValueCountsAsTampered() throws IOException {
        Path path = dir.resolve("n.properties");
        Files.writeString(path, "number=seven\nseal=" + FileProtection.seal("test-number", "seven") + "\n",
                StandardCharsets.UTF_8);
        NumberFile file = new NumberFile(path);
        assertEquals(-2, (int) file.load());
        assertEquals(List.of("decode", "tampered"), file.steps);
    }

    /**
     * The hook for older files is asked before the seal is checked.
     */
    @Test
    void olderFormatUsesTheHook() throws IOException {
        Path path = dir.resolve("n.properties");
        Files.writeString(path, "oldNumber=5\n", StandardCharsets.UTF_8);
        NumberFile file = new NumberFile(path);
        assertEquals(50, (int) file.load());
        assertEquals(List.of("older"), file.steps);
    }

    /**
     * The real admin files use the template: a tampered wait file means the longest wait, a deleted one too.
     */
    @Test
    void adminWaitFileUsesTheTemplate() throws IOException {
        Admin admin = new Admin(dir, 1, new java.security.SecureRandom(), java.time.Clock.systemUTC());
        assertTrue(admin.ensureDefaultAccount());
        Path waits = dir.resolve("admin-throttle.properties");
        String text = Files.readString(waits, StandardCharsets.UTF_8).replace("failedAttempts=0", "failedAttempts=1");
        Files.writeString(waits, text, StandardCharsets.UTF_8);
        Admin.LoginResult locked = admin.login("admin", "anything".toCharArray());
        assertEquals(Admin.LoginResult.Status.LOCKED, locked.status());
        assertEquals(Security.LoginThrottle.MAX_DELAY_SECONDS, locked.waitSeconds());
    }
}
