package model;

import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;

/**
 * The administrator (US-11) and who is using the program right now (TD-09).
 * <ul>
 *     <li>There is one admin account (FR-61). The game comes with a default account; on Edit Profile the admin can
 *         change its username and password, always confirmed with the current password (FR-62).</li>
 *     <li>Login needs the username and the password before question management opens (FR-60). A failed login always
 *         gets the same message, so it never says which of the two was wrong (NFR-32).</li>
 *     <li>After every failed login the next try has to wait longer: 1, 2, 4, 8, … seconds, at most 60 (NFR-33). The
 *         wait is saved, so restarting the program does not reset it.</li>
 *     <li>Neither the password nor the username is saved: the saved salted PBKDF2 hash is made from both together
 *         (NFR-31), so the account file does not reveal the username either.</li>
 *     <li>The account file and the wait file are sealed (HMAC-SHA256 with a secret of the program, see
 *         {@link FileProtection#seal}). An account file that was edited, replaced or copied in by hand is refused,
 *         and a wait file that was edited or deleted counts as the longest wait, so the waits cannot be skipped.</li>
 *     <li>The security rules themselves (password policy, hashing, the waits) are in {@link Security}.</li>
 *     <li>Players never log in: they enter as guests. Admin-only features are offered only while {@link #isAdmin()}
 *         is {@code true}.</li>
 * </ul>
 * The account and the login waits are kept in two small UTF-8 properties files in the data folder,
 * {@code admin-account.properties} and {@code admin-throttle.properties}. Files are replaced in one step, so an
 * interrupted save cannot destroy existing data (NFR-24). Logins are checked one at a time, so several attempts at
 * once cannot get around the waits.
 * <p>Both files are read and saved by the same steps of {@link SealedFile} (Template Method pattern): {@link AccountFile}
 * and {@link LoginWaitsFile} only say what is inside each file and what happens when it is missing or was changed.
 */
public final class Admin {

    private static final String ACCOUNT_FILE = "admin-account.properties";
    private static final String THROTTLE_FILE = "admin-throttle.properties";
    /** Version of the account file written by this class. */
    private static final String ACCOUNT_FILE_VERSION = "2";
    /** Seal purposes: every file gets its own seal key. */
    private static final String ACCOUNT_SEAL = "admin-account";
    private static final String THROTTLE_SEAL = "admin-throttle";
    /** Failed attempts assumed when the wait file was tampered with: the longest wait from then on. */
    private static final int PENALTY_FAILURES = 7;
    /** Most hashing rounds a saved account may ask for, so a damaged file cannot make the login hang. */
    private static final int MAX_ITERATIONS = 10_000_000;

    /**
     * The login the game comes with (FR-61, NFR-31, TD-25): one salted PBKDF2 hash made from the username and the
     * password together ({@link Security#hashLogin}). Neither the username nor the password is written anywhere in the
     * program, so reading the source code or the JAR does not tell either of them; the course staff get both
     * separately. The admin can change them at any time (FR-62).
     */
    private static final Security.PasswordHash DEFAULT_LOGIN = new Security.PasswordHash(
            Base64.getDecoder().decode("hsD9fnRmHTE01D0MnGE8Uw=="),
            Base64.getDecoder().decode("tjWldhEAycXCgg5L9q11gZ4CEAt6ljN5zgLTVzd1d10="),
            Security.HASH_ITERATIONS);

    /**
     * The password hash of the account that version 1 of the game came with, which saved its username in the clear.
     * Only used to recognise such an old account file once and replace it with {@link #DEFAULT_LOGIN}.
     */
    private static final Security.PasswordHash VERSION_1_DEFAULT_PASSWORD = new Security.PasswordHash(
            Base64.getDecoder().decode("erauJ14pABjhZFOOF3jyWw=="),
            Base64.getDecoder().decode("rBdgQMApHw7pV+/o+5zSH1aNhMQaSC6IMHV2ou+eU8M="),
            Security.HASH_ITERATIONS);

    private final Path accountFile;
    private final AccountFile accounts;
    private final LoginWaitsFile waits;
    private final int iterations;
    private final SecureRandom random;
    private final Clock clock;

    private volatile Role role = Role.GUEST;
    private volatile String username;

    /**
     * @param directory data folder for the account files (created on the first save)
     */
    public Admin(Path directory) {
        this(directory, Security.HASH_ITERATIONS, new SecureRandom(), Clock.systemUTC());
    }

