package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The accounts of the players, kept by the Panther server. A player registers with a name and a password and then
 * logs in from any computer; the profile (level, coins, friends) is kept here, not on the player's computer.
 * <ul>
 *     <li>A password is never kept: only its salted PBKDF2 hash, each account with its own random salt.</li>
 *     <li>Logging in gives a random key for this visit; the game shows the key with every request, never the password
 *         again.</li>
 *     <li>The server decides the experience points and the coins of a finished game by its own table; the game only
 *         says how the game ended.</li>
 *     <li>After several wrong passwords in a row the account waits before the next try.</li>
 * </ul>
 */
public final class PlayerAccounts {

    /** The name of the file of accounts in the server's data folder. */
    public static final String FILE = "accounts.txt";
    /** The name of the file of the daily challenges the accounts finished: one line for each best try of a day. */
    public static final String CHALLENGES_FILE = "account-challenges.txt";
    /** How many days of daily challenges the server remembers for an account. */
    public static final int CHALLENGE_DAYS_KEPT = 40;
    /** The name of the file of the games the accounts played: one line for each, added when a game is reported. */
    public static final String GAMES_FILE = "account-games.txt";
    /** The most games the server keeps and tells for one account; older ones are forgotten. */
    public static final int GAMES_KEPT = 300;
    /** A player who was not heard from for this many seconds counts as offline. */
    public static final int ONLINE_SECONDS = 45;
    /** An invitation to a room is forgotten after this many seconds. */
    public static final int INVITE_SECONDS = 600;
    /** The most friends one account may have. */
    public static final int MOST_FRIENDS = 50;
    /** The coins a newly unlocked achievement gives. */
    public static final int ACHIEVEMENT_COINS = 50;
    /**
     * The shortest and the longest password of a player. A player's profile holds a level, coins and friends, so its
     * password may be shorter than the admin's ({@link Security#PASSWORD_MIN}).
     */
    public static final int PASSWORD_MIN = 8;
    public static final int PASSWORD_MAX = 128;
    /** How many experience points one level needs. */
    public static final int XP_PER_LEVEL = 500;
    /** The most finished games of one day that give a reward. */
    public static final int REWARDED_GAMES_A_DAY = 10;

    /** The experience points and the coins of the 1st to the 4th place. */
    private static final int[] PLACE_XP = {80, 50, 30, 20};
    private static final int[] PLACE_COINS = {35, 20, 10, 5};
    /** Experience points for a right answer, and the most right answers that count in one game. */
    private static final int ANSWER_XP = 5;
    private static final int ANSWERS_THAT_COUNT = 10;
    /** The coins of the first game of a day. */
    private static final int DAILY_COINS = 10;

    /** Why the server refused. */
    public enum Refusal {
        /** The name is not a name the game accepts. */
        NAME_INVALID,
        /** Another account has this name. */
        NAME_TAKEN,
        /** The password is shorter than {@link #PASSWORD_MIN}. */
        PASSWORD_TOO_SHORT,
        /** The password is longer than {@link #PASSWORD_MAX}. */
        PASSWORD_TOO_LONG,
        /** No account has this name with this password. */
        WRONG_LOGIN,
        /** Too many wrong passwords: the account waits. */
        TOO_MANY_TRIES,
        /** The key of the visit is unknown: the player must log in again. */
        NOT_LOGGED_IN,
        /** The accounts could not be saved. */
        NOT_SAVED,
        /** No account has this name. */
        UNKNOWN_PLAYER,
        /** A player cannot be the friend of themselves. */
        YOURSELF,
        /** The two players are friends already. */
        ALREADY_FRIENDS,
        /** The player was asked already and has not answered yet. */
        ALREADY_ASKED,
        /** One of the two has as many friends as an account may have. */
        TOO_MANY_FRIENDS,
        /** The two players are not friends. */
        NOT_FRIENDS,
        /** The shop has no such thing. */
        UNKNOWN_ITEM,
        /** The player owns the thing already. */
        ALREADY_OWNED,
        /** The player has too few coins for the thing. */
        NOT_ENOUGH_COINS,
        /** The player does not own the thing. */
        NOT_OWNED
    }

    /** Which players the online leaderboard lists. */
    public enum Board {
        /** Every player. */
        EVERYBODY,
        /** The player and the friends of the player. */
        FRIENDS
    }

    /** The time the online leaderboard counts: the games of the last days, or everything. */
    public enum Period {
        /** The last seven days. */
        WEEK(7),
        /** The last thirty days. */
        MONTH(30),
        /** The last 365 days. */
        YEAR(365),
        /** All the experience points a player ever got. */
        ALL(0);

        private final int days;

        Period(int days) {
            this.days = days;
        }

        /**
         * @return how many days back the period reaches, today included; 0 for all time
         */
        public int days() {
            return days;
        }
    }

    /** Where a friend is right now. */
    public enum Presence {
        /** Not logged in, or not heard from for a while. */
        OFFLINE,
        /** Logged in and not in a room or a game. */
        MENU,
        /** In an online room that has not started. */
        ROOM,
        /** In a game. */
        GAME
    }

    /**
     * A friend as the friends page shows them.
     *
     * @param name     the name
     * @param color    the color of the friend's panther, as RGB
     * @param presence where the friend is right now
     * @param level    the level of the game the friend plays, or {@code null}
     */
    public record Friend(String name, int color, Presence presence, Game.Level level) {
    }

    /**
     * An invitation to an online room.
     *
     * @param from    the friend who invites
     * @param color   the color of that friend's panther, as RGB
     * @param code    the code of the room
     * @param level   the level of the room
     * @param players how many players are in the room
     * @param size    how many players the room can hold
     */
    public record Invite(String from, int color, String code, Game.Level level, int players, int size) {
    }

    /**
     * Everything the friends page shows.
     *
     * @param friends  the friends, those who are online first
     * @param requests the names of the players who asked to be friends and wait for an answer
     * @param invites  the invitations to rooms, newest first
     */
    public record Friends(List<Friend> friends, List<String> requests, List<Invite> invites) {

        /**
         * Makes the lists unmodifiable.
         */
        public Friends {
            friends = List.copyOf(friends);
            requests = List.copyOf(requests);
            invites = List.copyOf(invites);
        }

