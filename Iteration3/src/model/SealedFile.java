package model;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Template Method pattern (NFR-21): a small properties file of the admin that is sealed against hand edits
 * (HMAC-SHA256 with a secret of the program, see {@link FileProtection#seal}). The admin's account file and the file
 * of the login waits are read and saved with the same steps; only what is inside them differs.
 * <p>The template methods are {@link #load()} and {@link #save(Object)}. They are {@code final}, so the order of the
 * steps, and with it the protection against hand edits, cannot be changed by a subclass:
 * <ol>
 *     <li>{@link #load()}: no file → {@link #whenMissing()}; a file of an older format → {@link #readOlderFormat};
 *         a seal that does not match → {@link #whenTampered()}; otherwise {@link #decode}. A file that cannot be read
 *         at all also counts as tampered.</li>
 *     <li>{@link #save(Object)}: {@link #encode} the value, seal the fields named by {@link #sealedFields()} in that
 *         order, and replace the file in one step with the {@link #comment()} on top.</li>
 * </ol>
 * Each subclass fills in only these steps.
 *
 * @param <T> what the file holds
 */
public abstract class SealedFile<T> {

    /** The property that holds the seal. */
    private static final String SEAL = "seal";

    private final Path file;
    private final String purpose;

    /**
     * @param file    where the file is kept
     * @param purpose the seal purpose: every kind of file gets its own seal key
     */
    protected SealedFile(Path file, String purpose) {
        this.file = file;
        this.purpose = purpose;
    }

    /**
     * Template method: reads the file and checks its seal.
     *
     * @return what the file holds, or what the subclass answers for a missing or tampered file
     */
    public final T load() {
        if (!Files.exists(file)) {
            return whenMissing();
        }
        Properties p;
        try {
            p = FileProtection.readProperties(file);
        } catch (RuntimeException e) {
            return whenTampered();
        }
        if (isOlderFormat(p)) {
            return readOlderFormat(p);
        }
        if (!FileProtection.sealMatches(p.getProperty(SEAL), purpose, sealedValues(p))) {
            return whenTampered();
        }
        try {
            return decode(p);
        } catch (RuntimeException e) {
            return whenTampered();
        }
    }

    /**
     * Template method: writes the value with its seal, replacing the file in one step.
     *
     * @param value what to keep
     */
    public final void save(T value) {
        Properties p = encode(value);
        p.setProperty(SEAL, FileProtection.seal(purpose, sealedValues(p)));
        FileProtection.writeProperties(file, p, comment());
    }

    /**
     * @return {@code true} if the file exists
     */
    public final boolean exists() {
        return Files.exists(file);
    }

    /**
     * The values that are sealed, in the order of {@link #sealedFields()}; a missing field counts as empty.
     */
    private String[] sealedValues(Properties p) {
        String[] names = sealedFields();
        String[] values = new String[names.length];
        for (int i = 0; i < names.length; i++) {
            values[i] = p.getProperty(names[i], "");
        }
        return values;
    }

    // ------------------------------------------------------------------ the steps a subclass fills in

    /**
     * @return the names of the fields the seal covers, in a fixed order
     */
    protected abstract String[] sealedFields();

    /**
     * Turns the fields of a file whose seal matched into the value.
     *
     * @param p the fields
     * @return the value
     * @throws RuntimeException if a field is not valid; the file then counts as tampered
     */
    protected abstract T decode(Properties p);

    /**
     * Turns the value into the fields to write (without the seal).
     *
     * @param value the value
     * @return its fields
     */
    protected abstract Properties encode(T value);

    /**
     * @return what {@link #load()} answers when there is no file yet
     */
    protected abstract T whenMissing();

    /**
     * @return what {@link #load()} answers when the file was changed outside the game
     */
    protected abstract T whenTampered();

    /**
     * @return the comment written at the top of the file
     */
    protected abstract String comment();

    /**
     * Hook: a file written by an older version of the game, before files were sealed. By default there is none.
     *
     * @param p the fields of the file
     * @return {@code true} if the file has the older format
     */
    protected boolean isOlderFormat(Properties p) {
        return false;
    }

    /**
     * Hook: reads a file of the older format. Only called when {@link #isOlderFormat} said so.
     *
     * @param p the fields of the file
     * @return the value
     */
    protected T readOlderFormat(Properties p) {
        return whenTampered();
    }
}
