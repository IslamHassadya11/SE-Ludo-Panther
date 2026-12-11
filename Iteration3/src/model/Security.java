package model;

import javax.crypto.*;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * The rules of the admin's login in one place, so they can be checked and changed in one file:
 * <ul>
 *     <li><b>Password policy</b> (NFR-31, FR-61, FR-62): 15 to 128 characters, not only spaces, typed twice when it is
 *         set; usernames have 3 to 32 letters, digits, dots, underscores or dashes.</li>
 *     <li><b>Password hashing</b> (NFR-31): only a salted PBKDF2-HMAC-SHA256 hash is saved, with a random 16-byte salt
 *         and 600,000 rounds (the OWASP recommendation). Passwords are compared in constant time and the password
 *         characters are wiped from memory after use.</li>
 *     <li><b>Generic failure message</b> (NFR-32): a failed login never says whether the username or the password was
 *         wrong.</li>
 *     <li><b>Growing wait after failed logins</b> (NFR-33): 1, 2, 4, 8, … seconds, at most 60; it is saved, so restarting
 *         the program does not reset it.</li>
 *     <li><b>No readable username</b>: the admin username is never saved (it is mixed into the password hash).</li>
 * </ul>
 * The class only holds rules and tools; {@link Admin} uses them. How the saved files themselves are protected (seals,
 * encryption, safe saving) is in {@link FileProtection}.
 */
public final class Security {

    /** Minimum password length (NFR-31). */
    public static final int PASSWORD_MIN = 15;
    /** Maximum password length, to keep hashing time bounded. */
    public static final int PASSWORD_MAX = 128;
    /** Shortest allowed username. */
    public static final int USERNAME_MIN = 3;
    /** Longest allowed username. */
    public static final int USERNAME_MAX = 32;
    /** Hashing rounds for new passwords (OWASP recommendation for PBKDF2-HMAC-SHA256). */
    public static final int HASH_ITERATIONS = 600_000;

    private static final String HASH_ALGORITHM = "PBKDF2WithHmacSHA256";
    /** Rounds of the start-up warm-up: enough for the Java runtime to compile the hashing loop. */
    private static final int WARM_UP_ITERATIONS = 200_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;

    /**
     * Only static rules and tools.
     */
    private Security() {
    }

    // ------------------------------------------------------------------ policy (NFR-31)

    /**
     * Checks a new password against the policy.
     *
     * @param password     the new password
     * @param confirmation the same password typed again
     * @return problems; empty if the password is acceptable
     */
    public static List<Problem> passwordProblems(char[] password, char[] confirmation) {
        List<Problem> problems = new ArrayList<>();
        if (password == null || password.length < PASSWORD_MIN) {
            problems.add(Problem.PASSWORD_TOO_SHORT);
        } else if (password.length > PASSWORD_MAX) {
            problems.add(Problem.PASSWORD_TOO_LONG);
        } else if (isBlank(password)) {
            problems.add(Problem.PASSWORD_BLANK);
        }
        if (password != null && !Arrays.equals(password, confirmation)) {
            problems.add(Problem.PASSWORDS_DIFFERENT);
        }
        return problems;
    }