    /**
     * @param directory  data folder for the account files (created on the first save)
     * @param iterations hashing rounds for new passwords (tests use fewer to run fast)
     * @param random     source of salts
     * @param clock      time source for the waits after failed logins
     */
    Admin(Path directory, int iterations, SecureRandom random, Clock clock) {
        if (iterations < 1) {
            throw new IllegalArgumentException("Iterations must be positive");
        }
        this.accountFile = directory.resolve(ACCOUNT_FILE);
        this.accounts = new AccountFile(accountFile);
        this.waits = new LoginWaitsFile(directory.resolve(THROTTLE_FILE));
        this.iterations = iterations;
        this.random = random;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ who is using the program

    /**
     * Someone entered as a guest, or the admin logged out: admin-only features are hidden again.
     */
    public synchronized void enterAsGuest() {
        role = Role.GUEST;
        username = null;
    }

    /**
     * @return {@code true} while the administrator is logged in
     */
    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    /**
     * @return the logged-in admin's username, or empty for a guest. It is only known from the login itself; it is
     *         never read from a file.
     */
    public Optional<String> username() {
        return Optional.ofNullable(username);
    }

    // ------------------------------------------------------------------ account

    /**
     * @return {@code true} once the admin account file exists (even if it was damaged: then login is refused)
     */
    public synchronized boolean hasAccount() {
        return Files.exists(accountFile);
    }

    /**
     * Creates the administrator account the game comes with ({@link #DEFAULT_LOGIN}) if there is no account yet.
     * An existing account, for example one whose password was changed, is never touched.
     *
     * @return {@code true} if the account was created now
     */
    public synchronized boolean ensureDefaultAccount() {
        if (Files.exists(accountFile)) {
            return false;
        }
        saveAccount(Account.defaultAccount());
        saveThrottle(Security.LoginThrottle.NONE);
        return true;
    }

    /**
     * Checks a login. Username and password are always checked together, so the answer does not reveal which one was
     * wrong (NFR-32). A successful login makes the admin the current user.
     *
     * @param username typed username
     * @param password typed password (not changed; the caller should wipe it)
     * @return the outcome
     */
    public synchronized LoginResult login(String username, char[] password) {
        return login(username, password, true);
    }

    /**
     * Checks a login on the one form that players and the admin share. A login that is not the admin's may be a
     * player's, so a wrong one is not counted here: the answer is {@link LoginResult.Status#NO_MATCH} and the
     * caller counts it with {@link #countFailedLogin()} once it knows that the login opened nothing at all. While
     * too many wrong tries make the admin wait, nothing is checked, exactly as in {@link #login(String, char[])}.
     *
     * @param username typed username
     * @param password typed password (not changed; the caller should wipe it)
     * @return the outcome
     */
    public synchronized LoginResult loginIfAdmin(String username, char[] password) {
        return login(username, password, false);
    }

    /**
     * Counts one wrong try at the login of the admin: the login of the form fitted neither the admin nor a player.
     *
     * @return {@link LoginResult.Status#FAILED} with the seconds to wait before the next try, or
     *         {@link LoginResult.Status#LOCKED} if the admin already has to wait
     */
    public synchronized LoginResult countFailedLogin() {
        long now = clock.millis();
        Security.LoginThrottle throttle = loadThrottle(now);
        if (throttle.isLocked(now)) {
            return new LoginResult(LoginResult.Status.LOCKED, toWholeSeconds(throttle.remainingMillis(now)));
        }
        Security.LoginThrottle next = throttle.afterFailure(now);
        saveThrottle(next);
        return new LoginResult(LoginResult.Status.FAILED, toWholeSeconds(next.remainingMillis(now)));
    }

    private LoginResult login(String username, char[] password, boolean countWrong) {
        Account account;
        try {
            account = loadAccount();
        } catch (TamperedException e) {
            return new LoginResult(LoginResult.Status.TAMPERED, 0);
        }
        if (account == null) {
            return new LoginResult(LoginResult.Status.NOT_SET_UP, 0);
        }
        long now = clock.millis();
        Security.LoginThrottle throttle = loadThrottle(now);
        if (throttle.isLocked(now)) {
            return new LoginResult(LoginResult.Status.LOCKED, toWholeSeconds(throttle.remainingMillis(now)));
        }
        if (account.matches(username, password)) {
            if (throttle.failedAttempts() > 0) {
                saveThrottle(throttle.afterSuccess());
            }
            String name = Security.normalizeUsername(username);
            if (account.binding() != UsernameCheck.LOGIN) {
                // The account the game comes with keeps a tag of its username until its first login; from now on
                // the username is part of the password hash and no longer saved in any form.
                saveAccount(Account.create(name, password, iterations, random));
            }
            role = Role.ADMIN;
            this.username = name;
            return new LoginResult(LoginResult.Status.SUCCESS, 0);
        }
        if (!countWrong) {
            return new LoginResult(LoginResult.Status.NO_MATCH, 0);
        }
        Security.LoginThrottle next = throttle.afterFailure(now);
        saveThrottle(next);
        return new LoginResult(LoginResult.Status.FAILED, toWholeSeconds(next.remainingMillis(now)));
    }

    /**
     * Edit Profile (FR-62): changes the logged-in admin's username, password or both. The current password is always
     * needed. A new password is typed twice; leaving both new-password fields empty keeps the password.
     *
     * @param current     current password
     * @param newUsername the username to have from now on (the current one to keep it)
     * @param newPassword new password, or empty to keep the password
     * @param repeat      new password again, or empty
     * @return problems; empty if the profile was saved
     */
    public synchronized List<Security.Problem> updateProfile(char[] current, String newUsername, char[] newPassword,
                                                             char[] repeat) {
        Account account;
        try {
            account = loadAccount();
        } catch (TamperedException e) {
            return List.of(Security.Problem.ACCOUNT_DAMAGED);
        }
        if (account == null) {
            return List.of(Security.Problem.NO_ACCOUNT);
        }
        List<Security.Problem> problems = new ArrayList<>();
        String currentName = username;
        // Only the logged-in admin can change the account, and only with the right current password.
        if (!isAdmin() || currentName == null || !account.matches(currentName, current)) {
            problems.add(Security.Problem.WRONG_CURRENT);
        }
        String name = Security.normalizeUsername(newUsername);
        boolean newName = !name.equals(currentName);
        boolean newSecret = newPassword != null && newPassword.length > 0 || repeat != null && repeat.length > 0;
        if (newName) {
            problems.addAll(Security.usernameProblems(name));
        }
        if (newSecret) {
            problems.addAll(Security.passwordProblems(newPassword, repeat));
        }
        if (!newName && !newSecret && problems.isEmpty()) {
            problems.add(Security.Problem.NOTHING_CHANGED);
        }
        if (problems.isEmpty()) {
            // The username is part of the hash, so the hash is made again even if only the username changes.
            saveAccount(Account.create(name, newSecret ? newPassword : current, iterations, random));
            this.username = name;
        }
        return problems;
    }

    /**
     * Creates the single admin account on the first run, when there is no account yet (FR-61), and logs the new admin
     * in. An existing account is never replaced.
     *
     * @param username admin username
     * @param password password
     * @param repeat   password again
     * @return problems; empty if the account was saved
     */
    public synchronized List<Security.Problem> createAccount(String username, char[] password, char[] repeat) {
        if (Files.exists(accountFile)) {
            return List.of(Security.Problem.NO_ACCOUNT);
        }
        List<Security.Problem> problems = new ArrayList<>(Security.usernameProblems(username));
        problems.addAll(Security.passwordProblems(password, repeat));
        if (problems.isEmpty()) {
            String name = Security.normalizeUsername(username);
            saveAccount(Account.create(name, password, iterations, random));
            saveThrottle(Security.LoginThrottle.NONE);
            role = Role.ADMIN;
            this.username = name;
        }
        return problems;
    }

    /**
     * Converts milliseconds to whole seconds, rounded up, for the wait message.
     */
    private static int toWholeSeconds(long millis) {
        return (int) ((millis + 999) / 1000);
    }

    // ------------------------------------------------------------------ files

    /**
     * @return the admin account, or {@code null} if none exists yet
     * @throws TamperedException if the file was changed outside the game (its seal does not match)
     */
    private Account loadAccount() {
        return accounts.load();
    }

    /**
     * @param account account to keep (replaces the existing one), sealed against hand edits
     */
    private void saveAccount(Account account) {
        accounts.save(account);
    }

    /**
     * @param now current time
     * @return the saved login waits. A missing, edited or unreadable file counts as the longest wait (and is saved
     *         like that), so deleting or changing it never skips a wait.
     */
    private Security.LoginThrottle loadThrottle(long now) {
        return waits.loadAt(now);
    }

    /**
     * @param throttle login waits to keep (they survive a restart, NFR-33), sealed against hand edits
     */
    private void saveThrottle(Security.LoginThrottle throttle) {
        waits.save(throttle);
    }

    /**
     * Template Method pattern: the sealed file of the admin account. It holds what is saved of the username and the
     * salted password hash. A missing file means there is no account yet; a changed file is refused.
     */
    private final class AccountFile extends SealedFile<Account> {

        /**
         * @param file the account file
         */
        AccountFile(Path file) {
            super(file, ACCOUNT_SEAL);
        }

        @Override
        protected String[] sealedFields() {
            return new String[]{"format", "binding", "user", "salt", "hash", "iterations"};
        }

        @Override
        protected Account decode(Properties p) {
            if (!ACCOUNT_FILE_VERSION.equals(p.getProperty("format"))) {
                throw new TamperedException();
            }
            Base64.Decoder b64 = Base64.getDecoder();
            int count = Integer.parseInt(p.getProperty("iterations", ""));
            if (count > MAX_ITERATIONS) {
                throw new TamperedException();
            }
            Security.PasswordHash passwordHash = new Security.PasswordHash(b64.decode(p.getProperty("salt", "")),
                    b64.decode(p.getProperty("hash", "")), count);
            UsernameCheck kind = UsernameCheck.valueOf(p.getProperty("binding", ""));
            byte[] tag = kind == UsernameCheck.TAG ? b64.decode(p.getProperty("user", "")) : null;
            return new Account(kind, tag, passwordHash);
        }

        @Override
        protected Properties encode(Account account) {
            Base64.Encoder b64 = Base64.getEncoder();
            Properties p = new Properties();
            p.setProperty("format", ACCOUNT_FILE_VERSION);
            p.setProperty("binding", account.binding().name());
            if (account.usernameTag() != null) {
                p.setProperty("user", b64.encodeToString(account.usernameTag()));
            }
            p.setProperty("salt", b64.encodeToString(account.passwordHash().salt()));
            p.setProperty("hash", b64.encodeToString(account.passwordHash().hash()));
            p.setProperty("iterations", Integer.toString(account.passwordHash().iterations()));
            return p;
        }

        /**
         * @return {@code null}: no account exists yet
         */
        @Override
        protected Account whenMissing() {
            return null;
        }

        /**
         * @throws TamperedException always: an account that was changed by hand is never used
         */
        @Override
        protected Account whenTampered() {
            throw new TamperedException();
        }

        @Override
        protected String comment() {
            return "Panther Ludo admin account: salted PBKDF2 hash only, sealed. Do not edit.";
        }

        /**
         * An account file written by an older version of the game has no format field and no seal.
         */
        @Override
        protected boolean isOlderFormat(Properties p) {
            return p.getProperty("format") == null;
        }

        /**
         * An account file written by an older version of the game, without a seal. Only the unchanged account the game
         * came with is accepted: it is replaced right away by today's account the game comes with, sealed. Any other
         * unsealed account could have been written by hand, so it is refused. The username saved in such a file does
         * not matter: the account that replaces it only opens with the login the game comes with.
         *
         * @throws TamperedException if it is not the account the game came with
         */
        @Override
        protected Account readOlderFormat(Properties p) {
            try {
                Base64.Decoder b64 = Base64.getDecoder();
                Security.PasswordHash hash = new Security.PasswordHash(b64.decode(p.getProperty("salt")),
                        b64.decode(p.getProperty("hash")), Integer.parseInt(p.getProperty("iterations")));
                if (hash.equals(VERSION_1_DEFAULT_PASSWORD)) {
                    Account shipped = Account.defaultAccount();
                    save(shipped);
                    return shipped;
                }
            } catch (RuntimeException ignored) {
                // Not even a complete older file.
            }
            throw new TamperedException();
        }
    }

    /**
     * Template Method pattern: the sealed file of the waits after failed logins (NFR-33). A missing, edited or
     * unreadable file counts as the longest wait (and is saved like that), so deleting or changing it never skips a
     * wait.
     */
    private final class LoginWaitsFile extends SealedFile<Security.LoginThrottle> {

        /** The time of the login being checked, so the wait is measured from that moment. */
        private long now;

        /**
         * @param file the file of the login waits
         */
        LoginWaitsFile(Path file) {
            super(file, THROTTLE_SEAL);
        }

        /**
         * Reads the waits for a login at the given time.
         *
         * @param time the time of the login
         * @return the saved waits, or the longest wait if the file is missing or was changed
         */
        Security.LoginThrottle loadAt(long time) {
            now = time;
            return load();
        }

        @Override
        protected String[] sealedFields() {
            return new String[]{"failedAttempts", "lockedUntil"};
        }

        /**
         * A clock that was set back must not lock the admin out for longer than the longest wait.
         */
        @Override
        protected Security.LoginThrottle decode(Properties p) {
            Security.LoginThrottle saved = new Security.LoginThrottle(Integer.parseInt(p.getProperty("failedAttempts")),
                    Long.parseLong(p.getProperty("lockedUntil")));
            return saved.lockedUntilMillis() > now + longestWait()
                    ? new Security.LoginThrottle(saved.failedAttempts(), now + longestWait()) : saved;
        }

        @Override
        protected Properties encode(Security.LoginThrottle throttle) {
            Properties p = new Properties();
            p.setProperty("failedAttempts", Integer.toString(throttle.failedAttempts()));
            p.setProperty("lockedUntil", Long.toString(throttle.lockedUntilMillis()));
            return p;
        }

        @Override
        protected Security.LoginThrottle whenMissing() {
            return penalty();
        }

        @Override
        protected Security.LoginThrottle whenTampered() {
            return penalty();
        }

        @Override
        protected String comment() {
            return "Panther Ludo admin login attempts, sealed. Do not edit.";
        }

        /**
         * The longest wait from now on, saved so that it also lasts after a restart.
         */
        private Security.LoginThrottle penalty() {
            Security.LoginThrottle penalty = new Security.LoginThrottle(PENALTY_FAILURES, now + longestWait());
            save(penalty);
            return penalty;
        }

        /**
         * @return the longest wait in milliseconds
         */
        private long longestWait() {
            return Security.LoginThrottle.MAX_DELAY_SECONDS * 1000L;
        }
    }

    // ------------------------------------------------------------------ nested types

    /**
     * Who is using the program.
     */
    public enum Role {
        /** Plays games and views the history; no login. */
        GUEST,
        /** Logged in with username and password; may also manage the questions. */
        ADMIN
    }

    /**
     * Outcome of a login attempt.
     *
     * @param status      what happened
     * @param waitSeconds seconds before the next attempt is allowed (0 if none)
     */
    public record LoginResult(Status status, int waitSeconds) {

        /**
         * Possible outcomes.
         */
        public enum Status {
            /** Correct username and password. */
            SUCCESS,
            /** Wrong username or password; the message never says which (NFR-32). */
            FAILED,
            /** Too many failed attempts; wait {@code waitSeconds} (NFR-33). */
            LOCKED,
            /** No admin account exists yet. */
            NOT_SET_UP,
            /** The account file was edited or replaced outside the game, so no login is accepted. */
            TAMPERED,
            /** Not the login of the admin; the wrong try was not counted ({@link Admin#loginIfAdmin}). */
            NO_MATCH
        }

        /**
         * @return {@code true} for a successful login
         */
        public boolean isSuccess() {
            return status == Status.SUCCESS;
        }
    }

    /**
     * How the saved hash knows the username.
     */
    private enum UsernameCheck {
        /** The hash is made from the username and the password together; nothing else about the username is saved. */
        LOGIN,
        /** The account the game comes with: a password hash plus a keyed tag of the username. */
        TAG
    }

    /**
     * The single administrator account: what is saved of the username and the hashed password.
     *
     * @param binding      how the username is checked
     * @param usernameTag  keyed tag of the username ({@link UsernameCheck#TAG} only), else {@code null}
     * @param passwordHash salted hash
     */
    private record Account(UsernameCheck binding, byte[] usernameTag, Security.PasswordHash passwordHash) {

        private Account {
            Objects.requireNonNull(binding);
            Objects.requireNonNull(passwordHash);
            if (binding == UsernameCheck.TAG && usernameTag == null) {
                throw new IllegalArgumentException("A tagged account needs its username tag");
            }
        }

        /**
         * @return a new account whose hash is made from the username and the password together
         */
        static Account create(String username, char[] password, int iterations, SecureRandom random) {
            return new Account(UsernameCheck.LOGIN, null, Security.hashLogin(username, password, iterations, random));
        }

        /**
         * @return the account the game comes with: its username and password are checked together by one hash, so
         *         neither of them is written in the program
         */
        static Account defaultAccount() {
            return new Account(UsernameCheck.LOGIN, null, DEFAULT_LOGIN);
        }

        /**
         * Checks a username and a password; both are always checked, in constant time, so the time taken does not
         * tell which one was wrong.
         */
        boolean matches(String username, char[] password) {
            if (binding == UsernameCheck.LOGIN) {
                return Security.loginMatches(username, password, passwordHash);
            }
            boolean user = MessageDigest.isEqual(Security.usernameTag(username, passwordHash.salt()), usernameTag);
            boolean secret = Security.matches(password, passwordHash);
            return user & secret;
        }
    }

    /**
     * The account file was changed outside the game.
     */
    private static final class TamperedException extends RuntimeException {

        TamperedException() {
            super("The admin account file was changed outside the game", null, false, false);
        }
    }
}
