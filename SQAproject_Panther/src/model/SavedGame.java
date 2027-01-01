package model;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * A match saved to be continued later (F11). The match is not copied piece by piece: like an online match, it is
 * rebuilt by playing its actions again from the same start.
 * <ul>
 *     <li>All random choices of the match come from one {@link OnlineMatch.SharedRandom}. Before every action a new
 *         number from a strong random source is mixed in, so nobody can work out the next roll from earlier ones;
 *         the save keeps these numbers, so playing the actions again gives the same dice, questions and
 *         surprises.</li>
 *     <li>The save also keeps the questions of the match and the playing time of every action, so the match comes
 *         back exactly as it was, with its playing time.</li>
 *     <li>The file is encrypted (AES-256-GCM), so the questions and answers in it cannot be read, and a file that
 *         was changed by hand is not opened.</li>
 * </ul>
 */
public final class SavedGame {

    /** The name of the file of the saved match, in the folder of the program. */
    public static final String FILE_NAME = "saved_game.dat";
    /** The first bytes of the file. */
    private static final byte[] HEADER = "PANTHER-LUDO-SAVE-1\n".getBytes(StandardCharsets.US_ASCII);

    /**
     * The actions of a match.
     */
    public enum Step {
        /** The dice are rolled. */
        ROLL,
        /** A panther moves. Values: its player (number in turn order) and the number of the panther. */
        MOVE,
        /** A panther of an opponent is chosen to move back. Values: its player and its number. */
        VICTIM,
        /** An answer to the question is chosen. Value: the number of the answer, from 0. */
        ANSWER,
        /** Continue is pressed in the question window. */
        CONTINUE,
        /** OK is pressed in the surprise window. */
        SURPRISE,
        /** The notice in the middle of the board is closed. */
        NOTICE,
        /** A player goes out of an elimination match. */
        ELIMINATE,
        /** The player who answers uses a lifeline. Value: the number of the lifeline in {@link Game.Lifeline}. */
        LIFELINE
    }

    /**
     * One action of the match.
     *
     * @param step   the action
     * @param first  its first value, or 0
     * @param second its second value, or 0
     * @param salt   the number mixed into the random source just before it
     * @param millis the playing time of the match when it was performed
     */
    record Entry(Step step, int first, int second, long salt, long millis) {

        /**
         * @return the action as text
         */
        String encode() {
            return step.name() + " " + first + " " + second + " " + salt + " " + millis;
        }

        /**
         * @param text a text written by {@link #encode()}
         * @return the action
         * @throws IllegalArgumentException if the text is not an action
         */
        static Entry parse(String text) {
            String[] parts = text.strip().split(" ");
            if (parts.length != 5) {
                throw new IllegalArgumentException("Not an action: " + text);
            }
            return new Entry(Step.valueOf(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                    Long.parseLong(parts[3]), Long.parseLong(parts[4]));
        }
    }

    /**
     * What the Continue window shows about a saved match: the players, the level and when it was saved.
     *
     * @param players the names of the players, in turn order
     * @param level   the level of the match
     * @param savedAt when it was saved
     */
    public record Summary(List<String> players, Game.Level level, Instant savedAt) {
    }

    private final Game.Level level;
    private final Game.Mode mode;
    /** {@code true} if the match is played with lifelines. */
    private final boolean lifelines;
    /** {@code true} if the match is a Chaos match. */
    private final boolean chaos;
    /** The board of the board editor the match is played on, or {@code null} for the board of the level. */
    private final BoardDesign design;
    private final List<Player.Setup> setups;
    private final long seed;
    private final List<Question> questions;
    private final Instant startedAt;
    private final List<Entry> entries;
    private final long elapsedMillis;
    private final Instant savedAt;

    private SavedGame(Game.Level level, Game.Mode mode, boolean lifelines, boolean chaos, BoardDesign design,
                      List<Player.Setup> setups, long seed,
                      List<Question> questions, Instant startedAt, List<Entry> entries, long elapsedMillis,
                      Instant savedAt) {
        this.level = level;
        this.mode = mode;
        this.lifelines = lifelines;
        this.chaos = chaos;
        this.design = design;
        this.setups = List.copyOf(setups);
        this.seed = seed;
        this.questions = List.copyOf(questions);
        this.startedAt = startedAt;
        this.entries = List.copyOf(entries);
        this.elapsedMillis = elapsedMillis;
        this.savedAt = savedAt;
    }

    // ------------------------------------------------------------------ a new match