        /**
         * @return how many friends are online
         */
        public int online() {
            return (int) friends.stream().filter(friend -> friend.presence() != Presence.OFFLINE).count();
        }
    }

    /**
     * One player in the list of the best tries of a daily challenge.
     *
     * @param name  the name
     * @param color the color of the panther, as RGB
     * @param rolls the rolls of the best try
     */
    public record ChallengeRow(String name, int color, int rolls) {
    }

    /**
     * The daily challenge of one day as the server knows it.
     *
     * @param best   the best tries of that day, the fewest rolls first
     * @param mine   the rolls of the best try of the player who asked, or -1
     * @param streak how many days in a row that player finished the challenge, ending today or yesterday
     * @param week   for the seven days that end today, the oldest first: whether that player finished the challenge
     */
    public record ChallengeDay(List<ChallengeRow> best, int mine, int streak, List<Boolean> week) {

        /**
         * Makes the lists unmodifiable.
         */
        public ChallengeDay {
            best = List.copyOf(best);
            week = List.copyOf(week);
        }
    }

    /**
     * One row of the online leaderboard.
     *
     * @param name  the name
     * @param color the color of the panther, as RGB
     * @param xp    the experience points
     * @param wins  the games won
     * @param games the games played
     */
    public record Standing(String name, int color, int xp, int wins, int games) {

        /**
         * @return the level these experience points make
         */
        public int level() {
            return 1 + xp / XP_PER_LEVEL;
        }
    }

    /** The panther pictures a player can pick as the picture of the profile; each is shown in the player's color. */
    public enum Picture {
        /** The panther of the game. */
        PANTHER,
        /** The bright panther. */
        BRIGHT,
        /** The panther with the crown. */
        CROWNED,
        /** The panther with the claws out. */
        CLAWS,
        /** The panther of the lucky sixes. */
        LUCKY,
        /** The panther with the glowing visor. */
        CYBER,
        /** The panther in spray paint. */
        GRAFFITI,
        /** The panther of fire. */
        FIRE,
        /** The panther of the moon and the stars. */
        MOON,
        /** The panther of ice. */
        ICE,
        /** The golden panther with the crown: the picture of the admin. */
        GOLD;

        /**
         * @return {@code true} for a picture that only the admin of the game can pick
         */
        public boolean adminOnly() {
            return this == GOLD;
        }
    }

    /**
     * What a player sees of an account.
     *
     * @param name    the name
     * @param xp      the experience points
     * @param coins   the panther coins
     * @param games   how many finished games gave a reward
     * @param wins    how many of them were won
     * @param joined  the day the account was made
     * @param friends the names of the friends
     * @param color   the color of the player's panther, as RGB
     * @param owned   the short names of the things of the shop the player owns
     * @param using   the short names of the things the player has in use
     * @param picture the panther picture of the profile
     */
    public record Profile(String name, int xp, int coins, int games, int wins, LocalDate joined,
                          List<String> friends, int color, List<String> owned, List<String> using,
                          Picture picture) {

        /**
         * Makes the lists unmodifiable.
         */
        public Profile {
            friends = List.copyOf(friends);
            owned = List.copyOf(owned);
            using = List.copyOf(using);
            picture = picture == null ? Picture.PANTHER : picture;
        }

        /**
         * A profile with the panther of the game as its picture.
         *
         * @param name    the name
         * @param xp      the experience points
         * @param coins   the panther coins
         * @param games   how many finished games gave a reward
         * @param wins    how many of them were won
         * @param joined  the day the account was made
         * @param friends the names of the friends
         * @param color   the color of the player's panther, as RGB
         * @param owned   the short names of the things of the shop the player owns
         * @param using   the short names of the things the player has in use
         */
        public Profile(String name, int xp, int coins, int games, int wins, LocalDate joined, List<String> friends,
                       int color, List<String> owned, List<String> using) {
            this(name, xp, coins, games, wins, joined, friends, color, owned, using, Picture.PANTHER);
        }

        /**
         * @return the thing of the shop that is the look of the profile, if the player set one
         */
        public Optional<Shop.Item> look() {
            return using.stream().map(Shop::find).flatMap(Optional::stream).filter(Shop.Item::isWorn).findFirst();
        }

        /**
         * A profile that owns nothing from the shop.
         *
         * @param name    the name
         * @param xp      the experience points
         * @param coins   the panther coins
         * @param games   how many finished games gave a reward
         * @param wins    how many of them were won
         * @param joined  the day the account was made
         * @param friends the names of the friends
         * @param color   the color of the player's panther, as RGB
         */
        public Profile(String name, int xp, int coins, int games, int wins, LocalDate joined, List<String> friends,
                       int color) {
            this(name, xp, coins, games, wins, joined, friends, color, List.of(), List.of());
        }

        /**
         * @param category a kind of thing of the shop
         * @return the thing of that kind the player has in use, if any
         */
        public Optional<Shop.Item> inUse(Shop.Category category) {
            return using.stream().map(Shop::find).flatMap(Optional::stream)
                    .filter(item -> item.category() == category).findFirst();
        }

        /**
         * @return the level: 1 at the start, one more for every {@link #XP_PER_LEVEL} experience points
         */
        public int level() {
            return 1 + xp / XP_PER_LEVEL;
        }

        /**
         * @return the experience points already gathered toward the next level
         */
        public int xpInLevel() {
            return xp % XP_PER_LEVEL;
        }
    }

    /**
     * The answer to Register and Log in.
     *
     * @param token   the key of the visit, or {@code null} if the server refused
     * @param refusal why the server refused, or {@code null}
     */
    public record Entry(String token, Refusal refusal) {

        /**
         * @return {@code true} if the player is logged in now
         */
        public boolean isIn() {
            return token != null;
        }
    }

    /**
     * What a finished game gave.
     *
     * @param xp       the experience points
     * @param coins    the coins, those of newly unlocked achievements included
     * @param unlocked the achievements this game unlocked
     */
    public record Reward(int xp, int coins, Set<Achievements.Achievement> unlocked) {

        /**
         * Makes the set of achievements unmodifiable.
         */
        public Reward {
            unlocked = unlocked.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(unlocked));
        }

