package model;

import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * How the files of the data folder are protected, in one place:
 * <ul>
 *     <li><b>Seals against hand edits</b>: the account file and the login-wait file carry an HMAC-SHA256 seal made
 *         with a secret of the program, so a file edited or replaced by hand is refused (and a damaged wait file counts
 *         as the longest wait).</li>
 *     <li><b>Encrypted question bank</b> (NFR-34): AES-256-GCM with a fresh nonce for every save, which hides the
 *         questions and detects any change to the file. The random key is created on the first run and kept in its own
 *         file that only the current user may read (S-03, TD-16), so no key is written in the program code; the key is
 *         itself encrypted, so the data folder alone cannot reveal the answers.</li>
 *     <li><b>Encrypted game data</b>: the achievements, the history of the additional game modes and the master copy
 *         of the course's history file are encrypted with AES-256-GCM, each with a key of its own made from the
 *         program's secret. A file changed outside the game is never used; see {@link Repair}.</li>
 *     <li><b>Safe saving</b> (NFR-24): files are written to a temporary file first and then moved over the old one in
 *         one step, so a crash never leaves half a file.</li>
 * </ul>
 * The class only holds tools; {@link SealedFile} and {@link EncryptedQuestionFile} use them. The rules of the login
 * itself are in {@link Security}.
 */
public final class FileProtection {

    /** The cipher of the encrypted files: AES in GCM mode, which also detects changes. */
    static final String CIPHER = "AES/GCM/NoPadding";
    private static final int KEY_BITS = 256;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    /**
     * Only static tools.
     */
    private FileProtection() {
    }

    // ------------------------------------------------------------------ seals against hand-edited files

    /** Header of a question-bank key file whose key is itself encrypted. */
    private static final byte[] WRAPPED_KEY_HEADER = "PLK2".getBytes(StandardCharsets.US_ASCII);
    /** Text in front of a wrapped key in the key file. */
    private static final String WRAPPED_KEY_PREFIX = "PLK2:";
    /**
     * The program's own sealing secret. It is assembled at run time from several parts and is never written to a file,
     * so the data files alone are not enough to forge a seal or to read the question key.
     */
    private static final byte[] SEAL_SECRET = sealSecret();
    /** Source of the nonces of the encrypted game data. */
    private static final SecureRandom DATA_RANDOM = new SecureRandom();

    /**
     * @return the sealing secret, mixed from its parts
     */
    private static byte[] sealSecret() {
        long[] parts = {0x5A17C0DE9E3779B9L, 0xD1B54A32D192ED03L, 0x8CB92BA72F3D8DD7L, 0x6A09E667F3BCC909L,
                0x3C6EF372FE94F82BL, 0xA54FF53A5F1D36F1L};
        MessageDigest digest = newSha256();
        for (int i = 0; i < parts.length; i++) {
            long part = Long.rotateLeft(parts[i] ^ parts[parts.length - 1 - i], 7 * i + 3);
            for (int b = 0; b < Long.BYTES; b++) {
                digest.update((byte) (part >>> (8 * b)));
            }
        }
        digest.update(new byte[]{0x50, 0x4C, 0x75, 0x64, 0x6F, 0x2D, 0x73, 0x65, 0x61, 0x6C});
        return digest.digest();
    }