    /**
     * Creates a match that keeps its actions, so it can be saved later. It is built in the same order as any match:
     * the board, then the game.
     *
     * @param level     the level
     * @param mode      how the match is played
     * @param setups    the players, in seat order
     * @param questions the questions of the question bank
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams are chosen without four players
     */
    public static Game newGame(Game.Level level, Game.Mode mode, List<Player.Setup> setups,
                               Collection<Question> questions) {
        return newGame(level, mode, false, setups, questions);
    }

    /**
     * Starts a new match that keeps its actions, with or without lifelines.
     *
     * @param level     the level
     * @param mode      how the match is played
     * @param lifelines {@code true} to play with lifelines: 50:50, Ask the panther and Skip, once each for a player
     * @param setups    the players, in seat order
     * @param questions the questions of the question bank
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams are chosen without four players
     */
    public static Game newGame(Game.Level level, Game.Mode mode, boolean lifelines, List<Player.Setup> setups,
                               Collection<Question> questions) {
        return newGame(level, mode, lifelines, false, setups, questions);
    }

    /**
     * Starts a new match that keeps its actions, with or without lifelines and chaos.
     *
     * @param level     the level
     * @param mode      how the match is played
     * @param lifelines {@code true} to play with lifelines
     * @param chaos     {@code true} for a Chaos match: every few rounds a chaos event rules one round
     * @param setups    the players, in seat order
     * @param questions the questions of the question bank
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams are chosen without four players
     */
    public static Game newGame(Game.Level level, Game.Mode mode, boolean lifelines, boolean chaos,
                               List<Player.Setup> setups, Collection<Question> questions) {
        return newGame(level, mode, lifelines, chaos, null, setups, questions);
    }

    /**
     * Starts a new match that keeps its actions, on a board of the board editor.
     *
     * @param level     the level
     * @param mode      how the match is played
     * @param lifelines {@code true} to play with lifelines
     * @param chaos     {@code true} for a Chaos match
     * @param design    the board to play on, of the same level, or {@code null} for the board of the level
     * @param setups    the players, in seat order
     * @param questions the questions of the question bank
     * @return the new match, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, two teams are chosen without four players, or
     *                                  the board is of another level
     */
    public static Game newGame(Game.Level level, Game.Mode mode, boolean lifelines, boolean chaos, BoardDesign design,
                               List<Player.Setup> setups, Collection<Question> questions) {
        if (design != null && design.level() != level) {
            throw new IllegalArgumentException("This board is for another level");
        }
        SecureRandom strong = new SecureRandom();
        return new SavedGame(level, mode, lifelines, chaos, design, setups, strong.nextLong(),
                List.copyOf(questions), Clock.systemUTC().instant(), List.of(), 0, null).rebuild();
    }

    // ------------------------------------------------------------------ saving and opening