        /**
         * @param xp    the experience points
         * @param coins the coins
         */
        public Reward(int xp, int coins) {
            this(xp, coins, Set.of());
        }
    }

    /** One account as it is kept. */
    private static final class Account {
        private String name;
        private Security.PasswordHash password;
        private int xp;
        private int coins;
        /** The coins the server itself gave this account minus the coins it took: what {@link #coins} must be. */
        private int ledger;
        /** How many games gave a reward. */
        private int played;
        private int wins;
        private LocalDate joined;
        private final List<String> friends = new ArrayList<>();
        /** The names of the players who asked to be friends of this account and wait for an answer. */
        private final List<String> requests = new ArrayList<>();
        /** The color of the player's panther, as RGB. */
        private int color;
        /** The panther picture of the profile. */
        private Picture picture = Picture.PANTHER;
        /** When the player was last heard from, where the player is and the level of the game; not kept in the file. */
        private long lastSeen;
        private Presence presence = Presence.OFFLINE;
        private Game.Level playing;
        /** The invitations to rooms that wait for this player, oldest first; not kept in the file. */
        private final List<Invitation> invitations = new ArrayList<>();
        /** The short names of the things of the shop the account owns, in the order they were bought. */
        private final Set<String> owned = new java.util.LinkedHashSet<>();
        /** The short names of the things the account has in use, at most one of each kind. */
        private final Set<String> using = new java.util.LinkedHashSet<>();
        /** The best try of the daily challenge of each day: the day and its rolls. */
        private final Map<LocalDate, Integer> challenges = new java.util.TreeMap<>();
        /** How many visits of this account are open. */
        private int visitsOpen;
        /** The games this account played, oldest first. */
        private final List<PlayedGame> games = new ArrayList<>();
        /** The achievements that already gave their coins, in the order they were unlocked. */
        private final Set<Achievements.Achievement> achievements = new java.util.LinkedHashSet<>();
        private LocalDate rewardDay;
        private int rewardsToday;
        /** Wrong passwords in a row, and until when the account waits; not kept in the file. */
        private int failures;
        private long waitUntil;
    }

    /** An invitation as it waits: who sent it, to which room, and when. */
    private record Invitation(Account from, String code, Game.Level level, int players, int size, long at) {
    }

    private final Path file;
    private final Path gamesFile;
    private final Path challengesFile;
    private final int iterations;
    private final SecureRandom random;
    private final Clock clock;
    /** The accounts by their name in small letters. */
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    /** The visits: the key of a visit and the account it belongs to. */
    private final Map<String, Account> visits = new HashMap<>();

    /**
     * Reads the accounts of earlier runs.
     *
     * @param folder the data folder of the server
     */
    public PlayerAccounts(Path folder) {
        this(folder, Security.HASH_ITERATIONS, new SecureRandom(), Clock.systemUTC());
    }

    /**
     * @param folder     the data folder of the server
     * @param iterations the hashing rounds of new passwords
     * @param random     the source of salts and of the keys of visits
     * @param clock      tells the time and the day
     */
    public PlayerAccounts(Path folder, int iterations, SecureRandom random, Clock clock) {
        this.file = folder.resolve(FILE);
        this.gamesFile = folder.resolve(GAMES_FILE);
        this.challengesFile = folder.resolve(CHALLENGES_FILE);
        this.iterations = iterations;
        this.random = random;
        this.clock = clock;
        load();
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    // ------------------------------------------------------------------ register and log in

    /**
     * Makes a new account and logs its player in.
     *
     * @param name     the name; it must be a name the game accepts, and no other account may have it
     * @param password the password; only its salted hash is kept
     * @return the key of the visit, or why the server refused
     */
    public synchronized Entry register(String name, char[] password) {
        if (!Player.isValidName(name) || name.contains("|") || name.contains(",")) {
            return new Entry(null, Refusal.NAME_INVALID);
        }
        if (accounts.containsKey(key(name))) {
            return new Entry(null, Refusal.NAME_TAKEN);
        }
        if (password == null || password.length < PASSWORD_MIN) {
            return new Entry(null, Refusal.PASSWORD_TOO_SHORT);
        }
        if (password.length > PASSWORD_MAX) {
            return new Entry(null, Refusal.PASSWORD_TOO_LONG);
        }
        Account account = new Account();
        account.name = name.strip();
        account.password = Security.hash(password, iterations, random);
        account.joined = today();
        account.color = Player.Color.PRESETS.get(Math.floorMod(key(name).hashCode(), Player.Color.PRESETS.size()))
                .rgb();
        accounts.put(key(name), account);
        if (!save()) {
            accounts.remove(key(name));
            return new Entry(null, Refusal.NOT_SAVED);
        }
        return new Entry(open(account), null);
    }

    /**
     * Logs a player in.
     *
     * @param name     the name of the account, in any case of its letters
     * @param password the password
     * @return the key of the visit, or why the server refused
     */
    public synchronized Entry login(String name, char[] password) {
        Account account = accounts.get(key(name));
        long now = clock.millis();
        if (account != null && account.waitUntil > now) {
            return new Entry(null, Refusal.TOO_MANY_TRIES);
        }
        if (account == null || password == null || !Security.matches(password, account.password)) {
            if (account != null) {
                // The same growing wait as for the admin: 1, 2, 4, 8, 16, 32 and then 60 seconds.
                account.waitUntil = now + Security.LoginThrottle.delaySecondsAfter(++account.failures) * 1000L;
            }
            return new Entry(null, Refusal.WRONG_LOGIN);
        }
        account.failures = 0;
        return new Entry(open(account), null);
    }

    private String open(Account account) {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        visits.put(token, account);
        account.visitsOpen++;
        account.lastSeen = clock.millis();
        account.presence = Presence.MENU;
        account.playing = null;
        return token;
    }

    /**
     * Ends a visit: its key is forgotten.
     *
     * @param token the key of the visit
     */
    public synchronized void logout(String token) {
        Account account = visits.remove(token);
        if (account != null && --account.visitsOpen <= 0) {
            account.visitsOpen = 0;
            account.presence = Presence.OFFLINE;
            account.playing = null;
        }
    }

    /**
     * @param token the key of a visit
     * @return the profile of the player of that visit, or empty if the key is unknown
     */
    public synchronized Optional<Profile> profile(String token) {
        return Optional.ofNullable(visits.get(token)).map(PlayerAccounts::profileOf);
    }

    private static Profile profileOf(Account account) {
        return new Profile(account.name, account.xp, account.coins, account.played, account.wins, account.joined,
                account.friends, account.color, List.copyOf(account.owned), List.copyOf(account.using),
                account.picture);
    }

    /**
     * @return the data folder of the server, in which the accounts are kept
     */
    public Path folder() {
        return file.getParent();
    }

    /**
     * @return how many accounts there are
     */
    public synchronized int count() {
        return accounts.size();
    }

    // ------------------------------------------------------------------ the player's own account

    /**
     * Changes the color of the player's panther. Any color can be picked.
     *
     * @param token the key of the visit
     * @param rgb   the new color, as RGB
     * @return why the server refused, or {@code null} if the color was changed
     */
    public synchronized Refusal recolor(String token, int rgb) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        int before = account.color;
        account.color = rgb & 0xFFFFFF;
        if (!save()) {
            account.color = before;
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    /**
     * Changes the panther picture of the player's profile.
     *
     * @param token   the key of the visit
     * @param picture the new picture
     * @return why the server refused, or {@code null} if the picture was changed
     */
    public synchronized Refusal repicture(String token, Picture picture) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Picture before = account.picture;
        account.picture = picture == null ? Picture.PANTHER : picture;
        if (!save()) {
            account.picture = before;
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    /**
     * Changes the password of the player. The password of now must be given again, and too many wrong ones make the
     * account wait as at the login.
     *
     * @param token   the key of the visit
     * @param current the password of now
     * @param next    the new password
     * @return why the server refused, or {@code null} if the password was changed
     */
    public synchronized Refusal changePassword(String token, char[] current, char[] next) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        long now = clock.millis();
        if (account.waitUntil > now) {
            return Refusal.TOO_MANY_TRIES;
        }
        if (current == null || !Security.matches(current, account.password)) {
            account.waitUntil = now + Security.LoginThrottle.delaySecondsAfter(++account.failures) * 1000L;
            return Refusal.WRONG_LOGIN;
        }
        account.failures = 0;
        if (next == null || next.length < PASSWORD_MIN) {
            return Refusal.PASSWORD_TOO_SHORT;
        }
        if (next.length > PASSWORD_MAX) {
            return Refusal.PASSWORD_TOO_LONG;
        }
        Security.PasswordHash before = account.password;
        account.password = Security.hash(next, iterations, random);
        if (!save()) {
            account.password = before;
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    // ------------------------------------------------------------------ the daily challenge

    /**
     * Keeps a finished daily challenge of today for the player of a visit. The first finished challenge of a day
     * gives {@link DailyChallenge#COINS} coins; a later try only counts if it took fewer rolls.
     *
     * @param token the key of the visit
     * @param rolls the rolls the try took
     * @return the coins this try gave, or empty if the key is unknown or the rolls are no possible result
     */
    public synchronized Optional<Integer> challengeDone(String token, int rolls) {
        Account account = visits.get(token);
        if (account == null || rolls < 0 || rolls > DailyChallenge.ROLL_LIMIT) {
            return Optional.empty();
        }
        LocalDate today = today();
        Integer before = account.challenges.get(today);
        int coins = 0;
        if (before == null) {
            coins = DailyChallenge.COINS;
            account.coins += coins;
            account.ledger += coins;
            if (!save()) {
                account.coins -= coins;
                account.ledger -= coins;
                return Optional.empty();
            }
        }
        if (before == null || rolls < before) {
            account.challenges.put(today, rolls);
            while (account.challenges.size() > CHALLENGE_DAYS_KEPT) {
                account.challenges.remove(account.challenges.keySet().iterator().next());
            }
            try {
                Files.writeString(challengesFile, account.name + "|" + today + "|" + rolls + System.lineSeparator(),
                        StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (IOException | RuntimeException e) {
                // The coins were saved; only the list of the day misses this try after a new start.
            }
        }
        return Optional.of(coins);
    }

    /**
     * The daily challenge of today or of yesterday: the best tries of everybody, and for the player who asks the own
     * best try, the days in a row and the week.
     *
     * @param token    the key of the visit of the player who asks, or {@code null} for a guest
     * @param daysBack 0 for today, 1 for yesterday
     * @param most     how many of the best tries to list
     * @return the challenge of that day
     */
    public synchronized ChallengeDay challengeDay(String token, int daysBack, int most) {
        LocalDate today = today();
        LocalDate day = today.minusDays(Math.max(0, Math.min(1, daysBack)));
        List<ChallengeRow> rows = new ArrayList<>();
        for (Account account : accounts.values()) {
            Integer rolls = account.challenges.get(day);
            if (rolls != null) {
                rows.add(new ChallengeRow(account.name, account.color, rolls));
            }
        }
        rows.sort(java.util.Comparator.comparingInt(ChallengeRow::rolls)
                .thenComparing(ChallengeRow::name, String.CASE_INSENSITIVE_ORDER));
        Account asking = token == null ? null : visits.get(token);
        int mine = -1;
        int streak = 0;
        List<Boolean> week = new ArrayList<>();
        if (asking != null) {
            mine = asking.challenges.getOrDefault(day, -1);
            LocalDate each = asking.challenges.containsKey(today) ? today : today.minusDays(1);
            while (asking.challenges.containsKey(each)) {
                streak++;
                each = each.minusDays(1);
            }
            for (int back = 6; back >= 0; back--) {
                week.add(asking.challenges.containsKey(today.minusDays(back)));
            }
        }
        return new ChallengeDay(rows.subList(0, Math.min(Math.max(0, most), rows.size())), mine, streak, week);
    }

    // ------------------------------------------------------------------ the shop

    /**
     * Buys a thing of the shop with the coins of the player. The price is the shop's own.
     *
     * @param token the key of the visit
     * @param id    the short name of the thing
     * @return why the server refused, or {@code null} if the player owns the thing now
     */
    public synchronized Refusal buy(String token, String id) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Optional<Shop.Item> item = Shop.find(id);
        if (item.isEmpty()) {
            return Refusal.UNKNOWN_ITEM;
        }
        if (account.owned.contains(id)) {
            return Refusal.ALREADY_OWNED;
        }
        if (account.coins < item.get().price()) {
            return Refusal.NOT_ENOUGH_COINS;
        }
        account.coins -= item.get().price();
        account.ledger -= item.get().price();
        account.owned.add(id);
        if (!save()) {
            account.coins += item.get().price();
            account.ledger += item.get().price();
            account.owned.remove(id);
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    /**
     * An account whose coins are not what the server gave and took.
     *
     * @param name  the account
     * @param has   the coins the account had
     * @param given the coins the server itself gave it, less what it spent
     */
    public record CoinGap(String name, int has, int given) {
    }

    /**
     * Sets the panther coins of an account. Only the admin of the game is let through to this, by the server: it
     * is how the admin tries out the Panther Shop. The server's own book takes the same number, so the coins stay
     * in order with it.
     *
     * @param name  the name of the account
     * @param coins the new number of coins, from 0 to {@value #MOST_COINS_SET}
     * @return {@code true} if the account has these coins now; {@code false} for an unknown account, a number
     *         outside the limits, or a file that could not be saved
     */
    public synchronized boolean setCoins(String name, int coins) {
        Account account = name == null ? null : accounts.get(key(name));
        if (account == null || coins < 0 || coins > MOST_COINS_SET) {
            return false;
        }
        int before = account.coins;
        int book = account.ledger;
        account.coins = coins;
        account.ledger = coins;
        if (!save()) {
            account.coins = before;
            account.ledger = book;
            return false;
        }
        return true;
    }

    /** The most coins the admin can set for an account. */
    public static final int MOST_COINS_SET = 999_999;

    /**
     * Checks the coins of every account against the server's own book. Every coin is given and taken by the server
     * itself, so the two numbers are always the same; where they are not, the coins go back to what the server
     * gave and the account is named.
     *
     * @return the accounts whose coins were not what the server gave; empty when all is in order
     */
    public synchronized List<CoinGap> settleCoins() {
        List<CoinGap> gaps = new ArrayList<>();
        for (Account account : accounts.values()) {
            if (account.coins != account.ledger) {
                gaps.add(new CoinGap(account.name, account.coins, account.ledger));
                account.coins = account.ledger;
            }
        }
        if (!gaps.isEmpty()) {
            save();
        }
        return gaps;
    }

    /**
     * A profile as the Players page of the admin lists it.
     *
     * @param name     the name of the profile
     * @param color    the color of its panther, as RGB
     * @param level    its level
     * @param games    how many games gave it a reward
     * @param wins     how many of them it won
     * @param coins    its coins
     * @param joined   the day it was made
     * @param presence where the player is now
     */
    public record Managed(String name, int color, int level, int games, int wins, int coins, LocalDate joined,
                          Presence presence) {
    }

    /**
     * @return every profile, by name, for the Players page of the admin
     */
    public synchronized List<Managed> everyone() {
        List<Managed> all = new ArrayList<>();
        for (Account account : accounts.values()) {
            all.add(new Managed(account.name, account.color, profileOf(account).level(), account.played, account.wins,
                    account.coins, account.joined, presenceOf(account)));
        }
        all.sort(java.util.Comparator.comparing(each -> each.name().toLowerCase(java.util.Locale.ROOT)));
        return all;
    }

    /**
     * @param name the name of a profile
     * @return the games that profile played, oldest first; empty if there is no such profile
     */
    public synchronized Optional<List<PlayedGame>> gamesOf(String name) {
        Account account = accounts.get(key(name));
        return account == null ? Optional.empty() : Optional.of(List.copyOf(account.games));
    }

    /**
     * @param name the name of an account
     * @return the color of that player's panther as RGB; empty if no account has this name
     */
    public synchronized Optional<Integer> colorOf(String name) {
        return Optional.ofNullable(name == null ? null : accounts.get(key(name))).map(account -> account.color);
    }

    /**
     * @param token the key of a visit
     * @return the name of the player of that visit, if the visit is known
     */
    public synchronized Optional<String> nameOf(String token) {
        return Optional.ofNullable(token == null ? null : visits.get(token)).map(account -> account.name);
    }

    /**
     * Gives a player a prize the server decided on, such as the prize of the champion of an online tournament: coins
     * and a thing of the shop. A thing the player owns already is not given twice; the coins are.
     *
     * @param name  the name of the player
     * @param coins the coins of the prize
     * @param item  the short name of the thing of the shop, or {@code null} for coins only
     * @return {@code true} if the prize was given and saved
     */
    public synchronized boolean prize(String name, int coins, String item) {
        Account account = name == null ? null : accounts.get(key(name));
        if (account == null || coins < 0) {
            return false;
        }
        boolean added = item != null && Shop.find(item).isPresent() && !account.owned.contains(item);
        account.coins += coins;
        account.ledger += coins;
        if (added) {
            account.owned.add(item);
        }
        if (!save()) {
            account.coins -= coins;
            account.ledger -= coins;
            if (added) {
                account.owned.remove(item);
            }
            return false;
        }
        return true;
    }

    /**
     * Makes a thing the player owns the look of the profile, or takes it off again. Only one thing is the look of
     * the profile; where the things in use also show in a match ({@link Shop#IN_MATCH}), one thing of each kind
     * can be in use.
     *
     * @param token the key of the visit
     * @param id    the short name of the thing
     * @param on    {@code true} to put it in use, {@code false} to take it out of use
     * @return why the server refused, or {@code null} if it was done
     */
    public synchronized Refusal use(String token, String id, boolean on) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Optional<Shop.Item> item = Shop.find(id);
        if (item.isEmpty() || !item.get().isWorn()) {
            return Refusal.UNKNOWN_ITEM;
        }
        if (!account.owned.contains(id)) {
            return Refusal.NOT_OWNED;
        }
        Set<String> before = new java.util.LinkedHashSet<>(account.using);
        account.using.removeIf(other -> !Shop.IN_MATCH || Shop.find(other)
                .map(o -> o.category() == item.get().category()).orElse(true));
        if (on) {
            account.using.add(id);
        }
        if (!save()) {
            account.using.clear();
            account.using.addAll(before);
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    // ------------------------------------------------------------------ friends

    /**
     * The game says that the player is still there and where: in the menu, in a room or in a game.
     *
     * @param token    the key of the visit
     * @param presence where the player is; {@link Presence#OFFLINE} counts as the menu
     * @param level    the level of the game the player plays, or {@code null}
     * @return how many requests and invitations wait for the player, or empty if the key is unknown
     */
    public synchronized Optional<int[]> touch(String token, Presence presence, Game.Level level) {
        Account account = visits.get(token);
        if (account == null) {
            return Optional.empty();
        }
        account.lastSeen = clock.millis();
        account.presence = presence == null || presence == Presence.OFFLINE ? Presence.MENU : presence;
        account.playing = account.presence == Presence.GAME ? level : null;
        return Optional.of(new int[]{account.requests.size(), invitesOf(account).size()});
    }

    private Presence presenceOf(Account account) {
        return account.visitsOpen > 0 && clock.millis() - account.lastSeen <= ONLINE_SECONDS * 1000L
                ? account.presence : Presence.OFFLINE;
    }

    private List<Invite> invitesOf(Account account) {
        long now = clock.millis();
        account.invitations.removeIf(invitation -> now - invitation.at() > INVITE_SECONDS * 1000L
                || !account.friends.contains(invitation.from().name));
        List<Invite> invites = new ArrayList<>();
        for (int i = account.invitations.size() - 1; i >= 0; i--) {
            Invitation invitation = account.invitations.get(i);
            invites.add(new Invite(invitation.from().name, invitation.from().color, invitation.code(),
                    invitation.level(), invitation.players(), invitation.size()));
        }
        return invites;
    }

    /**
     * @param token the key of a visit
     * @return the friends of the player with where they are, the requests and the invitations; empty if the key is
     *         unknown
     */
    public synchronized Optional<Friends> friends(String token) {
        Account account = visits.get(token);
        if (account == null) {
            return Optional.empty();
        }
        List<Friend> friends = new ArrayList<>();
        for (String name : account.friends) {
            Account friend = accounts.get(key(name));
            if (friend != null) {
                Presence presence = presenceOf(friend);
                friends.add(new Friend(friend.name, friend.color, presence,
                        presence == Presence.GAME ? friend.playing : null));
            }
        }
        // Friends who are online come first; among them and among the others the order of becoming friends stays.
        friends.sort(java.util.Comparator.comparing(friend -> friend.presence() == Presence.OFFLINE));
        return Optional.of(new Friends(friends, account.requests, invitesOf(account)));
    }

    /**
     * Finds a friend of the player of a visit, for the chat between friends.
     *
     * @param token the key of the visit
     * @param name  the name of the other player
     * @return the name of the player of the visit and the name of the friend, both as the accounts keep them; empty
     *         if the key is unknown or the two are not friends
     */
    public synchronized Optional<String[]> friendPair(String token, String name) {
        Account account = visits.get(token);
        Account other = accounts.get(key(name));
        if (account == null || other == null || !account.friends.contains(other.name)) {
            return Optional.empty();
        }
        return Optional.of(new String[]{account.name, other.name});
    }

    /**
     * @param token the key of a visit
     * @return the names of the friends of the player; empty for an unknown key
     */
    public synchronized List<String> friendNames(String token) {
        Account account = visits.get(token);
        return account == null ? List.of() : List.copyOf(account.friends);
    }

    /**
     * Asks another player to be a friend. If that player has asked first, the two are friends at once.
     *
     * @param token the key of the visit
     * @param name  the name of the other player
     * @return why the server refused, or {@code null} if the request was sent or the two are friends now
     */
    public synchronized Refusal askFriend(String token, String name) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Account other = accounts.get(key(name));
        if (other == null) {
            return Refusal.UNKNOWN_PLAYER;
        }
        if (other == account) {
            return Refusal.YOURSELF;
        }
        if (account.friends.contains(other.name)) {
            return Refusal.ALREADY_FRIENDS;
        }
        if (account.friends.size() >= MOST_FRIENDS || other.friends.size() >= MOST_FRIENDS) {
            return Refusal.TOO_MANY_FRIENDS;
        }
        if (account.requests.contains(other.name)) {
            // The other one asked first: asking back is the same as accepting.
            return answerFriend(token, other.name, true);
        }
        if (other.requests.contains(account.name)) {
            return Refusal.ALREADY_ASKED;
        }
        other.requests.add(account.name);
        if (!save()) {
            other.requests.remove(account.name);
            return Refusal.NOT_SAVED;
        }
        return null;
    }

    /**
     * Answers a request to be friends.
     *
     * @param token  the key of the visit
     * @param name   the name of the player who asked
     * @param accept {@code true} to become friends, {@code false} to say no
     * @return why the server refused, or {@code null} if the answer was kept
     */
    public synchronized Refusal answerFriend(String token, String name, boolean accept) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Account other = accounts.get(key(name));
        if (other == null || !account.requests.contains(other.name)) {
            return Refusal.UNKNOWN_PLAYER;
        }
        if (accept && (account.friends.size() >= MOST_FRIENDS || other.friends.size() >= MOST_FRIENDS)) {
            return Refusal.TOO_MANY_FRIENDS;
        }
        account.requests.remove(other.name);
        other.requests.remove(account.name);
        if (accept) {
            account.friends.add(other.name);
            other.friends.add(account.name);
        }
        return save() ? null : Refusal.NOT_SAVED;
    }

    /**
     * Invites a friend to an online room. A newer invitation of the same player replaces the older one.
     *
     * @param token   the key of the visit
     * @param name    the name of the friend
     * @param code    the code of the room
     * @param level   the level of the room
     * @param players how many players are in the room
     * @param size    how many players the room can hold
     * @return why the server refused, or {@code null} if the invitation waits for the friend
     */
    public synchronized Refusal invite(String token, String name, String code, Game.Level level, int players,
                                       int size) {
        Account account = visits.get(token);
        if (account == null) {
            return Refusal.NOT_LOGGED_IN;
        }
        Account friend = accounts.get(key(name));
        if (friend == null || !account.friends.contains(friend.name)) {
            return Refusal.NOT_FRIENDS;
        }
        friend.invitations.removeIf(invitation -> invitation.from() == account);
        friend.invitations.add(new Invitation(account, code == null ? "" : code.strip(), level,
                Math.max(1, Math.min(4, players)), Math.max(2, Math.min(4, size)), clock.millis()));
        return null;
    }

    /**
     * Takes an invitation away: the player joined the room or chose Later.
     *
     * @param token the key of the visit
     * @param from  the name of the friend who invited
     */
    public synchronized void dropInvite(String token, String from) {
        Account account = visits.get(token);
        if (account != null) {
            account.invitations.removeIf(invitation -> key(invitation.from().name).equals(key(from)));
        }
    }

    /**
     * @param most how many rows at most
     * @return the players with the most experience points, the first one on top; players who have not played yet are
     *         left out
     */
    public synchronized List<Standing> leaderboard(int most) {
        return leaderboard(null, Board.EVERYBODY, most);
    }

    /**
     * The online leaderboard of all time.
     *
     * @param token the key of the visit of the player who asks; needed for the friends, otherwise it may be
     *              {@code null}
     * @param board which players to list
     * @param most  how many rows at most
     * @return the players, the one with the most experience points on top
     */
    public synchronized List<Standing> leaderboard(String token, Board board, int most) {
        return leaderboard(token, board, Period.ALL, most);
    }

    /**
     * The online leaderboard.
     *
     * @param token  the key of the visit of the player who asks; needed for the friends, otherwise it may be
     *               {@code null}
     * @param board  which players to list
     * @param period the time that counts
     * @param most   how many rows at most
     * @return the players, the one with the most experience points on top. Everybody: the players who have played.
     *         Friends: the player and the friends. All time: all the points, wins and games. A week, a month or a
     *         year: the players who played in those days, with the points, wins and games of those days (the points
     *         by the table of places and right answers).
     */
    public synchronized List<Standing> leaderboard(String token, Board board, Period period, int most) {
        return leaderboard(token, board, period, most, true);
    }

    /**
     * The leaderboard with or without the additional game modes.
     *
     * @param token      the visit of the player who asks, or {@code null}
     * @param board      which players to list
     * @param period     the time that counts
     * @param most       how many rows at most
     * @param additional {@code true} to count every game; {@code false} to count only the classic games, every
     *                   player for themselves: then the points, wins and games are those of the classic games the
     *                   account still keeps (its last {@value #GAMES_KEPT} games)
     * @return the players, the one with the most experience points on top
     */
    public synchronized List<Standing> leaderboard(String token, Board board, Period period, int most,
                                                   boolean additional) {
        List<Standing> rows = new ArrayList<>();
        Account asking = token == null ? null : visits.get(token);
        boolean friendsOnly = board == Board.FRIENDS;
        Period when = period == null ? Period.ALL : period;
        LocalDate start = today().minusDays(Math.max(0, when.days() - 1));
        for (Account account : accounts.values()) {
            if (friendsOnly && (asking == null || account != asking && !asking.friends.contains(account.name))) {
                continue;
            }
            if (when == Period.ALL && additional) {
                if (friendsOnly || account.played > 0) {
                    rows.add(new Standing(account.name, account.color, account.xp, account.wins, account.played));
                }
                continue;
            }
            int xp = 0;
            int wins = 0;
            int games = 0;
            for (PlayedGame game : account.games) {
                if (!additional && game.mode() != PlayedGame.Mode.CLASSIC) {
                    continue;
                }
                if (when == Period.ALL || !game.day().isBefore(start)) {
                    xp += rewardFor(game, false).xp();
                    wins += game.won() ? 1 : 0;
                    games++;
                }
            }
            if (games > 0 || friendsOnly && when == Period.ALL) {
                rows.add(new Standing(account.name, account.color, xp, wins, games));
            }
        }
        rows.sort(java.util.Comparator.comparingInt(Standing::xp).reversed()
                .thenComparing(java.util.Comparator.comparingInt(Standing::wins).reversed())
                .thenComparing(Standing::name, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(rows.subList(0, Math.min(Math.max(0, most), rows.size())));
    }

    // ------------------------------------------------------------------ rewards

    /**
     * The reward of a finished game, by the table of the server: experience points and coins for the place, experience
     * points for right answers, half of both against computer opponents, and extra coins for the first game of the
     * day.
     *
     * @param result      the game as the player played it
     * @param firstOfDay  {@code true} if it is the player's first rewarded game of the day
     * @return the reward, without the coins of achievements
     */
    public static Reward rewardFor(PlayedGame result, boolean firstOfDay) {
        int place = Math.max(1, Math.min(PLACE_XP.length, result.place()));
        int xp = PLACE_XP[place - 1] + ANSWER_XP * Math.max(0, Math.min(ANSWERS_THAT_COUNT, result.rightAnswers()));
        int coins = PLACE_COINS[place - 1];
        if (result.withComputer()) {
            xp /= 2;
            coins /= 2;
        }
        return new Reward(xp, coins + (firstOfDay ? DAILY_COINS : 0));
    }

    /**
     * Keeps a finished game for the player of a visit, gives its reward and saves both. The day of the game is the
     * server's own day. An achievement the game unlocks gives {@link #ACHIEVEMENT_COINS} coins more.
     *
     * @param token  the key of the visit
     * @param played the game as the player played it
     * @return the reward; no points and no coins once the day's rewarded games are used up; empty if the key is
     *         unknown or the accounts could not be saved
     */
    public synchronized Optional<Reward> reward(String token, PlayedGame played) {
        Account account = visits.get(token);
        if (account == null) {
            return Optional.empty();
        }
        LocalDate today = today();
        if (!today.equals(account.rewardDay)) {
            account.rewardDay = today;
            account.rewardsToday = 0;
        }
        if (account.rewardsToday >= REWARDED_GAMES_A_DAY) {
            return Optional.of(new Reward(0, 0));
        }
        PlayedGame game = played.on(today);
        Set<Achievements.Achievement> before = PlayedGame.achievements(account.games);
        account.games.add(game);
        while (account.games.size() > GAMES_KEPT) {
            account.games.remove(0);
        }
        Set<Achievements.Achievement> unlocked = EnumSet.noneOf(Achievements.Achievement.class);
        unlocked.addAll(PlayedGame.achievements(account.games));
        unlocked.removeAll(before);
        unlocked.removeAll(account.achievements);
        account.achievements.addAll(unlocked);
        Reward place = rewardFor(game, account.rewardsToday == 0);
        Reward reward = new Reward(place.xp(), place.coins() + ACHIEVEMENT_COINS * unlocked.size(), unlocked);
        account.rewardsToday++;
        account.xp += reward.xp();
        account.coins += reward.coins();
        account.ledger += reward.coins();
        account.played++;
        if (game.won()) {
            account.wins++;
        }
        if (!save()) {
            return Optional.empty();
        }
        appendGame(account, game);
        return Optional.of(reward);
    }

    /**
     * @param token the key of a visit
     * @return the games the player of that visit played, oldest first, or empty if the key is unknown
     */
    public synchronized Optional<List<PlayedGame>> games(String token) {
        return Optional.ofNullable(visits.get(token)).map(account -> List.copyOf(account.games));
    }

    /**
     * @param token the key of a visit
     * @return the achievements of the player of that visit in the order they were unlocked, or empty if the key is
     *         unknown
     */
    public synchronized Optional<List<Achievements.Achievement>> achievements(String token) {
        return Optional.ofNullable(visits.get(token)).map(account -> List.copyOf(account.achievements));
    }

    // ------------------------------------------------------------------ the file

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\\|", -1);
                // The picture of the profile is the 18th part and the book of the coins the 19th; a line of an
                // older server has fewer parts.
                if (parts.length < 17 || parts.length > 19) {
                    continue;
                }
                try {
                    Account account = new Account();
                    account.name = parts[0];
                    account.password = new Security.PasswordHash(HexFormat.of().parseHex(parts[1]),
                            HexFormat.of().parseHex(parts[2]), Integer.parseInt(parts[3]));
                    account.xp = Integer.parseInt(parts[4]);
                    account.coins = Integer.parseInt(parts[5]);
                    account.played = Integer.parseInt(parts[6]);
                    account.wins = Integer.parseInt(parts[7]);
                    account.joined = LocalDate.parse(parts[8]);
                    if (!parts[9].isEmpty()) {
                        account.friends.addAll(List.of(parts[9].split(",")));
                    }
                    account.rewardDay = parts[10].isEmpty() ? null : LocalDate.parse(parts[10]);
                    account.rewardsToday = Integer.parseInt(parts[11]);
                    for (String achievement : parts[12].split(",")) {
                        if (!achievement.isEmpty()) {
                            account.achievements.add(Achievements.Achievement.valueOf(achievement));
                        }
                    }
                    account.color = Integer.parseInt(parts[13], 16);
                    if (!parts[14].isEmpty()) {
                        account.requests.addAll(List.of(parts[14].split(",")));
                    }
                    if (!parts[15].isEmpty()) {
                        account.owned.addAll(List.of(parts[15].split(",")));
                    }
                    if (!parts[16].isEmpty()) {
                        account.using.addAll(List.of(parts[16].split(",")));
                    }
                    if (parts.length > 17 && !parts[17].isEmpty()) {
                        account.picture = Picture.valueOf(parts[17]);
                    }
                    // An account of an older server starts its book with the coins it has.
                    account.ledger = parts.length > 18 && !parts[18].isEmpty() ? Integer.parseInt(parts[18])
                            : account.coins;
                    accounts.put(key(account.name), account);
                } catch (RuntimeException e) {
                    // A damaged line: the other accounts are still read.
                }
            }
        } catch (IOException e) {
            // A file that cannot be read leaves the server without accounts until it can be written again.
        }
        loadGames();
        loadChallenges();
    }

    /**
     * Reads the games of the accounts: every line is the name of an account and one game.
     */
    private void loadGames() {
        if (!Files.exists(gamesFile)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(gamesFile, StandardCharsets.UTF_8)) {
                int bar = line.indexOf('|');
                Account account = bar < 0 ? null : accounts.get(key(line.substring(0, bar)));
                if (account != null) {
                    PlayedGame.decode(line.substring(bar + 1)).ifPresent(account.games::add);
                }
            }
            for (Account account : accounts.values()) {
                while (account.games.size() > GAMES_KEPT) {
                    account.games.remove(0);
                }
            }
        } catch (IOException e) {
            // Without the file of games the accounts still work; the reports start empty.
        }
    }

    /**
     * Reads the daily challenges of the accounts: every line is the name of an account, a day and the rolls of a
     * try; a later line of the same day is the better try.
     */
    private void loadChallenges() {
        if (!Files.exists(challengesFile)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(challengesFile, StandardCharsets.UTF_8)) {
                String[] parts = line.split("\\|");
                Account account = parts.length == 3 ? accounts.get(key(parts[0])) : null;
                if (account == null) {
                    continue;
                }
                try {
                    account.challenges.merge(LocalDate.parse(parts[1]), Integer.parseInt(parts[2]), Math::min);
                } catch (RuntimeException e) {
                    // A damaged line is left out.
                }
            }
            for (Account account : accounts.values()) {
                while (account.challenges.size() > CHALLENGE_DAYS_KEPT) {
                    account.challenges.remove(account.challenges.keySet().iterator().next());
                }
            }
        } catch (IOException e) {
            // Without the file the challenges start empty.
        }
    }

    /**
     * Adds one game to the end of the file of games. A game that cannot be written is still counted in the account.
     */
    private void appendGame(Account account, PlayedGame game) {
        try {
            Files.writeString(gamesFile, account.name + "|" + game.encode() + System.lineSeparator(),
                    StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            // The account itself was saved; only the report misses this game after a new start.
        }
    }

    /**
     * Writes all accounts to a new file and puts it in the place of the old one, so a crash in the middle never
     * leaves half a file.
     */
    private boolean save() {
        List<String> lines = new ArrayList<>();
        for (Account account : accounts.values()) {
            lines.add(String.join("|", account.name, HexFormat.of().formatHex(account.password.salt()),
                    HexFormat.of().formatHex(account.password.hash()), Integer.toString(account.password.iterations()),
                    Integer.toString(account.xp), Integer.toString(account.coins), Integer.toString(account.played),
                    Integer.toString(account.wins), account.joined.toString(), String.join(",", account.friends),
                    account.rewardDay == null ? "" : account.rewardDay.toString(),
                    Integer.toString(account.rewardsToday),
                    String.join(",", account.achievements.stream().map(Enum::name).toList()),
                    String.format("%06X", account.color), String.join(",", account.requests),
                    String.join(",", account.owned), String.join(",", account.using), account.picture.name(),
                    Integer.toString(account.ledger)));
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path fresh = file.resolveSibling(FILE + ".new");
            Files.write(fresh, lines, StandardCharsets.UTF_8);
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