    /**
     * @param purpose what the key is for, so every file gets its own key
     * @return a 256-bit key derived from the program's sealing secret
     */
    static byte[] sealKey(String purpose) {
        return hmac(SEAL_SECRET, purpose.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Seals values against hand edits: a keyed hash (HMAC-SHA256) over all of them.
     *
     * @param purpose which file the values belong to
     * @param values  the values, in a fixed order
     * @return the seal, as Base64 text
     */
    public static String seal(String purpose, String... values) {
        return Base64.getEncoder().encodeToString(hmac(sealKey(purpose), joinForSeal(values)));
    }

    /**
     * Checks a seal made by {@link #seal}, in constant time.
     *
     * @param seal    the saved seal (may be {@code null})
     * @param purpose which file the values belong to
     * @param values  the values, in the same order as when sealing
     * @return {@code true} only if the values were not changed since they were sealed
     */
    public static boolean sealMatches(String seal, String purpose, String... values) {
        if (seal == null) {
            return false;
        }
        try {
            return MessageDigest.isEqual(Base64.getDecoder().decode(seal.strip()), hmac(sealKey(purpose),
                    joinForSeal(values)));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * @return the values with their lengths, so two different lists can never give the same bytes
     */
    private static byte[] joinForSeal(String... values) {
        StringBuilder text = new StringBuilder();
        for (String value : values) {
            String v = value == null ? "" : value;
            text.append(v.length()).append(':').append(v).append('\n');
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @return HMAC-SHA256 of the data
     */
    static byte[] hmac(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available in this Java runtime", e);
        }
    }

    /**
     * @return the SHA-256 digest of the data
     */
    static byte[] sha256(byte[] data) {
        return newSha256().digest(data);
    }

    /**
     * @return a new SHA-256 digest
     */
    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 is not available in this Java runtime", e);
        }
    }

    /**
     * @return the key that encrypts the question-bank key in its file
     */
    private static SecretKey keyWrappingKey() {
        return new SecretKeySpec(sealKey("questions-key"), "AES");
    }

    // ------------------------------------------------------------------ encrypted files (NFR-34)

    /**
     * Encrypts data with AES-256-GCM and a fresh random nonce.
     *
     * @param plain  the data
     * @param key    the AES key
     * @param header bytes that are not encrypted but protected against changes (written before the nonce)
     * @param random source of the nonce
     * @return {@code header}, the 12-byte nonce, then the encrypted data with its 16-byte authentication tag
     * @throws IOException if AES-GCM is not available in this Java runtime
     */
    public static byte[] encrypt(byte[] plain, SecretKey key, byte[] header, SecureRandom random) throws IOException {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(header);
            byte[] encrypted = cipher.doFinal(plain);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(header);
            out.write(nonce);
            out.write(encrypted);
            return out.toByteArray();
        } catch (GeneralSecurityException e) {
            throw new IOException("AES-GCM is not available in this Java runtime", e);
        }
    }

    /**
     * Decrypts data written by {@link #encrypt}.
     *
     * @param data   the file content
     * @param key    the AES key
     * @param header the expected header
     * @return the plain data, or empty if the header is wrong, the key does not fit or the data was changed
     */
    public static Optional<byte[]> decrypt(byte[] data, SecretKey key, byte[] header) {
        if (data.length < header.length + NONCE_BYTES + TAG_BITS / 8
                || !Arrays.equals(Arrays.copyOf(data, header.length), header)) {
            return Optional.empty();
        }
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            byte[] nonce = Arrays.copyOfRange(data, header.length, header.length + NONCE_BYTES);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(header);
            int start = header.length + NONCE_BYTES;
            return Optional.of(cipher.doFinal(data, start, data.length - start));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * @param header the expected header
     * @param data   a file's content
     * @return {@code true} if the content starts with the header and is long enough to hold a nonce and a tag
     */
    public static boolean hasHeader(byte[] data, byte[] header) {
        return data.length >= header.length + NONCE_BYTES + TAG_BITS / 8
                && Arrays.equals(Arrays.copyOf(data, header.length), header);
    }

    /**
     * Reads an AES key file (Base64 text).
     *
     * @param keyFile the key file
     * @return the key, or empty if the file is missing or does not hold a 256-bit key
     * @throws IOException if the file exists but cannot be read
     */
    public static Optional<SecretKey> readKey(Path keyFile) throws IOException {
        if (!Files.exists(keyFile)) {
            return Optional.empty();
        }
        String text = Files.readString(keyFile, StandardCharsets.US_ASCII).strip();
        try {
            if (text.startsWith(WRAPPED_KEY_PREFIX)) {
                // The key is itself encrypted with a key of the program, so the file alone cannot decrypt the bank.
                byte[] wrapped = Base64.getDecoder().decode(text.substring(WRAPPED_KEY_PREFIX.length()));
                Optional<byte[]> plain = decrypt(wrapped, keyWrappingKey(), WRAPPED_KEY_HEADER);
                return plain.filter(b -> b.length == KEY_BITS / 8).map(b -> new SecretKeySpec(b, "AES"));
            }
            // An older key file holds the raw key: it is read once and saved again in the encrypted form.
            byte[] bytes = Base64.getDecoder().decode(text);
            if (bytes.length != KEY_BITS / 8) {
                return Optional.empty();
            }
            SecretKey key = new SecretKeySpec(bytes, "AES");
            try {
                writeKey(keyFile, key, new SecureRandom());
            } catch (IOException ignored) {
                // A read-only folder: the old file keeps working.
            }
            return Optional.of(key);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Saves a key in its encrypted form; where the system allows it, only the current user may read the file.
     */
    private static void writeKey(Path keyFile, SecretKey key, SecureRandom random) throws IOException {
        byte[] wrapped = encrypt(key.getEncoded(), keyWrappingKey(), WRAPPED_KEY_HEADER, random);
        writeBytes(keyFile, (WRAPPED_KEY_PREFIX + Base64.getEncoder().encodeToString(wrapped))
                .getBytes(StandardCharsets.US_ASCII));
        try {
            Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows: the file stays in the user's own program folder.
        }
    }

    /**
     * Creates a new random 256-bit AES key and saves it; where the system allows it, only the current user may read
     * the file.
     *
     * @param keyFile where to keep the key
     * @param random  source of the key
     * @return the new key
     * @throws IOException if the key cannot be created or saved
     */
    public static SecretKey createKey(Path keyFile, SecureRandom random) throws IOException {
        try {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(KEY_BITS, random);
            SecretKey key = generator.generateKey();
            Files.createDirectories(keyFile.toAbsolutePath().getParent());
            writeKey(keyFile, key, random);
            return key;
        } catch (GeneralSecurityException e) {
            throw new IOException("AES is not available in this Java runtime", e);
        }
    }

    // ------------------------------------------------------------------ safe files (NFR-24)

    /**
     * Reads a UTF-8 properties file; a read error is reported, never ignored.
     *
     * @param file the file
     * @return its values
     * @throws UncheckedIOException if the file cannot be read
     */
    public static Properties readProperties(Path file) {
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file.getFileName(), e);
        }
        return p;
    }

    /**
     * Writes a properties file safely: first to a temporary file, then moved over the old one in one step.
     *
     * @param file    the file
     * @param p       the values
     * @param comment the first line of the file
     * @throws UncheckedIOException if the file cannot be written
     */
    public static void writeProperties(Path file, Properties p, String comment) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path temp = Files.createTempFile(file.toAbsolutePath().getParent(), file.getFileName().toString(), ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                p.store(writer, comment);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save " + file.getFileName(), e);
        }
    }

    // ------------------------------------------------------------------ encrypted game data

    /**
     * What the game did with a protected file of the data folder that had been changed outside the game.
     */
    public enum Repair {
        /** Nothing: the file was as the game left it. */
        NONE,
        /** The readable file was put back from the game's own encrypted copy. */
        PUT_BACK,
        /** The changed file was kept aside as a {@code .damaged} file, and a new one was started. */
        STARTED_AGAIN
    }

    /**
     * Reads a text file written by {@link #writeEncryptedText}.
     *
     * @param file    the file
     * @param purpose the name its key is made from
     * @param header  the expected header of the file
     * @return the text, or empty if the file is not this game's or was changed outside the game
     * @throws IOException if the file cannot be read
     */
    public static Optional<String> readEncryptedText(Path file, String purpose, byte[] header) throws IOException {
        return decrypt(Files.readAllBytes(file), dataKey(purpose), header)
                .map(plain -> new String(plain, StandardCharsets.UTF_8));
    }

    /**
     * Saves a text encrypted with AES-256-GCM, replacing the file in one step.
     *
     * @param file    the file
     * @param text    the text
     * @param purpose the name its key is made from
     * @param header  the header of the file
     * @throws IOException if the file cannot be written
     */
    public static void writeEncryptedText(Path file, String text, String purpose, byte[] header) throws IOException {
        writeBytes(file, encrypt(text.getBytes(StandardCharsets.UTF_8), dataKey(purpose), header, DATA_RANDOM));
    }

    /**
     * Keeps a file that was changed outside the game aside, next to it, with {@code .damaged} added to its name.
     *
     * @param file the file
     * @throws IOException if it cannot be moved
     */
    public static void keepAside(Path file) throws IOException {
        Files.move(file, file.resolveSibling(file.getFileName() + ".damaged"), StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * @return the AES key of one kind of game data, made from the program's own secret
     */
    private static SecretKey dataKey(String purpose) {
        return new SecretKeySpec(sealKey(purpose), "AES");
    }

    /**
     * Writes bytes safely: first to a temporary file, then moved over the old one in one step.
     *
     * @param file the file
     * @param data the content
     * @throws IOException if the file cannot be written
     */
    public static void writeBytes(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temp, data);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