    /**
     * Saves a match that keeps its actions.
     *
     * @param game a match made by {@link #newGame} or {@link #rebuild()}
     * @param file where to save it
     * @return {@code true} if it was saved
     */
    public static boolean save(Game game, Path file) {
        Optional<Recording> recording = game.recorder().filter(Recording.class::isInstance)
                .map(Recording.class::cast);
        if (recording.isEmpty() || game.isOver()) {
            return false;
        }
        SavedGame saved = recording.get().snapshot(game.elapsed().toMillis(), Clock.systemUTC().instant());
        try {
            FileProtection.writeBytes(file, FileProtection.encrypt(saved.toText().getBytes(StandardCharsets.UTF_8),
                    key(), HEADER, new SecureRandom()));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * The whole match as text: how it started and every action since its first roll. A match that is over has such
     * a text too. The text is what a recording keeps, to watch the match again.
     *
     * @param game a match
     * @return the text; empty if the match does not keep its actions
     */
    public static Optional<String> tapeOf(Game game) {
        return game.recorder().filter(Recording.class::isInstance).map(Recording.class::cast)
                .map(recording -> recording.snapshot(game.elapsed().toMillis(), Clock.systemUTC().instant()).toText());
    }

    /**
     * @param text a text written by {@link #tapeOf}
     * @return the match of the text; empty if the text holds no match
     */
    public static Optional<SavedGame> ofTape(String text) {
        try {
            return Optional.of(fromText(text));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * @param game a match
     * @return how many actions the match kept so far; -1 if it does not keep its actions
     */
    public static int actionsOf(Game game) {
        return game.recorder().filter(Recording.class::isInstance).map(Recording.class::cast)
                .map(recording -> recording.entries.size()).orElse(-1);
    }

    /**
     * @param game a match
     * @return {@code true} if the match keeps its actions, so it can be saved
     */
    public static boolean canSave(Game game) {
        return game.recorder().filter(Recording.class::isInstance).isPresent() && !game.isOver();
    }

    /**
     * Opens a saved match.
     *
     * @param file the file of the saved match
     * @return the saved match, or empty if there is none, or it cannot be read or was changed by hand
     */
    public static Optional<SavedGame> open(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return Optional.empty();
            }
            Optional<byte[]> plain = FileProtection.decrypt(Files.readAllBytes(file), key(), HEADER);
            return plain.map(bytes -> fromText(new String(bytes, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * @param file the file of the saved match
     * @return {@code true} if there is a saved match that can be opened
     */
    public static boolean exists(Path file) {
        return open(file).isPresent();
    }

    /**
     * Removes the saved match: it was continued, or it cannot be opened.
     *
     * @param file the file of the saved match
     */
    public static void remove(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            // A file that cannot be removed is replaced by the next save.
        }
    }

    /**
     * @return the players, the level and when the match was saved
     */
    public Summary summary() {
        List<String> names = new ArrayList<>();
        // The names in turn order: the order of the seats, as the game sorts them.
        List<Board.Seat> seats = Board.Seat.forPlayers(setups.size());
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < setups.size(); i++) {
            order.add(i);
        }
        order.sort(java.util.Comparator.comparing(seats::get));
        for (int i : order) {
            names.add(setups.get(i).trimmedName());
        }
        return new Summary(names, level, savedAt);
    }

    /**
     * Builds the match again by playing its actions from the same start. It goes on from where it was saved, with its
     * playing time, and keeps its actions, so it can be saved again.
     *
     * @return the match as it was when it was saved
     * @throws IllegalStateException if the actions cannot be played again
     */
    public Game rebuild() {
        Recording recording = new Recording(this);
        return recording.build();
    }

    /**
     * Builds the match as it started, to watch it again: no action is performed yet, and each one is performed when
     * it is asked for.
     *
     * @return the match at its start with its actions waiting
     */
    public Watching watch() {
        return new Watching(new Recording(this));
    }

    /**
     * A saved match that is watched again: it stands at its start, and its actions are performed one by one, each
     * exactly as it was played, with the same dice, questions and surprises.
     */
    public final class Watching {

        private final Recording recording;
        private final Game game;
        private final OnlineMatch match;
        /** How many actions were performed so far. */
        private int performed;

        private Watching(Recording recording) {
            this.recording = recording;
            this.game = recording.fresh();
            this.match = new OnlineMatch(game, this::perform);
        }

        /**
         * @return the match, for a screen that shows a match of a room: every action it is given is performed here
         */
        public OnlineMatch match() {
            return match;
        }

        /**
         * @return how many actions the saved match has
         */
        public int actions() {
            return entries.size();
        }

        /**
         * @return how many actions were performed so far
         */
        public int performed() {
            return performed;
        }

        /**
         * @param index the number of an action, from 0
         * @return the playing time of the match when that action was performed, in milliseconds
         */
        public long millisOf(int index) {
            return entries.get(index).millis();
        }

        /**
         * @param index the number of an action, from 0
         * @return the action as a room would send it; empty for a player who goes out of an elimination match,
         *         which no room sends: {@link #performNext()} performs that one
         */
        public Optional<OnlineMatch.Command> commandOf(int index) {
            Entry entry = entries.get(index);
            if (entry.step() == Step.ELIMINATE) {
                return Optional.empty();
            }
            return Optional.of(new OnlineMatch.Command(OnlineMatch.Action.valueOf(entry.step().name()),
                    entry.first(), entry.second()));
        }

        /**
         * Performs the next action of the saved match.
         *
         * @throws IllegalStateException if there is no next action, or the match does not take it
         */
        public void performNext() {
            if (performed >= entries.size()) {
                throw new IllegalStateException("The saved match has no more actions");
            }
            recording.again(game, entries.get(performed));
            performed++;
        }

        /**
         * An action came from the screen: it is performed if it is the next action of the saved match.
         */
        private boolean perform(OnlineMatch.Command command) {
            if (performed >= entries.size() || !commandOf(performed).filter(command::equals).isPresent()) {
                return false;
            }
            performNext();
            return true;
        }
    }

    /**
     * @return the key the file is encrypted with
     */
    private static SecretKey key() {
        return new SecretKeySpec(FileProtection.sealKey("saved-game"), "AES");
    }

    // ------------------------------------------------------------------ the text of the file

    /**
     * @return the saved match as text
     */
    private String toText() {
        Properties p = new Properties();
        p.setProperty("level", level.name());
        p.setProperty("mode", mode.name());
        p.setProperty("lifelines", Boolean.toString(lifelines));
        p.setProperty("chaos", Boolean.toString(chaos));
        if (design != null) {
            p.setProperty("board", design.encode());
        }
        p.setProperty("seed", Long.toString(seed));
        p.setProperty("started", Long.toString(startedAt.toEpochMilli()));
        p.setProperty("elapsed", Long.toString(elapsedMillis));
        p.setProperty("saved", Long.toString(savedAt.toEpochMilli()));
        p.setProperty("players", Integer.toString(setups.size()));
        for (int i = 0; i < setups.size(); i++) {
            Player.Setup setup = setups.get(i);
            p.setProperty("player." + i + ".name", setup.name());
            p.setProperty("player." + i + ".color", Integer.toString(setup.color().rgb()));
            p.setProperty("player." + i + ".computer", setup.computer() == null ? "" : setup.computer().name());
        }
        p.setProperty("questions", OnlineMatch.encodeQuestions(questions));
        StringBuilder steps = new StringBuilder();
        for (Entry entry : entries) {
            if (!steps.isEmpty()) {
                steps.append(';');
            }
            steps.append(entry.encode());
        }
        p.setProperty("steps", steps.toString());
        try {
            StringWriter text = new StringWriter();
            p.store(text, null);
            return text.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @param text a text written by {@link #toText()}
     * @return the saved match
     * @throws IllegalArgumentException if the text does not hold a saved match
     */
    private static SavedGame fromText(String text) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(text));
        } catch (IOException e) {
            throw new IllegalArgumentException("Not a saved match", e);
        }
        int count = Integer.parseInt(p.getProperty("players"));
        List<Player.Setup> setups = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String computer = p.getProperty("player." + i + ".computer", "");
            setups.add(new Player.Setup(p.getProperty("player." + i + ".name"),
                    Player.Color.of(Integer.parseInt(p.getProperty("player." + i + ".color"))),
                    computer.isEmpty() ? null : ComputerPlayer.Skill.valueOf(computer)));
        }
        List<Entry> entries = new ArrayList<>();
        for (String step : p.getProperty("steps", "").split(";")) {
            if (!step.isBlank()) {
                entries.add(Entry.parse(step));
            }
        }
        return new SavedGame(Game.Level.valueOf(p.getProperty("level")), Game.Mode.valueOf(p.getProperty("mode")),
                Boolean.parseBoolean(p.getProperty("lifelines", "false")),
                Boolean.parseBoolean(p.getProperty("chaos", "false")),
                p.getProperty("board") == null ? null : BoardDesign.decode(p.getProperty("board")), setups,
                Long.parseLong(p.getProperty("seed")),
                OnlineMatch.decodeQuestions(p.getProperty("questions", "")),
                Instant.ofEpochMilli(Long.parseLong(p.getProperty("started"))), entries,
                Long.parseLong(p.getProperty("elapsed")), Instant.ofEpochMilli(Long.parseLong(p.getProperty("saved"))));
    }

    // ------------------------------------------------------------------ playing the actions again

    /**
     * Keeps the actions of a running match and plays the actions of a saved one again.
     */
    static final class Recording implements Game.Recorder {

        private final SavedGame start;
        private final OnlineMatch.SharedRandom rng;
        private final MatchClock clock = new MatchClock();
        private final SecureRandom strong = new SecureRandom();
        private final List<Entry> entries = new ArrayList<>();
        /** The action being played again, or {@code null} while the match is played. */
        private Entry replaying;

        /**
         * @param start the start of the match and the actions to play again
         */
        Recording(SavedGame start) {
            this.start = start;
            this.rng = new OnlineMatch.SharedRandom(start.seed);
        }

        /**
         * Builds the match and plays its actions again.
         *
         * @return the match
         * @throws IllegalStateException if an action cannot be played again
         */
        Game build() {
            Game game = fresh();
            try {
                for (Entry entry : start.entries) {
                    clock.stopAt(start.startedAt.plusMillis(entry.millis()));
                    replaying = entry;
                    perform(game, entry);
                    if (replaying != null) {
                        throw new IllegalStateException("The game did not take the action " + entry.encode());
                    }
                }
            } catch (RuntimeException e) {
                throw new IllegalStateException("The saved game cannot be played again", e);
            } finally {
                replaying = null;
            }
            clock.goOnFrom(start.startedAt.plusMillis(start.elapsedMillis));
            return game;
        }

        /**
         * Builds the match as it started, before its first action. Its clock stands at the start.
         *
         * @return the match, waiting for the first roll
         */
        Game fresh() {
            clock.stopAt(start.startedAt);
            Board board = Board.build(start.level, Board.Seat.forPlayers(start.setups.size()), rng);
            if (start.design != null) {
                start.design.applyTo(board);
            }
            Game game = new Game(start.level, board, start.setups, Dice.forLevel(start.level, rng),
                    new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), new Question.Deck(start.questions, rng),
                    () -> Surprise.draw(rng), rng, clock, start.mode);
            game.setLifelines(start.lifelines);
            game.setChaos(start.chaos);
            game.setRecorder(this);
            return game;
        }

        /**
         * Performs one saved action again on a match built by {@link #fresh()}; the clock of the match shows the
         * playing time the action had.
         *
         * @throws IllegalStateException if the match does not take the action
         */
        void again(Game game, Entry entry) {
            clock.stopAt(start.startedAt.plusMillis(entry.millis()));
            replaying = entry;
            try {
                perform(game, entry);
                if (replaying != null) {
                    throw new IllegalStateException("The game did not take the action " + entry.encode());
                }
            } finally {
                replaying = null;
            }
        }

        @Override
        public void before(Step step, int first, int second, Duration elapsed) {
            long salt;
            if (replaying != null) {
                if (replaying.step() != step || replaying.first() != first || replaying.second() != second) {
                    throw new IllegalStateException("The saved game went another way");
                }
                salt = replaying.salt();
                replaying = null;
            } else {
                salt = strong.nextLong();
            }
            rng.stir(salt);
            entries.add(new Entry(step, first, second, salt, elapsed.toMillis()));
        }

        /**
         * @return the match as it is now, to be saved
         */
        SavedGame snapshot(long elapsedMillis, Instant savedAt) {
            return new SavedGame(start.level, start.mode, start.lifelines, start.chaos, start.design, start.setups,
                    start.seed, start.questions,
                    start.startedAt, entries, elapsedMillis, savedAt);
        }

        /**
         * Performs one saved action on the match.
         */
        private static void perform(Game game, Entry entry) {
            switch (entry.step()) {
                case ROLL -> game.roll();
                case MOVE -> game.move(piece(game, entry));
                case VICTIM -> game.chooseVictim(piece(game, entry));
                case ANSWER -> game.answer(entry.first());
                case CONTINUE -> game.continueAfterAnswer();
                case SURPRISE -> game.acknowledgeSurprise();
                case NOTICE -> game.acknowledgeNotice();
                case ELIMINATE -> game.eliminateIfDue();
                case LIFELINE -> game.useLifeline(Game.Lifeline.values()[entry.first()]);
            }
        }

        /**
         * @return the panther an action names
         */
        private static Piece piece(Game game, Entry entry) {
            return game.players().get(entry.first()).pieces().stream()
                    .filter(p -> p.number() == entry.second()).findFirst()
                    .orElseThrow(() -> new IllegalStateException("No such panther"));
        }
    }

    /**
     * The clock of a saved match: while its actions are played again it shows the time each one was performed;
     * afterwards it goes on from the playing time the match had when it was saved.
     */
    static final class MatchClock extends Clock {

        private final Clock real = Clock.systemUTC();
        private volatile Instant stopped;
        private volatile Duration behind = Duration.ZERO;

        /**
         * @param at the time the clock shows until {@link #goOnFrom} is called
         */
        void stopAt(Instant at) {
            stopped = at;
        }

        /**
         * @param at the time the clock shows now; it then runs on from there
         */
        void goOnFrom(Instant at) {
            behind = Duration.between(at, real.instant());
            stopped = null;
        }

        @Override
        public Instant instant() {
            Instant at = stopped;
            return at != null ? at : real.instant().minus(behind);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    /**
     * @return a short description, for tests and logs
     */
    @Override
    public String toString() {
        return "SavedGame[" + level + ", " + setups.size() + " players, " + entries.size() + " actions]";
    }

    /**
     * @return how many actions the saved match has, for tests
     */
    int actions() {
        return entries.size();
    }

    /**
     * @return the playing time the match had when it was saved
     */
    public Duration elapsed() {
        return Duration.ofMillis(elapsedMillis);
    }
}