    /**
     * Checks a username against the policy.
     *
     * @param username proposed admin username
     * @return problems; empty if acceptable
     */
    public static List<Problem> usernameProblems(String username) {
        List<Problem> problems = new ArrayList<>();
        String name = username == null ? "" : username.strip();
        if (name.length() < USERNAME_MIN || name.length() > USERNAME_MAX) {
            problems.add(Problem.USERNAME_LENGTH);
        } else if (!name.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '-')) {
            problems.add(Problem.USERNAME_CHARACTERS);
        }
        return problems;
    }

    /**
     * @return {@code true} if the characters are only white space; no {@link String} copy of the password is made
     */
    private static boolean isBlank(char[] password) {
        for (char c : password) {
            if (!Character.isWhitespace(c)) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ password hashing (NFR-31)

    /**
     * Makes a new salted hash of a password.
     *
     * @param password   the plain password (not changed)
     * @param iterations hashing rounds
     * @param random     source of the salt
     * @return the hash to save
     */
    public static PasswordHash hash(char[] password, int iterations, SecureRandom random) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return new PasswordHash(salt, deriveHash(password, salt, iterations), iterations);
    }

    /**
     * Checks a password against a saved hash, in constant time with respect to the hash.
     *
     * @param password candidate password (not changed)
     * @param stored   saved hash (uses its own salt and number of rounds)
     * @return {@code true} if the password matches
     */
    public static boolean matches(char[] password, PasswordHash stored) {
        byte[] candidate = deriveHash(password == null ? new char[0] : password, stored.salt(), stored.iterations());
        try {
            return MessageDigest.isEqual(candidate, stored.hash());
        } finally {
            Arrays.fill(candidate, (byte) 0);
        }
    }

    /**
     * Makes a new salted hash of the username and the password together: the username is mixed into the salt, so the
     * saved hash proves both and the username itself never has to be saved (anti-tampering, NFR-31).
     *
     * @param username   the username (surrounding spaces are ignored)
     * @param password   the plain password (not changed)
     * @param iterations hashing rounds
     * @param random     source of the salt
     * @return the hash to save
     */
    public static PasswordHash hashLogin(String username, char[] password, int iterations, SecureRandom random) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return new PasswordHash(salt, deriveHash(password, loginSalt(salt, username), iterations), iterations);
    }

    /**
     * Checks a username and a password together against a hash made by {@link #hashLogin}, in constant time.
     *
     * @param username candidate username
     * @param password candidate password (not changed)
     * @param stored   saved hash
     * @return {@code true} only if both the username and the password are right
     */
    public static boolean loginMatches(String username, char[] password, PasswordHash stored) {
        byte[] candidate = deriveHash(password == null ? new char[0] : password, loginSalt(stored.salt(), username),
                stored.iterations());
        try {
            return MessageDigest.isEqual(candidate, stored.hash());
        } finally {
            Arrays.fill(candidate, (byte) 0);
        }
    }

    /**
     * @return the random salt followed by a digest of the username
     */
    private static byte[] loginSalt(byte[] salt, String username) {
        byte[] user = FileProtection.sha256(("panther-ludo-admin:" + normalizeUsername(username)).getBytes
                (StandardCharsets.UTF_8));
        byte[] mixed = Arrays.copyOf(salt, salt.length + user.length);
        System.arraycopy(user, 0, mixed, salt.length, user.length);
        return mixed;
    }

    /**
     * @param username a typed username
     * @return the username as it is compared: without surrounding spaces, never {@code null}
     */
    public static String normalizeUsername(String username) {
        return username == null ? "" : username.strip();
    }

    /**
     * A tag of the username that can be saved instead of the username itself: a keyed hash, so the file never shows the
     * name. Used only for the account the game comes with, until its first login re-saves it with {@link #hashLogin}.
     *
     * @param username the username
     * @param salt     the account's salt
     * @return the tag
     */
    public static byte[] usernameTag(String username, byte[] salt) {
        byte[] user = normalizeUsername(username).getBytes(StandardCharsets.UTF_8);
        byte[] data = Arrays.copyOf(salt, salt.length + user.length);
        System.arraycopy(user, 0, data, salt.length, user.length);
        return FileProtection.hmac(FileProtection.sealKey("admin-username"), data);
    }

    /**
     * Runs the hashing code once in the background when the program starts, so the cryptography providers are loaded
     * and the hashing loop is already compiled: the first login then takes no longer than any other.
     */
    public static void warmUpHashing() {
        Thread thread = new Thread(() -> {
            try {
                deriveHash("warm-up".toCharArray(), new byte[SALT_BYTES], WARM_UP_ITERATIONS);
                Cipher.getInstance(FileProtection.CIPHER);
            } catch (GeneralSecurityException | RuntimeException ignored) {
                // Only a speed-up: a real login reports any problem.
            }
        }, "security-warm-up");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /**
     * Runs PBKDF2-HMAC-SHA256 on the password with the given salt and number of rounds.
     */
    private static byte[] deriveHash(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance(HASH_ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 is not available in this Java runtime", e);
        } finally {
            spec.clearPassword();
        }
    }

    // ------------------------------------------------------------------ nested types

    /**
     * What can be wrong with a login account, a username or a password (FR-61, FR-62, NFR-31). The screens show each
     * one in the player's language; {@link #message()} is the English text.
     */
    public enum Problem {
        /** No administrator account exists yet. */
        NO_ACCOUNT("No administrator account exists yet."),
        /** The account file was changed outside the game. */
        ACCOUNT_DAMAGED("The admin account file was changed outside the game, so it is not trusted."),
        /** The current password is wrong. */
        WRONG_CURRENT("The current password is wrong: type the password you logged in with."),
        /** Neither the username nor the password would change. */
        NOTHING_CHANGED("Nothing to save: type a new username or a new password."),
        /** Fewer than 15 characters. */
        PASSWORD_TOO_SHORT("The password is too short: use at least " + PASSWORD_MIN + " characters."),
        /** More than 128 characters. */
        PASSWORD_TOO_LONG("The password is too long: use at most " + PASSWORD_MAX + " characters."),
        /** Only spaces. */
        PASSWORD_BLANK("The password cannot be only spaces."),
        /** The repeat does not match. */
        PASSWORDS_DIFFERENT("The two passwords are different: type the same new password twice."),
        /** Not 3–32 characters. */
        USERNAME_LENGTH("The username must have " + USERNAME_MIN + "-" + USERNAME_MAX + " characters."),
        /** Characters other than letters, digits, dot, underscore and dash. */
        USERNAME_CHARACTERS("The username may contain only letters, digits, '.', '_' and '-'.");

        private final String message;

        /**
         * @param message the English text of the problem
         */
        Problem(String message) {
            this.message = message;
        }

        /**
         * @return the English text of the problem
         */
        public String message() {
            return message;
        }
    }

    /**
     * A saved password: random salt, PBKDF2 hash and number of rounds. The plain password is never saved.
     *
     * @param salt       random salt
     * @param hash       derived key
     * @param iterations hashing rounds used to derive {@code hash}
     */
    public record PasswordHash(byte[] salt, byte[] hash, int iterations) {

        /**
         * Checks the values and keeps private copies of the arrays.
         *
         * @throws IllegalArgumentException if a value is missing
         */
        public PasswordHash {
            if (salt == null || salt.length == 0 || hash == null || hash.length == 0 || iterations < 1) {
                throw new IllegalArgumentException("Incomplete password hash");
            }
            salt = salt.clone();
            hash = hash.clone();
        }

        @Override
        public byte[] salt() {
            return salt.clone();
        }

        @Override
        public byte[] hash() {
            return hash.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof PasswordHash h && iterations == h.iterations && Arrays.equals(salt, h.salt)
                    && Arrays.equals(hash, h.hash);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(salt) + Arrays.hashCode(hash) + iterations;
        }

        @Override
        public String toString() {
            return "PasswordHash[hidden]";
        }
    }

    /**
     * The growing wait after failed logins (NFR-33): 1, 2, 4, 8, … seconds, at most 60. A successful login resets it.
     *
     * @param failedAttempts    failed attempts in a row so far
     * @param lockedUntilMillis epoch milliseconds before which no new attempt is accepted
     */
    public record LoginThrottle(int failedAttempts, long lockedUntilMillis) {

        /** No failed attempts and no wait. */
        public static final LoginThrottle NONE = new LoginThrottle(0, 0);
        /** Longest wait between attempts. */
        public static final int MAX_DELAY_SECONDS = 60;

        /**
         * Checks the values.
         *
         * @throws IllegalArgumentException if a value is negative
         */
        public LoginThrottle {
            if (failedAttempts < 0 || lockedUntilMillis < 0) {
                throw new IllegalArgumentException("Throttle values must not be negative");
            }
        }

        /**
         * @param failures failed attempts in a row
         * @return wait in seconds after that many failures: 0, 1, 2, 4, 8, 16, 32, 60, 60, …
         */
        public static int delaySecondsAfter(int failures) {
            if (failures <= 0) {
                return 0;
            }
            return failures >= 7 ? MAX_DELAY_SECONDS : Math.min(MAX_DELAY_SECONDS, 1 << (failures - 1));
        }

        /**
         * @param nowMillis current time
         * @return the state after one more failed attempt
         */
        public LoginThrottle afterFailure(long nowMillis) {
            int failures = failedAttempts + 1;
            return new LoginThrottle(failures, nowMillis + delaySecondsAfter(failures) * 1000L);
        }

        /**
         * @return the state after a successful login
         */
        public LoginThrottle afterSuccess() {
            return NONE;
        }

        /**
         * @param nowMillis current time
         * @return milliseconds until the next attempt is allowed (0 if allowed now)
         */
        public long remainingMillis(long nowMillis) {
            return Math.max(0, lockedUntilMillis - nowMillis);
        }

        /**
         * @param nowMillis current time
         * @return {@code true} while attempts are blocked
         */
        public boolean isLocked(long nowMillis) {
            return remainingMillis(nowMillis) > 0;
        }
    }
}
