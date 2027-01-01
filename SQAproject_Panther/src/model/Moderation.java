package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * What the Panther server keeps for the admin about the behaviour of the players:
 * <ul>
 *     <li>the reports the players send: a report of a player with its reason, or a report of a bug;</li>
 *     <li>the cases of the checker: things the server itself saw in a game. A thing that cannot happen in an honest
 *         game is sure at 100%, and the player is banned for {@link #CHECKER_BAN} by the checker itself; luck that
 *         is only very unlikely is sure at less than 100% and is never banned by the checker: the admin decides;</li>
 *     <li>the bans: one ban a player at a time, with the moment it ends, or without an end;</li>
 *     <li>how often a player left games in a row: the third time brings a short ban, longer each time.</li>
 * </ul>
 * Everything is kept in the file {@code moderation.txt} of the data folder of the accounts, one line a record; the
 * log of a game and the picture of a bug report are files of their own beside it. A file that cannot be read is
 * ignored: the server then starts with nothing.
 */
public final class Moderation {

    /** What a case is. */
    public enum Kind {
        /** A player reported another player. */
        PLAYER,
        /** A player reported a bug. */
        BUG,
        /** The checker of the server saw something. */
        CHECKER
    }

    /** Why a player was reported, or what the checker saw. */
    public enum Reason {
        /** Reported: cheating. */
        CHEATING,
        /** Reported: stalling. */
        STALLING,
        /** Reported: a bad name. */
        BAD_NAME,
        /** Reported: something else. */
        OTHER,
        /** A bug report has no reason. */
        NONE,
        /** Checker: the game of the player showed a board or a die the server never gave. */
        IMPOSSIBLE_STATE,
        /** Checker: the player sent a step the game does not allow at that moment. */
        NOT_ALLOWED,
        /** Checker: the player sent a step for a player who is not theirs to play. */
        OUT_OF_TURN,
        /** Checker: the account has coins the server never gave. */
        COINS,
        /** Checker: far more sixes than luck gives. */
        LUCK,
        /** Checker: the player wrote bad words in a chat again and again. */
        BAD_WORDS;

        /**
         * @return {@code true} for the reasons a player can choose in a report
         */
        public boolean isReported() {
            return ordinal() <= OTHER.ordinal();
        }
    }

    /** Where a case stands. */
    public enum State {
        /** Nobody decided yet. */
        OPEN,
        /** The player of the case is banned, by the checker or by the admin. */
        BANNED,
        /** The admin put the case aside. */
        DISMISSED,
        /** The ban of the case was lifted by the admin. */
        LIFTED
    }

    /**
     * A report or a case of the checker.
     *
     * @param id      its number
     * @param kind    what it is
     * @param time    when it came, in milliseconds
     * @param from    who sent it: the name of a player, or an empty text for the checker
     * @param about   the player it is about; an empty text for a bug
     * @param reason  why
     * @param words   what the sender wrote; for the checker the numbers of the proof, with {@code |} between them
     * @param sure    how sure the checker is, from 0 to 1; 0 for a report
     * @param room    the room or the game it happened in; may be empty
     * @param hasLog  {@code true} if the moves of the game are kept with it
     * @param picture {@code true} if a picture of the screen is kept with it
     * @param state   where it stands
     */
    public record Case(int id, Kind kind, long time, String from, String about, Reason reason, String words,
                       double sure, String room, boolean hasLog, boolean picture, State state) {
    }

    /**
     * A ban.
     *
     * @param name  the banned player
     * @param until when it ends, in milliseconds; {@link Long#MAX_VALUE} for a ban without an end
     * @param by    who banned: {@code admin}, {@code checker} or {@code leaving}
     * @param since when it began, in milliseconds
     */
    public record Ban(String name, long until, String by, long since) {

        /**
         * @return {@code true} for a ban without an end
         */
        public boolean isPermanent() {
            return until == Long.MAX_VALUE;
        }
    }

    /** How long the checker bans by itself when it is sure at 100%. */
    public static final Duration CHECKER_BAN = Duration.ofDays(3);
    /** The lengths the admin can ban for, in days; 0 stands for a ban without an end. */
    public static final List<Integer> BAN_DAYS = List.of(1, 3, 7, 90, 270, 365, 0);
    /** How many games in a row a player may leave before the next one brings a ban. */
    public static final int LEAVES_ALLOWED = 2;
    /** The bans for leaving games, one after the other: an hour, three hours, then three days each time. */
    public static final List<Duration> LEAVING_BANS = List.of(Duration.ofHours(1), Duration.ofHours(3),
            Duration.ofDays(3));
    /** The fewest rolls before the checker looks at the luck of a player. */
    public static final int LUCK_ROLLS_MIN = 30;
    /** Luck rarer than once in this many honest players becomes a case for the admin. */
    public static final int LUCK_ONCE_IN = 200;
    /** The longest text of what a sender wrote that is kept. */
    public static final int WORDS_MAX = 300;
    /** The most bytes of a game log or a picture that are kept with one case. */
    public static final int ATTACHMENT_MAX = 600_000;
    /** The most cases that are kept; the oldest decided ones make room. */
    static final int CASES_MAX = 500;

    static final String FILE = "moderation.txt";
    private static final String ATTACHMENTS = "moderation";

    private final Path folder;
    private final Clock clock;
    private final List<Case> cases = new ArrayList<>();
    private final Map<String, Ban> bans = new LinkedHashMap<>();
    /** How many games in a row each player left, how many leaving bans the player had, and how many games the
     *  player left in all: count, step, all. */
    private final Map<String, int[]> leaving = new LinkedHashMap<>();
    /** The rolls and the sixes of each player over all the games the server followed: rolls, sixes. */
    private final Map<String, int[]> dice = new LinkedHashMap<>();
    private int nextId = 1;

    /**
     * Opens what is kept in a data folder.
     *
     * @param folder the data folder of the accounts
     */
    public Moderation(Path folder) {
        this(folder, Clock.systemUTC());
    }

    /**
     * @param folder the data folder of the accounts
     * @param clock  tells the time
     */
    public Moderation(Path folder, Clock clock) {
        this.folder = Objects.requireNonNull(folder);
        this.clock = Objects.requireNonNull(clock);
        load();
    }

    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ reports

    /**
     * A player reports another player.
     *
     * @param from   the name of the sender
     * @param about  the name of the reported player
     * @param reason why; one of the reasons a player can choose
     * @param words  what the sender wrote; may be empty
     * @param room   the room it happened in; may be empty
     * @param log    the moves of the game as the server saw them, or {@code null}
     * @return the case
     * @throws IllegalArgumentException if the reason is not one a player can choose, or nobody is reported
     */
    public synchronized Case report(String from, String about, Reason reason, String words, String room, String log) {
        if (!reason.isReported() || about == null || about.isBlank()) {
            throw new IllegalArgumentException("Not a report of a player");
        }
        return add(Kind.PLAYER, from, about.strip(), reason, words, 0, room, log, null, State.OPEN);
    }

    /**
     * A player reports a bug.
     *
     * @param from    the name of the sender, or an empty text for a guest
     * @param words   what went wrong, with what the game added by itself
     * @param picture the picture of the game window as JPEG bytes, or {@code null}
     * @return the case
     */
    public synchronized Case bug(String from, String words, byte[] picture) {
        return add(Kind.BUG, from, "", Reason.NONE, words, 0, "", null, picture, State.OPEN);
    }

    /**
     * The checker saw something. When it is sure at 100% the player is banned for {@link #CHECKER_BAN} at once,
     * unless a longer ban runs already; below 100% the case waits for the admin.
     *
     * @param about  the player; an account name
     * @param reason what was seen
     * @param proof  the numbers of the proof, with {@code |} between them
     * @param sure   how sure, from 0 to 1
     * @param room   the room or the game it was seen in
     * @param log    the moves of the game, or {@code null}
     * @return the case
     */
    public synchronized Case finding(String about, Reason reason, String proof, double sure, String room,
                                     String log) {
        boolean certain = sure >= 1;
        if (certain) {
            long until = clock.millis() + CHECKER_BAN.toMillis();
            Ban running = bans.get(key(about));
            if (running == null || running.until() < until) {
                bans.put(key(about), new Ban(about, until, "checker", clock.millis()));
            }
        }
        return add(Kind.CHECKER, "", about, reason, proof, Math.max(0, Math.min(1, sure)), room, log, null,
                certain ? State.BANNED : State.OPEN);
    }

    /**
     * The checker saw something that cannot happen in an honest game, on the computer of a player without a
     * profile. A guest cannot be banned, so the case waits for the admin.
     *
     * @param name   the name the guest played with
     * @param reason what was seen
     * @param proof  the numbers of the proof
     * @param room   the room it was seen in
     * @param log    the moves of the game, or {@code null}
     * @return the case
     */
    public synchronized Case findingAboutGuest(String name, Reason reason, String proof, String room, String log) {
        return add(Kind.CHECKER, "", name, reason, proof, 1, room, log, null, State.OPEN);
    }

    private Case add(Kind kind, String from, String about, Reason reason, String words, double sure, String room,
                     String log, byte[] picture, State state) {
        String kept = words == null ? "" : words.strip();
        if (kept.length() > WORDS_MAX) {
            kept = kept.substring(0, WORDS_MAX);
        }
        int id = nextId++;
        boolean hasLog = log != null && !log.isBlank() && writeAttachment(id + ".log",
                log.getBytes(StandardCharsets.UTF_8));
        boolean hasPicture = picture != null && picture.length > 0 && writeAttachment(id + ".jpg", picture);
        Case made = new Case(id, kind, clock.millis(), from == null ? "" : from.strip(), about, reason, kept, sure,
                room == null ? "" : room.strip(), hasLog, hasPicture, state);
        cases.add(made);
        // The oldest cases that were decided make room for new ones.
        for (int i = 0; cases.size() > CASES_MAX && i < cases.size(); ) {
            if (cases.get(i).state() != State.OPEN) {
                cases.remove(i);
            } else {
                i++;
            }
        }
        save();
        return made;
    }

    private boolean writeAttachment(String name, byte[] bytes) {
        if (bytes.length > ATTACHMENT_MAX) {
            return false;
        }
        try {
            Path at = folder.resolve(ATTACHMENTS);
            Files.createDirectories(at);
            Files.write(at.resolve(name), bytes);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @param id the number of a case
     * @return the moves of the game that are kept with it; empty if none are
     */
    public synchronized Optional<String> logOf(int id) {
        try {
            Path at = folder.resolve(ATTACHMENTS).resolve(id + ".log");
            return Files.isRegularFile(at) ? Optional.of(Files.readString(at, StandardCharsets.UTF_8))
                    : Optional.empty();
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * @param id the number of a case
     * @return the picture that is kept with it, as JPEG bytes; empty if none is
     */
    public synchronized Optional<byte[]> pictureOf(int id) {
        try {
            Path at = folder.resolve(ATTACHMENTS).resolve(id + ".jpg");
            return Files.isRegularFile(at) ? Optional.of(Files.readAllBytes(at)) : Optional.empty();
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * @return every case, the newest first
     */
    public synchronized List<Case> cases() {
        return cases.stream().sorted(Comparator.comparingInt(Case::id).reversed()).toList();
    }

    /**
     * @param name a player
     * @return the cases about that player, the newest first
     */
    public synchronized List<Case> casesAbout(String name) {
        return cases().stream().filter(each -> key(each.about()).equals(key(name))).toList();
    }

    // ------------------------------------------------------------------ what the admin decides

    /**
     * Bans a player. A player has one ban at a time: the new one takes the place of the one that runs.
     *
     * @param name the player
     * @param days how many days; 0 for a ban without an end
     * @return the ban
     */
    public synchronized Ban ban(String name, int days) {
        long until = days <= 0 ? Long.MAX_VALUE : clock.millis() + Duration.ofDays(days).toMillis();
        Ban ban = new Ban(name.strip(), until, "admin", clock.millis());
        bans.put(key(name), ban);
        save();
        return ban;
    }

    /**
     * Lifts the ban of a player, if one runs.
     *
     * @param name the player
     */
    public synchronized void lift(String name) {
        bans.remove(key(name));
        save();
    }

    /**
     * Notes what the admin decided about a case.
     *
     * @param id    the number of the case
     * @param state where it stands now
     * @return the case as it stands now; empty if no case has this number
     */
    public synchronized Optional<Case> decide(int id, State state) {
        for (int i = 0; i < cases.size(); i++) {
            Case old = cases.get(i);
            if (old.id() == id) {
                Case now = new Case(old.id(), old.kind(), old.time(), old.from(), old.about(), old.reason(),
                        old.words(), old.sure(), old.room(), old.hasLog(), old.picture(), state);
                cases.set(i, now);
                save();
                return Optional.of(now);
            }
        }
        return Optional.empty();
    }

    /**
     * @param name a player
     * @return the ban that runs for that player now; empty if none does. A ban whose time is over is forgotten
     */
    public synchronized Optional<Ban> banOf(String name) {
        if (name == null) {
            return Optional.empty();
        }
        Ban ban = bans.get(key(name));
        if (ban != null && ban.until() <= clock.millis()) {
            bans.remove(key(name));
            save();
            return Optional.empty();
        }
        return Optional.ofNullable(ban);
    }

    /**
     * @return the bans that run now
     */
    public synchronized List<Ban> bans() {
        List<Ban> running = new ArrayList<>();
        for (Ban ban : List.copyOf(bans.values())) {
            banOf(ban.name()).ifPresent(running::add);
        }
        return running;
    }

    // ------------------------------------------------------------------ leaving games

    /**
     * A player left a game that was not over. After {@link #LEAVES_ALLOWED} games left in a row, the next one
     * brings a ban: the first such ban is an hour, the second three hours, every later one three days.
     *
     * @param name the player; an account name
     * @return the ban this brought; empty if it brought none
     */
    public synchronized Optional<Ban> leftGame(String name) {
        int[] counts = leaving.computeIfAbsent(key(name), k -> new int[3]);
        counts[0]++;
        counts[2]++;
        Optional<Ban> made = Optional.empty();
        if (counts[0] > LEAVES_ALLOWED) {
            Duration length = LEAVING_BANS.get(Math.min(counts[1], LEAVING_BANS.size() - 1));
            long until = clock.millis() + length.toMillis();
            Ban running = bans.get(key(name));
            if (running == null || running.until() < until) {
                Ban ban = new Ban(name.strip(), until, "leaving", clock.millis());
                bans.put(key(name), ban);
                made = Optional.of(ban);
            }
            counts[0] = 0;
            counts[1]++;
        }
        save();
        return made;
    }

    /**
     * @param name a player
     * @return how many games the player left before they were over, in all
     */
    public synchronized int leftInAll(String name) {
        int[] counts = leaving.get(key(name));
        return counts == null ? 0 : counts[2];
    }

    /**
     * A player stayed in a game to its end: the games left in a row start from zero again.
     *
     * @param name the player
     */
    public synchronized void stayedToTheEnd(String name) {
        int[] counts = leaving.get(key(name));
        if (counts != null && counts[0] != 0) {
            counts[0] = 0;
            save();
        }
    }

    // ------------------------------------------------------------------ luck

    /**
     * Adds the rolls of a game to the rolls of a player and looks at the luck over all of that player's games. Luck
     * rarer than once in {@link #LUCK_ONCE_IN} honest players becomes a case for the admin, sure at 100% minus that
     * chance; it never bans by itself. A player with an open case of luck gets no second one.
     *
     * @param name  the player; an account name
     * @param rolls how often the player rolled in the game
     * @param sixes how many of the rolls were a six
     * @param room  the room of the game
     * @param log   the moves of the game, or {@code null}
     * @return the case this made; empty if it made none
     */
    public synchronized Optional<Case> rolled(String name, int rolls, int sixes, String room, String log) {
        if (rolls <= 0) {
            return Optional.empty();
        }
        int[] all = dice.computeIfAbsent(key(name), k -> new int[2]);
        all[0] += rolls;
        all[1] += sixes;
        save();
        double chance = chanceOfSixes(all[1], all[0]);
        boolean open = cases.stream().anyMatch(each -> each.reason() == Reason.LUCK && each.state() == State.OPEN
                && key(each.about()).equals(key(name)));
        if (all[0] < LUCK_ROLLS_MIN || chance * LUCK_ONCE_IN >= 1 || open) {
            return Optional.empty();
        }
        long onceIn = Math.round(1 / Math.max(chance, 1e-12));
        return Optional.of(finding(name, Reason.LUCK, all[1] + "|" + all[0] + "|" + onceIn, 1 - chance, room, log));
    }

    /**
     * @param sixes how many sixes
     * @param rolls in how many rolls of a fair die
     * @return the chance that an honest player rolls at least that many sixes, from 0 to 1
     */
    public static double chanceOfSixes(int sixes, int rolls) {
        if (sixes <= 0) {
            return 1;
        }
        if (sixes > rolls) {
            return 0;
        }
        // The chance of exactly k sixes, from k = 0 up; the tail is what is left of one.
        double exactly = Math.pow(5.0 / 6, rolls);
        double below = 0;
        for (int k = 0; k < sixes; k++) {
            below += exactly;
            exactly = exactly * (rolls - k) / (k + 1) / 5.0;
        }
        return Math.max(0, 1 - below);
    }

    // ------------------------------------------------------------------ the file

    private void load() {
        Path file = folder.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                Map<String, String> v = RoomMessages.decode(line);
                switch (v.getOrDefault("t", "")) {
                    case "case" -> {
                        Case read = new Case(Integer.parseInt(v.get("id")), Kind.valueOf(v.get("kind")),
                                Long.parseLong(v.get("time")), v.getOrDefault("from", ""),
                                v.getOrDefault("about", ""), Reason.valueOf(v.get("reason")),
                                v.getOrDefault("words", ""), Double.parseDouble(v.getOrDefault("sure", "0")),
                                v.getOrDefault("room", ""), "1".equals(v.get("log")), "1".equals(v.get("pic")),
                                State.valueOf(v.get("state")));
                        cases.add(read);
                        nextId = Math.max(nextId, read.id() + 1);
                    }
                    case "ban" -> bans.put(key(v.get("name")), new Ban(v.get("name"), Long.parseLong(v.get("until")),
                            v.getOrDefault("by", "admin"), Long.parseLong(v.getOrDefault("since", "0"))));
                    case "leave" -> leaving.put(v.get("name"), new int[]{Integer.parseInt(v.get("count")),
                            Integer.parseInt(v.get("step")), Integer.parseInt(v.getOrDefault("all", "0"))});
                    case "dice" -> dice.put(v.get("name"), new int[]{Integer.parseInt(v.get("rolls")),
                            Integer.parseInt(v.get("sixes"))});
                    default -> {
                        // A line of a newer server: left alone.
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            cases.clear();
            bans.clear();
            leaving.clear();
            dice.clear();
            nextId = 1;
        }
    }

    private void save() {
        List<String> lines = new ArrayList<>();
        for (Case each : cases) {
            lines.add(RoomMessages.encode(RoomMessages.values("t", "case", "id", String.valueOf(each.id()),
                    "kind", each.kind().name(), "time", String.valueOf(each.time()), "from", each.from(),
                    "about", each.about(), "reason", each.reason().name(), "words", each.words(),
                    "sure", String.valueOf(each.sure()), "room", each.room(), "log", each.hasLog() ? "1" : "0",
                    "pic", each.picture() ? "1" : "0", "state", each.state().name())));
        }
        for (Ban ban : bans.values()) {
            lines.add(RoomMessages.encode(RoomMessages.values("t", "ban", "name", ban.name(),
                    "until", String.valueOf(ban.until()), "by", ban.by(), "since", String.valueOf(ban.since()))));
        }
        for (Map.Entry<String, int[]> each : leaving.entrySet()) {
            lines.add(RoomMessages.encode(RoomMessages.values("t", "leave", "name", each.getKey(),
                    "count", String.valueOf(each.getValue()[0]), "step", String.valueOf(each.getValue()[1]),
                    "all", String.valueOf(each.getValue().length > 2 ? each.getValue()[2] : 0))));
        }
        for (Map.Entry<String, int[]> each : dice.entrySet()) {
            lines.add(RoomMessages.encode(RoomMessages.values("t", "dice", "name", each.getKey(),
                    "rolls", String.valueOf(each.getValue()[0]), "sixes", String.valueOf(each.getValue()[1]))));
        }
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(FILE), lines, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            // What is kept in memory stays; the next change tries to save again.
        }
    }
}
