package model;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Optional;

/**
 * The login of the player profile the admin plays with, kept on this computer so the admin does not log in twice.
 * The file is encrypted with AES-256-GCM, and its key is made from the password of the admin with PBKDF2 and a random
 * salt. The key is never saved, so nobody can read the file without the password of the admin; while the admin is
 * logged out, the login is not in memory either.
 */
public final class AdminPlayer {

    /**
     * A login of a player.
     *
     * @param name     the name of the player
     * @param password the password of the player
     */
    public record Login(String name, String password) {

        /** Never shows the password, e.g. in an error message. */
        @Override
        public String toString() {
            return "Login of a player";
        }
    }

    private static final String FILE = "admin-player.dat";
    private static final byte[] HEADER = "PLAP1".getBytes(StandardCharsets.US_ASCII);
    private static final int SALT_BYTES = 16;

    private final Path file;
    private final int iterations;
    private final SecureRandom random;
    /** The header of the file with the salt of the key, or {@code null} while the admin is logged out. */
    private byte[] start;
    private SecretKey key;
    private volatile Login login;

    /**
     * @param directory the data folder
     */
    public AdminPlayer(Path directory) {
        this(directory, Security.HASH_ITERATIONS, new SecureRandom());
    }

    /**
     * @param directory  the data folder
     * @param iterations hashing rounds for the key (tests use fewer to run fast)
     * @param random     source of salts and nonces
     */
    AdminPlayer(Path directory, int iterations, SecureRandom random) {
        this.file = directory.resolve(FILE);
        this.iterations = iterations;
        this.random = random;
    }

    /**
     * The admin logged in: the saved login is read. A file that is missing, damaged or made with another password
     * counts as no login. Slow on purpose, so it is not called on the screen thread.
     *
     * @param adminPassword the password of the admin; not changed
     */
    public synchronized void unlock(char[] adminPassword) {
        lock();
        byte[] data = null;
        try {
            if (Files.exists(file)) {
                data = Files.readAllBytes(file);
            }
        } catch (IOException e) {
            // Without the file the admin simply has no saved profile.
        }
        int length = HEADER.length + SALT_BYTES;
        if (data == null || !FileProtection.hasHeader(data, HEADER) || data.length <= length) {
            makeKey(adminPassword);
            return;
        }
        start = Arrays.copyOf(data, length);
        key = keyOf(adminPassword);
        Optional<byte[]> plain = FileProtection.decrypt(data, key, start);
        if (plain.isEmpty()) {
            return;
        }
        String[] parts = new String(plain.get(), StandardCharsets.UTF_8).split("\n", 2);
        if (parts.length == 2) {
            login = new Login(parts[0], parts[1]);
        }
    }

    /**
     * The admin has another password now: the saved login is encrypted with it.
     *
     * @param adminPassword the new password of the admin; not changed
     * @throws IOException if the file cannot be written
     */
    public synchronized void changeKey(char[] adminPassword) throws IOException {
        if (key == null) {
            return;
        }
        makeKey(adminPassword);
        if (login != null) {
            save();
        }
    }

    /**
     * Keeps the login of the player profile of the admin.
     *
     * @param kept the login
     * @throws IOException if the file cannot be written; the login is still known until the admin logs out
     */
    public synchronized void remember(Login kept) throws IOException {
        if (key == null) {
            return;
        }
        login = kept;
        save();
    }

    /**
     * The admin logged out: the key and the login are forgotten here; the encrypted file stays.
     */
    public synchronized void lock() {
        start = null;
        key = null;
        login = null;
    }

    /**
     * @return the login of the player profile, or empty if there is none or the admin is logged out
     */
    public Optional<Login> login() {
        return Optional.ofNullable(login);
    }

    /**
     * @return a new password nobody has to type, with 192 random bits
     */
    public String newPassword() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * @return a name for a new player profile, e.g. Admin48213; it does not tell the username of the admin
     */
    public String newName() {
        return "Admin" + (10_000 + random.nextInt(90_000));
    }

    private void makeKey(char[] adminPassword) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        start = Arrays.copyOf(HEADER, HEADER.length + SALT_BYTES);
        System.arraycopy(salt, 0, start, HEADER.length, SALT_BYTES);
        key = keyOf(adminPassword);
    }

    private SecretKey keyOf(char[] adminPassword) {
        byte[] salt = Arrays.copyOfRange(start, HEADER.length, start.length);
        return new SecretKeySpec(Security.deriveHash(adminPassword, salt, iterations), "AES");
    }

    private void save() throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        FileProtection.writeBytes(file, FileProtection.encrypt(
                (login.name() + "\n" + login.password()).getBytes(StandardCharsets.UTF_8), key, start, random));
    }
}
