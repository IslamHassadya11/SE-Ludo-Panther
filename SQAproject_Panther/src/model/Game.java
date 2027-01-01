package model;

import java.time.*;
import java.time.Duration;
import java.util.*;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

/**
 * One match from Start until the final ranking. This class is the turn "referee": it knows whose turn it is, what
 * the player is allowed to do next and what happens afterwards (FR-19–55).
 *
 * <h2>How a turn flows</h2>
 * The game is always in one {@link Phase}:
 * <ol>
 *     <li>{@code AWAITING_ROLL} – the current player must press Roll; {@link #roll()} rolls the dice.</li>
 *     <li>{@code AWAITING_MOVE} – at least one piece can move; {@link #move(Piece)} plays the chosen piece.</li>
 *     <li>{@code AWAITING_ANSWER} / {@code SHOWING_ANSWER} – the piece stopped on a question square:
 *         {@link #answer(int)} answers, {@link #continueAfterAnswer()} moves the piece forward or back (FR-42–44).</li>
 *     <li>{@code SHOWING_SURPRISE} – the piece stopped on a surprise square; {@link #acknowledgeSurprise()} applies
 *         the event (FR-46–53). For "move an opponent back" the game then waits in {@code CHOOSING_VICTIM} for
 *         {@link #chooseVictim(Piece)}.</li>
 *     <li>{@code SHOWING_NOTICE} – the roll could not be used (no move, third 6) or the player loses this turn;
 *         after the message {@link #acknowledgeNotice()} continues.</li>
 *     <li>{@code GAME_OVER} – all players but one have finished.</li>
 * </ol>
 * A square effect can lead to another one in the same turn (FR-40). When everything is resolved the same player rolls
 * again after a 6 (FR-27) or a surprise extra roll (FR-53); otherwise the turn passes clockwise (FR-19).
 *
 * <h2>Why it is testable</h2>
 * The dice ({@link Dice}), the questions ({@link Question.Source}), the surprises, the random first player
 * ({@link RandomGenerator}) and the time ({@link Clock}) are passed in, so a test can script everything. Screens learn
 * about changes through {@link Listener} (Observer pattern) and never change the game themselves.
 * <p>Not thread-safe: call it only from the Swing event thread.
 */
public final class Game {

    /** The roll that makes this many consecutive sixes is cancelled and ends the turn (FR-28). */
    public static final int MAX_CONSECUTIVE_SIXES = 3;
    /**
     * Seconds without a roll or a move after which the computer plays the rest of the turn for the player (FR-30,
     * TD-15). Every roll and every move starts the count again.
     */
    public static final int TURN_TIME_LIMIT_SECONDS = 60;
    /**
     * Seconds still left when the countdown appears on screen (FR-30): after 30 idle seconds the player sees the
     * last 30 seconds tick down.
     */
    public static final int TURN_WARNING_SECONDS = 30;

    private final Level level;
    private final State state = new ReadOnlyState();
    private final Board board;
    /** All players, sorted clockwise by seat; this is the turn order. */
    private final List<Player> players;
    private final Dice dice;
    /** Step die + UltraBoost die of the extra-roll surprise (FR-53). */
    private final Dice bonusDice;
    private final Question.Source questions;
    private final Supplier<Surprise> surprises;
    private final Clock clock;
    private final Instant startedAt;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    /** Keeps the actions of the match so it can be saved and continued later (F11), or {@code null}. */
    private Recorder recorder;
    /** Players in the order they finished; the last unfinished player is added when the game ends. */
    private final List<Player> ranking = new ArrayList<>();
    /** Players who skip their next turn because of a surprise (FR-52). */
    private final Set<Player> skipNextTurn = new HashSet<>();
    /**
     * Extra rolls that a player won in another player's turn, when an opponent's surprise moved their panther onto a
     * surprise square (FR-53). They are rolled at the start of that player's next turn; if that turn is skipped
     * (FR-52), they are lost with it.
     */
    private final Map<Player, Integer> extraRollsNextTurn = new HashMap<>();

    /** Index of the randomly chosen first player; a new round starts whenever play returns to this seat. */
    private final int firstPlayerIndex;
    private int currentIndex;
    private int round = 1;
    private Phase phase = Phase.AWAITING_ROLL;
    /** How the match is played: the classic game, two teams, or elimination. */
    private Mode mode = Mode.CLASSIC;
    /** The players who are out of an elimination match, in the order they went out. */
    private final List<Player> eliminated = new ArrayList<>();
    /** The playing time at which the next player goes out of an elimination match. */
    private Duration nextElimination = ELIMINATION_INTERVAL;
    private Dice.Roll lastRoll;
    /** {@code true} if {@link #lastRoll} was a surprise extra roll with the UltraBoost die. */
    private boolean lastRollWasBonus;
    /** Moves the current player may make with {@link #lastRoll}; empty unless the phase is AWAITING_MOVE. */
    private List<Move> legalMoves = List.of();
    /** Sixes in a row with the normal dice this turn (FR-28). */
    private int consecutiveSixes;
    /** Sixes in a row with the surprise extra-roll dice; counted apart from the normal sixes (FR-53, TD-18). */
    private int bonusSixes;
    /** The normal roll owed for a 6 (FR-27). */
    private boolean regularRollOwed;
    /** Surprise extra rolls still owed this turn (FR-53); they are rolled before a normal roll owed for a 6. */
    private int bonusRollsOwed;
    private TurnNotice notice;
    /** The question being asked, its answer once given, and the piece that stopped on the question square. */
    private Question question;
    /** How many questions in a row every player has answered right; a wrong answer starts the count again. */
    private final Map<Player, Integer> streaks = new HashMap<>();
    /** The longest run of right answers of every player in this match. */
    private final Map<Player, Integer> bestStreaks = new HashMap<>();
    /** {@code true} if the match is played with lifelines, and the lifelines every player has used. */
    private boolean lifelines;
    private final Map<Player, Set<Lifeline>> usedLifelines = new HashMap<>();
    /** For the question on screen: the answers 50:50 took away, and the votes of the panthers (empty if not asked). */
    private Set<Integer> hiddenAnswers = Set.of();
    private List<Integer> votes = List.of();
    /** The random source of the match, for the lifelines. */
    private final RandomGenerator random;
    /** The big moments of the match so far, in the order they happened. */
    private final List<BigMoment> bigMoments = new ArrayList<>();
    /** {@code true} in a Chaos match; the event that rules the round now, and the last one that was drawn. */
    private boolean chaosMode;
    private Chaos chaos;
    private Chaos lastChaos;
    private Answer lastAnswer;
    private Piece effectPiece;
    /** The surprise being shown or resolved. */
    private SurpriseEvent surprise;
    private Instant endedAt;
    /** {@code true} if a player quit the match before it was decided ({@link #quit()}). */
    private boolean quitEarly;
    /** What every player did during the match, for the scoreboard and the game-over screen. */
    private final GameStats stats;
    /** The admin's controls of a test game (NFR-30), or {@code null} in a normal game. */
    private TestControls testControls;

    /**
     * Creates an Easy match (no question or surprise squares) and starts its clock (FR-54).
     *
     * @param level    level of the match (board size, dice)
     * @param board    the board for this match, with its special squares already placed
     * @param setups   player names and colors; player k sits in seat k of {@link Board.Seat#forPlayers(int)}
     * @param dice     dice rules of the level (Strategy pattern)
     * @param rng      random source used to pick the first player (FR-13) and the surprise events
     * @param clock    clock used to measure the game duration
     * @throws IllegalArgumentException if a name or color is invalid (see {@link Player#setupMessages})
     */
    public Game(Level level, Board board, List<Player.Setup> setups, Dice dice,
                RandomGenerator rng, Clock clock) {
        this(level, board, setups, dice, new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                difficulty -> {
                    throw new IllegalStateException("This game has no questions");
                }, () -> Surprise.draw(rng), rng, clock);
    }

    /**
     * Creates a match and starts its clock (FR-54).
     *
     * @param level     level of the match (board size, dice)
     * @param board     the board for this match, with its special squares already placed
     * @param setups    player names and colors; player k sits in seat k of {@link Board.Seat#forPlayers(int)}
     * @param dice      dice rules of the level (Strategy pattern)
     * @param bonusDice step die + UltraBoost die used by the extra-roll surprise (FR-53)
     * @param questions where question squares take their questions from (FR-42)
     * @param surprises draws the event of a surprise square (FR-46)
     * @param rng       random source used only to pick the first player (FR-13)
     * @param clock     clock used to measure the game duration
     * @throws IllegalArgumentException if a name or color is invalid (see {@link Player#setupMessages})
     */
    public Game(Level level, Board board, List<Player.Setup> setups, Dice dice,
                Dice bonusDice, Question.Source questions, Supplier<Surprise> surprises,
                RandomGenerator rng, Clock clock) {
        this(level, board, setups, dice, bonusDice, questions, surprises, rng, clock, Mode.CLASSIC);
    }

    /**
     * Creates a match that is played in the given way and starts its clock (FR-54). In a match of two teams both
     * partners play in the color of their team, the color of the team's first player, so only the colors of the two
     * teams are compared.
     *
     * @param level     level of the match (board size, dice)
     * @param board     the board for this match, with its special squares already placed
     * @param entered   player names and colors; player k sits in seat k of {@link Board.Seat#forPlayers(int)}
     * @param dice      dice rules of the level (Strategy pattern)
     * @param bonusDice step die + UltraBoost die used by the extra-roll surprise (FR-53)
     * @param questions where question squares take their questions from (FR-42)
     * @param surprises draws the event of a surprise square (FR-46)
     * @param rng       random source used only to pick the first player (FR-13)
     * @param clock     clock used to measure the game duration
     * @param mode      how the match is played: the classic game, two teams, or elimination
     * @throws IllegalArgumentException if a name or color is invalid (see {@link Player#setupMessages}), or two teams
     *                                  are chosen for a match that does not have four players
     */
    public Game(Level level, Board board, List<Player.Setup> entered, Dice dice,
                Dice bonusDice, Question.Source questions, Supplier<Surprise> surprises,
                RandomGenerator rng, Clock clock, Mode mode) {
        boolean teams = Objects.requireNonNull(mode) == Mode.TEAMS;
        if (teams && entered.size() != TEAM_PLAYERS) {
            throw new IllegalArgumentException("Two teams need " + TEAM_PLAYERS + " players");
        }
        List<Player.Setup> setups = teams ? inTeamColors(entered) : entered;
        List<String> errors = Player.setupMessages(setups, teams);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", errors));
        }
        this.mode = mode;
        this.level = level;
        this.board = board;
        this.dice = dice;
        this.bonusDice = bonusDice;
        this.questions = questions;
        this.surprises = surprises;
        this.clock = clock;
        this.random = rng;
        // Give every player a seat (corner), then sort by seat so the list order is the clockwise turn order.
        List<Board.Seat> seats = Board.Seat.forPlayers(setups.size());
        List<Player> ordered = new ArrayList<>();
        for (int i = 0; i < setups.size(); i++) {
            Player.Setup setup = setups.get(i);
            Board.Seat seat = seats.get(i);
            ordered.add(new Player(setup.trimmedName(), setup.color(), seat, board.pathFor(seat), setup.computer()));
        }
        ordered.sort(Comparator.comparing(Player::seat));
        this.players = Collections.unmodifiableList(ordered);
        this.stats = new GameStats(players);
        // The statistics are the first observer, so they are up to date before any screen hears about an event.
        listeners.add(stats);
        this.firstPlayerIndex = rng.nextInt(players.size());
        this.currentIndex = firstPlayerIndex;
        this.startedAt = clock.instant();
    }

    /**
     * Creates a test game for the admin's test mode (NFR-30). It plays by the same rules as a normal game, but the
     * admin can also use its {@link #testControls()}: choose the next roll, put a panther on a square, ask a question,
     * draw a surprise or end the game. A test game is never saved to the game history. Both of its dice are wrapped in
     * a {@link TestDice} (Decorator pattern), so the roll the admin chose comes first and the rules of the game stay
     * the same as in a normal game.
     *
     * @param level     level of the match
     * @param board     the board for this match
     * @param setups    player names and colors
     * @param dice      dice rules of the level
     * @param bonusDice step die + UltraBoost die of the extra-roll surprise
     * @param questions where question squares take their questions from
     * @param surprises draws the event of a surprise square
     * @param rng       random source used only to pick the first player
     * @param clock     clock used to measure the game duration
     * @return the test game
     * @throws IllegalArgumentException if a name or color is invalid
     */
    public static Game testGame(Level level, Board board, List<Player.Setup> setups, Dice dice, Dice bonusDice,
                                Question.Source questions, Supplier<Surprise> surprises, RandomGenerator rng,
                                Clock clock) {
        return testGame(level, board, setups, dice, bonusDice, questions, surprises, rng, clock, Mode.CLASSIC);
    }

    /**
     * Creates a test game of the admin's test mode that is played in the given way; see
     * {@link #testGame(Level, Board, List, Dice, Dice, Question.Source, Supplier, RandomGenerator, Clock)}.
     *
     * @param mode how the match is played: the classic game, two teams, or elimination
     * @return the test game, waiting for the first roll
     * @throws IllegalArgumentException if a name or color is invalid, or two teams do not have four players
     */
    public static Game testGame(Level level, Board board, List<Player.Setup> setups, Dice dice, Dice bonusDice,
                                Question.Source questions, Supplier<Surprise> surprises, RandomGenerator rng,
                                Clock clock, Mode mode) {
        Deque<Dice.Roll> chosenRolls = new ArrayDeque<>();
        Game game = new Game(level, board, setups, new TestDice(dice, chosenRolls),
                new TestDice(bonusDice, chosenRolls), questions, surprises, rng, clock, mode);
        game.testControls = game.new TestControls(chosenRolls);
        return game;
    }

    /**
     * @return {@code true} for a test game of the admin's test mode, which is never saved to the history
     */
    public boolean isTestGame() {
        return testControls != null;
    }

    /**
     * @return the admin's controls of this test game
     * @throws IllegalStateException in a normal game: nobody can change a normal game by hand (NFR-30)
     */
    public TestControls testControls() {
        if (testControls == null) {
            throw new IllegalStateException("Only a test game has test controls");
        }
        return testControls;
    }

    /**
     * The ways a match can be played.
     */
    /**
     * A one-time help for the player who has to answer a question, in a match played with lifelines. Every player has
     * each of the three once in a match.
     */
    public enum Lifeline {
        /** Two wrong answers go away, so the player chooses between two. */
        FIFTY_FIFTY,
        /** The panthers vote: every answer that is still there shows its share of the votes. */
        ASK_THE_PANTHER,
        /** The question goes away and another one of the same level comes in its place. */
        SKIP
    }

    public enum Mode {
        /** Every player for themselves; the match goes on until one player is left on the way. */
        CLASSIC,
        /**
         * Two teams of two (2 vs 2): the first and third player against the second and fourth, who sit in opposite
         * corners. Teammates do not eat each other, and the team whose two players brought all their panthers home
         * first wins.
         */
        TEAMS,
        /**
         * Elimination: every {@link #ELIMINATION_INTERVAL} the player who walked the fewest squares goes out and
         * their panthers leave the board. The last player left wins, or the first who brings all four panthers home.
         */
        ELIMINATION
    }

    /**
     * The events of a Chaos match. Every few rounds ({@link #CHAOS_GAP_MIN} to {@link #CHAOS_GAP_MAX}, drawn by the
     * match) one of them takes over the board for that round.
     */
    public enum Chaos {
        /** Every roll counts twice. */
        DOUBLE_DICE,
        /** Every question square asks a Hard question. */
        HARD_QUESTIONS,
        /** No panther is eaten this round. */
        PEACE_ROUND,
        /** Stopping on a star square gives another roll. */
        LUCKY_STARS,
        /** The Boost die rests: only the step die counts. Not drawn on Easy, which has no Boost die. */
        STEP_DIE_ONLY
    }

    /**
     * A big moment of the match, as the game recap shows them one after the other.
     *
     * @param kind   what happened
     * @param round  the round it happened in
     * @param player the player it belongs to: who ate, who came home, who rolled, who went out, who won
     * @param other  the player whose panther was eaten, or {@code null}
     */
    public record BigMoment(Kind kind, int round, Player player, Player other) {

        /** The kinds of big moments. */
        public enum Kind {
            /** The first panther of the match was eaten. */
            FIRST_BLOOD,
            /** A panther was eaten. */
            EATEN,
            /** A panther reached its home. */
            HOME,
            /** Three sixes in a row. */
            THREE_SIXES,
            /** A player went out of an elimination match. */
            OUT,
            /** The match was won. */
            VICTORY
        }
    }

    /** In a Chaos match the next chaos event comes at least this many rounds after the last one. */
    public static final int CHAOS_GAP_MIN = 2;
    /** In a Chaos match the next chaos event comes at most this many rounds after the last one. */
    public static final int CHAOS_GAP_MAX = 4;
    /** The round the next chaos event of this match comes in; 0 until the first one is drawn. */
    private int nextChaosRound;

    /** In an elimination match a player goes out every four minutes of playing time. */
    public static final Duration ELIMINATION_INTERVAL = Duration.ofMinutes(4);
    /** A match of two teams has exactly this many players. */
    public static final int TEAM_PLAYERS = 4;
    /** The colors two teams start with: pink for the first and third player, blue for the second and fourth. */
    private static final List<Player.Color> TEAM_COLORS = List.of(Player.Color.PRESETS.get(7),
            Player.Color.PRESETS.get(2));

    /**
     * @param team 0 or 1
     * @return the color the team starts with on the setup screen; the players may choose any other color for it
     */
    public static Player.Color defaultTeamColor(int team) {
        return TEAM_COLORS.get(team);
    }

    /**
     * Both partners of a team play in one color, the color of the team: the castles, the lanes and the panthers of a
     * team are one color. The team's color is the color of its first player.
     *
     * @param setups the players of a match of two teams, in seat order
     * @return the same players, each in the color of their team
     */
    public static List<Player.Setup> inTeamColors(List<Player.Setup> setups) {
        List<Player.Setup> colored = new ArrayList<>();
        for (int i = 0; i < setups.size(); i++) {
            Player.Setup setup = setups.get(i);
            colored.add(new Player.Setup(setup.name(), setups.get(i % 2).color(), setup.computer()));
        }
        return colored;
    }

    /**
     * Chooses how the match is played. It is chosen once, before the first roll.
     *
     * @param chosen the mode
     * @return this match
     * @throws IllegalArgumentException if two teams are chosen for a match that does not have four players
     * @throws IllegalStateException    if the match has already begun
     */
    public Game playing(Mode chosen) {
        Objects.requireNonNull(chosen);
        if (lastRoll != null || round > 1) {
            throw new IllegalStateException("The mode is chosen before the first roll");
        }
        if (chosen == Mode.TEAMS && players.size() != TEAM_PLAYERS) {
            throw new IllegalArgumentException("Two teams need " + TEAM_PLAYERS + " players");
        }
        mode = chosen;
        return this;
    }

    /**
     * @return how the match is played
     */
    public Mode mode() {
        return mode;
    }

    /**
     * @param player a player of the match
     * @return the number of the player's team in a match of two teams: 0 for the first and third player, 1 for the
     *         second and fourth; in any other match every player is a team of their own
     */
    public int team(Player player) {
        int index = players.indexOf(player);
        return mode == Mode.TEAMS ? index % 2 : index;
    }

    /**
     * @param team 0 or 1
     * @return the color of the team in a match of two teams: the color its two players play in
     */
    public Player.Color teamColor(int team) {
        return players.get(team).color();
    }

    /**
     * @return {@code true} if both players are on the same team (always for a player and themselves)
     */
    private boolean sameTeam(Player one, Player other) {
        return team(one) == team(other);
    }

    /**
     * @return the team that won a match of two teams: the team whose two players both brought all their panthers
     *         home; empty while there is none, and in any other match
     */
    public Optional<Integer> winningTeam() {
        if (mode != Mode.TEAMS) {
            return Optional.empty();
        }
        for (int team = 0; team < 2; team++) {
            int wanted = team;
            if (players.stream().filter(p -> team(p) == wanted).allMatch(Player::hasFinishedAll)) {
                return Optional.of(team);
            }
        }
        return Optional.empty();
    }

    /**
     * @return the players who are out of an elimination match, in the order they went out
     */
    public List<Player> eliminated() {
        return List.copyOf(eliminated);
    }

    /**
     * @return the playing time left until the next player goes out of an elimination match (zero once it is due);
     *         empty in any other match, after the match, and when only one player is left
     */
    public Optional<Duration> timeToNextElimination() {
        if (mode != Mode.ELIMINATION || isOver() || unfinishedPlayers().size() <= 1) {
            return Optional.empty();
        }
        Duration left = nextElimination.minus(elapsed());
        return Optional.of(left.isNegative() ? Duration.ZERO : left);
    }

    /**
     * The players still in an elimination match, from the one who is furthest from going out to the one who goes out
     * next: by the squares they walked, then by the panthers they brought home, then by their place at the board.
     *
     * @return the players still playing, safest first; the last one is next out
     */
    public List<Player> eliminationOrder() {
        List<Player> order = new ArrayList<>(unfinishedPlayers());
        order.sort(Comparator.comparingInt((Player p) -> stats.squaresWalked(p)).reversed()
                .thenComparing(Comparator.comparingLong((Player p) -> p.pieces().stream().filter(Piece::isFinished)
                        .count()).reversed())
                .thenComparingInt(players::indexOf));
        return order;
    }

    /**
     * Puts the next player out of an elimination match if the time has come: the player who walked the fewest
     * squares (see {@link #eliminationOrder()}). Their panthers leave the board and their turns are skipped; if only
     * one player is left, the match ends. Nothing happens in the middle of a move, a question or a surprise: the
     * player then goes out as soon as the game waits for a roll again.
     *
     * @return the player who went out, or empty if nobody did
     */
    public Optional<Player> eliminateIfDue() {
        if (mode != Mode.ELIMINATION || phase != Phase.AWAITING_ROLL || unfinishedPlayers().size() <= 1
                || elapsed().compareTo(nextElimination) < 0) {
            return Optional.empty();
        }
        record(SavedGame.Step.ELIMINATE, 0, 0);
        List<Player> order = eliminationOrder();
        Player out = order.get(order.size() - 1);
        boolean wasCurrent = out == currentPlayer();
        eliminated.add(out);
        out.pieces().stream().filter(piece -> !piece.isFinished()).forEach(Piece::sendToCastle);
        skipNextTurn.remove(out);
        extraRollsNextTurn.remove(out);
        // The next player goes out one interval after this one did.
        nextElimination = elapsed().plus(ELIMINATION_INTERVAL);
        bigMoments.add(new BigMoment(BigMoment.Kind.OUT, round, out, null));
        listeners.forEach(l -> l.playerEliminated(out));
        if (unfinishedPlayers().size() <= 1) {
            finish();
        } else if (wasCurrent) {
            advanceTurn();
        }
        return Optional.of(out);
    }

    /**
     * How close the match is to its end, for the music, which grows more intense as the game goes on: 0 while no
     * player has brought a panther home, 1 once someone has, and 2 once someone has three home.
     *
     * @return 0, 1 or 2
     */
    public int tension() {
        int most = 0;
        for (Player player : players) {
            int home = (int) player.pieces().stream().filter(Piece::isFinished).count();
            if (!player.hasFinishedAll()) {
                most = Math.max(most, home);
            } else {
                most = Math.max(most, Player.PIECES_PER_PLAYER - 1);
            }
        }
        return most >= Player.PIECES_PER_PLAYER - 1 ? 2 : most >= 1 ? 1 : 0;
    }

    /**
     * Registers a screen or controller that wants to hear about game events.
     *
     * @param listener the observer to notify
     */
    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    /**
     * Keeps the actions of this match from now on, so it can be saved and continued later (F11).
     *
     * @param recorder told about every action just before it is performed
     */
    public void setRecorder(Recorder recorder) {
        this.recorder = recorder;
    }

    /**
     * @return what keeps the actions of this match, if anything does
     */
    public Optional<Recorder> recorder() {
        return Optional.ofNullable(recorder);
    }

    /**
     * Tells the recorder that an action is about to be performed.
     */
    private void record(SavedGame.Step step, int first, int second) {
        if (recorder != null) {
            recorder.before(step, first, second, elapsed());
        }
    }

    /**
     * Stops notifying an observer, for example when the game screen is closed.
     *
     * @param listener the observer to remove
     */
    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    // ------------------------------------------------------------------ rolling and moving

    /**
     * Rolls the dice for the current player (FR-20) and works out what they can do:
     * <ul>
     *     <li>an owed surprise extra roll uses the step die and the UltraBoost die (FR-53);</li>
     *     <li>a third 6 in a row is cancelled (FR-28);</li>
     *     <li>if no piece can move, a "no legal move" notice explains why (FR-29);</li>
     *     <li>otherwise the game waits for the player to pick a piece (FR-31).</li>
     * </ul>
     *
     * @return the roll
     * @throws IllegalStateException if the player is not expected to roll now
     */
    public Dice.Roll roll() {
        requirePhase(Phase.AWAITING_ROLL);
        record(SavedGame.Step.ROLL, 0, 0);
        Player player = currentPlayer();
        boolean bonus = bonusRollsOwed > 0;
        if (bonus) {
            bonusRollsOwed--;
        } else {
            regularRollOwed = false;
        }
        Dice.Roll rolled = (bonus ? bonusDice : dice).roll();
        // Chaos, Step die only: the Boost die of the level rests, so the step die alone says how far.
        Dice.Roll roll = chaos == Chaos.STEP_DIE_ONLY && !bonus && rolled.hasMultiplier()
                ? Dice.Roll.stepOnly(rolled.step()) : rolled;
        // Chaos, Double dice: every roll counts twice.
        int times = chaos == Chaos.DOUBLE_DICE ? 2 : 1;
        lastRoll = roll;
        lastRollWasBonus = bonus;
        int sixes;
        if (bonus) {
            bonusSixes = roll.isSix() ? bonusSixes + 1 : 0;
            sixes = bonusSixes;
        } else {
            consecutiveSixes = roll.isSix() ? consecutiveSixes + 1 : 0;
            sixes = consecutiveSixes;
        }
        legalMoves = List.of();
        if (roll.isSix() && sixes >= Game.MAX_CONSECUTIVE_SIXES) {
            bigMoments.add(new BigMoment(BigMoment.Kind.THREE_SIXES, round, player, null));
            notice = createNotice(player, TurnNotice.Kind.THIRD_SIX, Set.of());
        } else {
            if (roll.isSix()) {
                // FR-27: a 6 gives another roll of the same kind, even if it cannot be used.
                if (bonus) {
                    bonusRollsOwed++;
                } else {
                    regularRollOwed = true;
                }
            }
            legalMoves = List.copyOf(Move.legalMoves(player, roll, players, times));
            if (legalMoves.isEmpty()) {
                notice = createNotice(player, TurnNotice.Kind.NO_LEGAL_MOVE,
                        Move.whyNoMove(player, roll, players, times));
            }
        }
        phase = notice != null ? Phase.SHOWING_NOTICE : Phase.AWAITING_MOVE;
        listeners.forEach(l -> l.diceRolled(player, roll));
        if (notice != null) {
            TurnNotice raised = notice;
            listeners.forEach(l -> l.noticeRaised(raised));
        }
        return roll;
    }

    /**
     * Moves one of the current player's eligible pieces and then:
     * <ol>
     *     <li>sends a lone opponent on an unprotected landing square back to its castle (FR-33, FR-40);</li>
     *     <li>records the player's place if this was their fourth piece home (FR-41);</li>
     *     <li>asks a question or draws a surprise if the piece stopped on such a square (FR-42, FR-46);</li>
     *     <li>otherwise ends the game if only one player is still playing (FR-54), gives another roll after a 6
     *         (FR-27) or passes the turn (FR-19).</li>
     * </ol>
     *
     * @param piece the piece the player clicked
     * @return everything that happened, for the screen to animate and describe
     * @throws IllegalStateException    if no move is expected now
     * @throws IllegalArgumentException if this piece has no legal move with the current roll
     */
    public Move.Result move(Piece piece) {
        requirePhase(Phase.AWAITING_MOVE);
        Move move = legalMoves.stream()
                .filter(m -> m.piece() == piece)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(piece + " cannot move with this roll"));
        record(SavedGame.Step.MOVE, players.indexOf(piece.owner()), piece.number());
        legalMoves = List.of();
        Move.Result result = applyMove(move);
        // A release lands on the start square, which has no effect.
        if (move.kind() == Move.Kind.RELEASE) {
            endAction();
        } else {
            // Chaos, Lucky stars: a panther that stops on a star square gives its player another roll.
            Square stopped = piece.currentSquare();
            if (chaos == Chaos.LUCKY_STARS && stopped != null && stopped.type() == Square.Type.STAR) {
                regularRollOwed = true;
            }
            resolveLanding(piece);
        }
        return result;
    }

    // ------------------------------------------------------------------ questions (FR-42–45)

    /**
     * The owner of the panther on the question square answers the question on screen (FR-42). The game then shows
     * whether it was right, the right answer and the explanation (FR-44) until {@link #continueAfterAnswer()}.
     *
     * @param choice index of the chosen answer, 0–3
     * @return the answer and whether it was right
     * @throws IllegalStateException    if no question is waiting for an answer
     * @throws IllegalArgumentException if the index is not 0–3
     */
    public Answer answer(int choice) {
        requirePhase(Phase.AWAITING_ANSWER);
        if (choice < 0 || choice >= question.answers().size() || hiddenAnswers.contains(choice)) {
            throw new IllegalArgumentException("No answer " + choice);
        }
        record(SavedGame.Step.ANSWER, choice, 0);
        lastAnswer = new Answer(effectPiece.owner(), question, choice, choice == question.correctIndex());
        streaks.put(lastAnswer.player(), lastAnswer.wasCorrect() ? streak(lastAnswer.player()) + 1 : 0);
        bestStreaks.merge(lastAnswer.player(), streak(lastAnswer.player()), Math::max);
        phase = Phase.SHOWING_ANSWER;
        Answer given = lastAnswer;
        listeners.forEach(l -> l.questionAnswered(given));
        return given;
    }

    /**
     * After the feedback: a right answer moves the piece forward, a wrong one back, by 1, 2 or 3 squares for an
     * easy, medium or hard question (FR-43). The normal movement rules apply, and the new square can have its own
     * effect.
     *
     * @throws IllegalStateException if no answer is being shown
     */
    public void continueAfterAnswer() {
        requirePhase(Phase.SHOWING_ANSWER);
        record(SavedGame.Step.CONTINUE, 0, 0);
        Answer given = lastAnswer;
        question = null;
        lastAnswer = null;
        hiddenAnswers = Set.of();
        votes = List.of();
        int steps = given.question().steps();
        if (given.wasCorrect()) {
            moveByEffect(effectPiece, steps, Move.Kind.QUESTION_FORWARD);
        } else {
            moveByEffect(effectPiece, -steps, Move.Kind.QUESTION_BACK);
        }
    }

    // ------------------------------------------------------------------ surprises (FR-46–53)

    /**
     * Applies the surprise that is on screen once the player pressed OK (FR-47).
     *
     * @throws IllegalStateException if no surprise is showing
     */
    public void acknowledgeSurprise() {
        requirePhase(Phase.SHOWING_SURPRISE);
        record(SavedGame.Step.SURPRISE, 0, 0);
        SurpriseEvent event = surprise;
        surprise = null;
        Piece piece = event.piece();
        switch (event.surprise()) {
            case JUMP_TO_FINISH -> {
                applyMove(new Move(piece, Move.Kind.JUMP_TO_FINISH, piece.progress(), piece.lastIndex()));
                endAction();
            }
            case OPPONENT_BACK -> {
                if (event.victims().isEmpty()) {
                    endAction();
                } else {
                    surprise = event;
                    phase = Phase.CHOOSING_VICTIM;
                    listeners.forEach(l -> l.victimRequested(event));
                }
            }
            case BACK_TO_CASTLE -> {
                applyMove(new Move(piece, Move.Kind.TO_CASTLE, piece.progress(), Piece.IN_CASTLE));
                endAction();
            }
            case BACK_THREE -> moveByEffect(piece, -Surprise.BACK_STEPS, Move.Kind.SURPRISE_BACK);
            case LOSE_NEXT_TURN -> {
                // FR-52: the next turn is skipped and a roll owed for a 6 is lost now. This holds also when an
                // opponent's panther came here in this turn: the turn being played ends.
                skipNextTurn.add(event.player());
                regularRollOwed = false;
                bonusRollsOwed = 0;
                endAction();
            }
            case EXTRA_ROLL -> {
                // FR-53: an opponent whose panther came here in this turn rolls at the start of their next turn.
                if (event.player() == currentPlayer()) {
                    bonusRollsOwed++;
                } else {
                    extraRollsNextTurn.merge(event.player(), 1, Integer::sum);
                }
                endAction();
            }
        }
    }

    /**
     * The player chose the opponent piece for the "move an opponent back" surprise (FR-49): the step die is rolled
     * and the piece goes back half of it, rounded up. Captures happen as usual. A question or surprise square that
     * the piece stops on starts its effect at once for the piece's owner, however the piece got there (FR-40; staff
     * answer 68).
     *
     * @param victim one of {@link SurpriseEvent#victims()}
     * @return the move of the victim
     * @throws IllegalStateException    if no piece is to be chosen now
     * @throws IllegalArgumentException if this piece may not be chosen
     */
    public Move.Result chooseVictim(Piece victim) {
        requirePhase(Phase.CHOOSING_VICTIM);
        if (!surprise.victims().contains(victim)) {
            throw new IllegalArgumentException(victim + " cannot be moved back");
        }
        record(SavedGame.Step.VICTIM, players.indexOf(victim.owner()), victim.number());
        surprise = null;
        int stepRoll = dice.roll().step();
        int steps = (stepRoll + 1) / 2;
        listeners.forEach(l -> l.victimRolled(victim, stepRoll, steps));
        int target = Move.progressAfterEffect(victim, -steps, players);
        Move move = new Move(victim, Move.Kind.SURPRISE_BACK, victim.progress(), target);
        Move.Result result = applyMove(move);
        if (move.changesPosition()) {
            resolveLanding(victim);
        } else {
            endAction();
        }
        return result;
    }

    /**
     * @return the pieces the player may choose for the "move an opponent back" surprise, or an empty set
     */
    public Set<Piece> victimChoices() {
        // While the chosen piece is moving back, the choice is already made: nothing can be chosen.
        return phase == Phase.CHOOSING_VICTIM && surprise != null ? Set.copyOf(surprise.victims()) : Set.of();
    }

    // ------------------------------------------------------------------ notices

    /**
     * Continues after a notice has been shown: the same player rolls again if a roll is still owed, otherwise the turn
     * passes to the next player.
     *
     * @throws IllegalStateException if no notice is showing
     */
    public void acknowledgeNotice() {
        requirePhase(Phase.SHOWING_NOTICE);
        record(SavedGame.Step.NOTICE, 0, 0);
        notice = null;
        endAction();
    }

    /**
     * Team decision TD-05: when every legal move has the same effect (only one piece can move, several pieces stand
     * on the same square, or a 6 with only castle pieces able to move), there is no real choice, so the controller
     * may play the move without waiting for a click.
     *
     * @return the piece to move if the choice is forced, otherwise empty
     */
    public Optional<Piece> onlyMove() {
        if (phase != Phase.AWAITING_MOVE || legalMoves.isEmpty()) {
            return Optional.empty();
        }
        Move first = legalMoves.get(0);
        boolean allEquivalent = legalMoves.stream()
                .allMatch(m -> m.kind() == first.kind() && m.from() == first.from() && m.to() == first.to());
        return allEquivalent ? Optional.of(first.piece()) : Optional.empty();
    }

    // ------------------------------------------------------------------ ending early

    /**
     * A player quits the match (the "Quit Game" button) before it is decided. Only players who already brought all
     * four panthers home have a place, because only they finished by the rules; the others get no place. If nobody
     * finished yet, the match has no winner. A quit match is never saved to the game history (FR-56).
     *
     * @throws IllegalStateException if the match is already over
     */
    public void quit() {
        if (phase == Phase.GAME_OVER) {
            throw new IllegalStateException("The game is already over");
        }
        quitEarly = true;
        legalMoves = List.of();
        notice = null;
        finish();
    }

    // ------------------------------------------------------------------ internal steps

    /**
     * Puts a piece on its new place, captures (FR-33, FR-40), records a finished player (FR-41) and tells the
     * listeners.
     */
    private Move.Result applyMove(Move move) {
        Piece piece = move.piece();
        Player owner = piece.owner();
        List<Piece> captured = List.of();
        if (move.to() == Piece.IN_CASTLE) {
            piece.sendToCastle();
        } else {
            piece.setProgress(move.to());
            if (move.changesPosition() && chaos != Chaos.PEACE_ROUND) {
                // Teammates of a match of two teams do not eat each other; in a Peace round of a Chaos match
                // nobody is eaten.
                captured = Move.capturedBy(piece, players).stream()
                        .filter(victim -> !sameTeam(victim.owner(), owner)).toList();
                captured.forEach(Piece::sendToCastle);
            }
        }
        boolean pieceFinished = move.changesPosition() && piece.isFinished();
        if (!captured.isEmpty()) {
            boolean first = bigMoments.stream().noneMatch(m -> m.kind() == BigMoment.Kind.FIRST_BLOOD);
            bigMoments.add(new BigMoment(first ? BigMoment.Kind.FIRST_BLOOD : BigMoment.Kind.EATEN, round, owner,
                    captured.get(0).owner()));
        } else if (pieceFinished) {
            bigMoments.add(new BigMoment(BigMoment.Kind.HOME, round, owner, null));
        }
        boolean playerFinished = pieceFinished && owner.hasFinishedAll() && !ranking.contains(owner);
        if (playerFinished) {
            ranking.add(owner);
        }
        Move.Result result = new Move.Result(move, captured, pieceFinished, playerFinished);
        listeners.forEach(l -> l.pieceMoved(result));
        return result;
    }

    /**
     * A piece has just stopped on a new square: the square starts its effect for the piece's owner, if it has one.
     */
    private void resolveLanding(Piece piece) {
        Square square = piece.currentSquare();
        if (square == null) {
            endAction();
        } else {
            square.land(this, piece);
        }
    }

    /**
     * A question square was reached: asks the owner of the piece a question of the square's difficulty (FR-42).
     *
     * @param piece the piece on the question square
     * @param level difficulty of the question
     */
    void askQuestion(Piece piece, Level level) {
        // Chaos, Hard questions only: every question square asks a Hard question.
        askQuestion(piece, chaos == Chaos.HARD_QUESTIONS ? Level.HARD : level, null);
    }

    /**
     * Asks the owner of the piece a question of a difficulty and, in the admin's test mode, of a chosen topic.
     *
     * @param piece the piece the question is about
     * @param level difficulty of the question
     * @param topic the topic, or {@code null} for any topic
     * @throws java.util.NoSuchElementException if there is no such question; the game then stays as it was
     */
    private void askQuestion(Piece piece, Level level, Question.Topic topic) {
        Question next = questions.next(level, topic);
        Player player = piece.owner();
        effectPiece = piece;
        question = next;
        hiddenAnswers = Set.of();
        votes = List.of();
        phase = Phase.AWAITING_ANSWER;
        Question asked = question;
        listeners.forEach(l -> l.questionAsked(player, asked));
    }

    /**
     * @return the big moments of the match so far, in the order they happened: first blood, every panther eaten or
     *         brought home, three sixes, a player going out and the victory
     */
    public List<BigMoment> bigMoments() {
        return List.copyOf(bigMoments);
    }

    // ------------------------------------------------------------------ chaos

    /**
     * Switches Chaos on or off for this match. It is chosen before the first roll.
     *
     * @param on {@code true} for a Chaos match: every few rounds a chaos event rules one round
     */
    public void setChaos(boolean on) {
        chaosMode = on;
        if (!on) {
            chaos = null;
        }
    }

    /**
     * @return {@code true} if this is a Chaos match
     */
    public boolean hasChaos() {
        return chaosMode;
    }

    /**
     * @return the chaos event that rules the round now; empty in a round without one
     */
    public Optional<Chaos> chaos() {
        return Optional.ofNullable(chaos);
    }

    /**
     * Lets a chosen chaos event rule the round now, for the tests of the events.
     *
     * @param event the event, or {@code null} for a round without one
     */
    void rule(Chaos event) {
        chaos = event;
    }

    /**
     * A new round of a Chaos match began: the event of the round before is over. A new event comes in a round the
     * match draws: {@link #CHAOS_GAP_MIN} to {@link #CHAOS_GAP_MAX} rounds after the last one, and the first in one
     * of the rounds 2 to 4. The same event does not come twice in a row.
     */
    private void startChaosRound() {
        Chaos before = chaos;
        chaos = null;
        int gaps = CHAOS_GAP_MAX - CHAOS_GAP_MIN + 1;
        if (nextChaosRound == 0) {
            nextChaosRound = 2 + random.nextInt(gaps);
        }
        if (round >= nextChaosRound) {
            nextChaosRound = round + CHAOS_GAP_MIN + random.nextInt(gaps);
            List<Chaos> choices = new ArrayList<>(List.of(Chaos.values()));
            if (!level.hasMultiplierDie()) {
                choices.remove(Chaos.STEP_DIE_ONLY);
            }
            choices.remove(lastChaos);
            chaos = choices.get(random.nextInt(choices.size()));
            lastChaos = chaos;
            Chaos started = chaos;
            int ruled = round;
            listeners.forEach(l -> l.chaosStarted(started, ruled));
        } else if (before != null) {
            listeners.forEach(Listener::chaosEnded);
        }
    }

    /**
     * @param player a player of this match
     * @return how many questions in a row this player has answered right, up to now
     */
    public int streak(Player player) {
        return streaks.getOrDefault(player, 0);
    }

    /**
     * @param player a player of this match
     * @return the most questions in a row this player answered right in this match
     */
    public int bestStreak(Player player) {
        return bestStreaks.getOrDefault(player, 0);
    }

    /**
     * @param player a player of this match
     * @return how many lifelines this player has used in this match
     */
    public int lifelinesUsed(Player player) {
        return usedLifelines.getOrDefault(player, Set.of()).size();
    }

    // ------------------------------------------------------------------ lifelines

    /**
     * Switches the lifelines of this match on or off. With lifelines every player has 50:50, Ask the panther and Skip
     * once each.
     *
     * @param on {@code true} to play with lifelines
     */
    public void setLifelines(boolean on) {
        lifelines = on;
    }

    /**
     * @return {@code true} if this match is played with lifelines
     */
    public boolean hasLifelines() {
        return lifelines;
    }

    /**
     * @param player a player of this match
     * @return the lifelines this player can still use: none in a match without lifelines
     */
    public Set<Lifeline> lifelinesLeft(Player player) {
        if (!lifelines) {
            return Set.of();
        }
        Set<Lifeline> left = EnumSet.allOf(Lifeline.class);
        left.removeAll(usedLifelines.getOrDefault(player, Set.of()));
        return Collections.unmodifiableSet(left);
    }

    /**
     * @return the answers of the question on screen that 50:50 took away (their indexes); empty without 50:50
     */
    public Set<Integer> hiddenAnswers() {
        return hiddenAnswers;
    }

    /**
     * @return the share of the votes of the panthers for every answer of the question on screen, in percent (0 for an
     *         answer that 50:50 took away); empty if the panthers were not asked
     */
    public List<Integer> votes() {
        return votes;
    }

    /**
     * The player who has to answer uses one of their lifelines on the question on screen.
     * <ul>
     *     <li>50:50 takes two wrong answers away.</li>
     *     <li>Ask the panther shows a share of the votes on every answer that is still there; the right answer always
     *     gets the most votes.</li>
     *     <li>Skip puts another question of the same level in place of this one; the 50:50 and the votes of the old
     *     question go with it.</li>
     * </ul>
     *
     * @param lifeline the lifeline to use
     * @throws IllegalStateException if no question is waiting for an answer, the match is played without lifelines,
     *                               or this player has used this lifeline already
     */
    public void useLifeline(Lifeline lifeline) {
        requirePhase(Phase.AWAITING_ANSWER);
        Player player = effectPiece.owner();
        if (!lifelinesLeft(player).contains(Objects.requireNonNull(lifeline))) {
            throw new IllegalStateException(player.name() + " has no " + lifeline + " left");
        }
        record(SavedGame.Step.LIFELINE, lifeline.ordinal(), 0);
        usedLifelines.computeIfAbsent(player, p -> EnumSet.noneOf(Lifeline.class)).add(lifeline);
        switch (lifeline) {
            case FIFTY_FIFTY -> {
                List<Integer> wrong = new ArrayList<>();
                for (int i = 0; i < question.answers().size(); i++) {
                    if (i != question.correctIndex()) {
                        wrong.add(i);
                    }
                }
                // One wrong answer stays next to the right one.
                wrong.remove(random.nextInt(wrong.size()));
                hiddenAnswers = Set.copyOf(wrong);
                if (!votes.isEmpty()) {
                    votes = votesOfThePanthers();
                }
            }
            case ASK_THE_PANTHER -> votes = votesOfThePanthers();
            case SKIP -> {
                question = questions.next(question.level(), null);
                hiddenAnswers = Set.of();
                votes = List.of();
            }
        }
        listeners.forEach(l -> l.lifelineUsed(player, lifeline));
    }

    /**
     * @return 100 votes shared among the answers that are still there: the right answer gets 45 to 70 of them (55 to
     *         80 when only one other answer is left), the others share the rest, each fewer than the right one
     */
    private List<Integer> votesOfThePanthers() {
        int count = question.answers().size();
        int[] share = new int[count];
        List<Integer> others = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (i != question.correctIndex() && !hiddenAnswers.contains(i)) {
                others.add(i);
            }
        }
        int right = others.isEmpty() ? 100 : (others.size() == 1 ? 55 : 45) + random.nextInt(26);
        share[question.correctIndex()] = right;
        int rest = 100 - right;
        for (int k = 0; k < others.size(); k++) {
            int after = others.size() - 1 - k;
            // At least one vote and fewer than the right answer, for this answer and for every one after it.
            int least = Math.max(1, rest - after * (right - 1));
            int most = Math.min(right - 1, rest - after);
            int part = after == 0 ? rest : least + random.nextInt(most - least + 1);
            share[others.get(k)] = part;
            rest -= part;
        }
        return Arrays.stream(share).boxed().toList();
    }

    /**
     * A surprise square was reached: draws a surprise and shows it before it is applied (FR-46, FR-47).
     *
     * @param piece the piece on the surprise square
     */
    void drawSurprise(Piece piece) {
        showSurprise(piece, surprises.get());
    }

    /**
     * Shows a surprise before it is applied (FR-46, FR-47).
     *
     * @param piece the piece on the surprise square
     * @param drawn the surprise
     */
    private void showSurprise(Piece piece, Surprise drawn) {
        Player player = piece.owner();
        // An opponent's panther is sent back: never a teammate's, and never one of a player who is out.
        List<Piece> victims = drawn == Surprise.OPPONENT_BACK
                ? Move.piecesThatCanGoBack(player, players).stream()
                        .filter(victim -> !sameTeam(victim.owner(), player) && !eliminated.contains(victim.owner()))
                        .toList() : List.of();
        surprise = new SurpriseEvent(player, piece, drawn, victims, player == currentPlayer());
        phase = Phase.SHOWING_SURPRISE;
        SurpriseEvent event = surprise;
        listeners.forEach(l -> l.surpriseDrawn(event));
    }

    /**
     * Moves a piece because of a square effect (FR-43, FR-51). If it really moved, its new square can start another
     * effect in the same turn (FR-40).
     */
    private void moveByEffect(Piece piece, int steps, Move.Kind kind) {
        int target = Move.progressAfterEffect(piece, steps, players);
        Move move = new Move(piece, kind, piece.progress(), target);
        applyMove(move);
        if (move.changesPosition() && !piece.isFinished()) {
            resolveLanding(piece);
        } else {
            endAction();
        }
    }

    /**
     * Everything of the last action is resolved: end the game (FR-54), let the player roll again (FR-27, FR-53) or
     * pass the turn (FR-19).
     */
    void endAction() {
        effectPiece = null;
        // The classic match goes on until one player is left; two teams play until one team is home; an elimination
        // match also ends with the first player who brings all four panthers home.
        if (unfinishedPlayers().size() <= 1 || winningTeam().isPresent()
                || mode == Mode.ELIMINATION && !ranking.isEmpty()) {
            finish();
            return;
        }
        if (currentPlayer().hasFinishedAll()) {
            // A player who just finished has nothing left to move, so a 6 gives no extra roll.
            regularRollOwed = false;
            bonusRollsOwed = 0;
        }
        if (bonusRollsOwed > 0 || regularRollOwed) {
            startRoll(false);
        } else {
            advanceTurn();
        }
    }

    /**
     * Passes the turn clockwise to the next player who still has pieces to bring home (FR-19, FR-41). A player who
     * lost this turn through a surprise is shown a notice and skipped (FR-52). A player who won extra rolls in
     * another player's turn rolls them first, then the normal roll of the turn (FR-53); a skipped turn loses them.
     */
    private void advanceTurn() {
        consecutiveSixes = 0;
        bonusSixes = 0;
        regularRollOwed = false;
        bonusRollsOwed = 0;
        int roundBefore = round;
        do {
            currentIndex = (currentIndex + 1) % players.size();
            if (currentIndex == firstPlayerIndex) {
                round++;
            }
        } while (isOut(currentPlayer()));
        if (chaosMode && round != roundBefore) {
            startChaosRound();
        }
        if (skipNextTurn.remove(currentPlayer())) {
            extraRollsNextTurn.remove(currentPlayer());
            notice = createNotice(currentPlayer(), TurnNotice.Kind.LOST_TURN, Set.of());
            phase = Phase.SHOWING_NOTICE;
            TurnNotice raised = notice;
            listeners.forEach(l -> l.noticeRaised(raised));
            return;
        }
        Integer extraRolls = extraRollsNextTurn.remove(currentPlayer());
        if (extraRolls != null) {
            bonusRollsOwed = extraRolls;
            regularRollOwed = true;
        }
        startRoll(true);
    }


    /**
     * The next unfinished player's index without counting rounds (used to name the next player in notices).
     */
    private int nextUnfinished(int from) {
        int index = from;
        do {
            index = (index + 1) % players.size();
        } while (isOut(players.get(index)) && index != from);
        return index;
    }

    /**
     * Builds a notice; it names the player who plays next when the turn passes.
     */
    private TurnNotice createNotice(Player player, TurnNotice.Kind kind, Set<Move.NoMoveReason> reasons) {
        boolean rollsAgain = kind != TurnNotice.Kind.LOST_TURN && (regularRollOwed || bonusRollsOwed > 0);
        int self = players.indexOf(player);
        Player next = rollsAgain ? player : players.get(nextUnfinished(self));
        return new TurnNotice(player, kind, rollsAgain, Set.copyOf(reasons), next);
    }

    /**
     * Waits for the current player to roll.
     *
     * @param newTurn {@code false} when the same player rolls again
     */
    private void startRoll(boolean newTurn) {
        phase = Phase.AWAITING_ROLL;
        Player player = currentPlayer();
        listeners.forEach(l -> l.turnStarted(player, !newTurn));
    }

    /**
     * Ends the match and stops the clock. When the match was played to the end, the last player still playing ranks
     * last (FR-54); when it was quit, players who have not finished get no place.
     */
    private void finish() {
        if (!quitEarly) {
            // Every player who is home has a place, then the players still on the way.
            players.stream().filter(p -> p.hasFinishedAll() && !ranking.contains(p)).forEach(ranking::add);
            unfinishedPlayers().stream().filter(p -> !ranking.contains(p)).forEach(ranking::add);
            // The players who went out of an elimination match rank behind those who stayed, the last one out first.
            for (int i = eliminated.size() - 1; i >= 0; i--) {
                ranking.add(eliminated.get(i));
            }
            // The two players of the winning team rank first.
            winningTeam().ifPresent(team -> ranking.sort(Comparator.comparingInt(p -> team(p) == team ? 0 : 1)));
        }
        if (!quitEarly && !ranking.isEmpty()) {
            bigMoments.add(new BigMoment(BigMoment.Kind.VICTORY, round, ranking.get(0), null));
        }
        endedAt = clock.instant();
        phase = Phase.GAME_OVER;
        question = null;
        lastAnswer = null;
        surprise = null;
        List<Player> finalRanking = ranking();
        Duration duration = elapsed();
        listeners.forEach(l -> l.gameOver(finalRanking, duration));
    }

    /**
     * Players who still have panthers on the way.
     */
    private List<Player> unfinishedPlayers() {
        return players.stream().filter(p -> !isOut(p)).toList();
    }

    /**
     * @return {@code true} if the player takes no more turns: all four panthers are home, or the player went out of an
     *         elimination match
     */
    private boolean isOut(Player player) {
        return player.hasFinishedAll() || eliminated.contains(player);
    }

    /**
     * @return what every player did so far (captures, sixes, questions, ...)
     */
    public GameStats stats() {
        return stats;
    }

    /**
     * @return {@code true} if a player quit the match with {@link #quit()} before it was decided
     */
    public boolean wasQuitEarly() {
        return quitEarly;
    }

    /**
     * @return the winner: the first player who brought all four panthers home; empty while nobody has, and for a
     *         match that was quit before anybody finished
     */
    public Optional<Player> winner() {
        return ranking.isEmpty() ? Optional.empty() : Optional.of(ranking.get(0));
    }

    /**
     * @return the winners: in a 2 vs 2 match both players of the winning team, otherwise the winner alone; empty
     *         while nobody has won
     */
    public List<Player> winners() {
        if (mode == Mode.TEAMS && winningTeam().isPresent()) {
            int team = winningTeam().get();
            return ranking.stream().filter(p -> team(p) == team).toList();
        }
        return winner().map(List::of).orElse(List.of());
    }

    /**
     * Guards every action so that, for example, a double click cannot roll twice.
     */
    private void requirePhase(Phase expected) {
        if (phase != expected) {
            throw new IllegalStateException("Expected " + expected + " but game is in " + phase);
        }
    }

    // ------------------------------------------------------------------ queries

    /**
     * @return the level of this match
     */
    public Level level() {
        return level;
    }

    /**
     * @return a read-only window on this match for the screens: they can show it and listen to it, but not change it
     */
    public State state() {
        return state;
    }

    /**
     * @return the board of this match
     */
    public Board board() {
        return board;
    }

    /**
     * @return all players in clockwise turn order (not in the order they were entered)
     */
    public List<Player> players() {
        return players;
    }

    /**
     * @return the player whose turn it is
     */
    public Player currentPlayer() {
        return players.get(currentIndex);
    }

    /**
     * @return the player who must act now: the owner of the panther on the question or surprise square, the player
     *         who chooses the opponent panther (FR-49), otherwise the current player. In another player's turn this is
     *         an opponent whose panther was moved back onto such a square.
     */
    public Player playerToAct() {
        return switch (phase) {
            case AWAITING_ANSWER, SHOWING_ANSWER -> effectPiece != null ? effectPiece.owner() : currentPlayer();
            case SHOWING_SURPRISE, CHOOSING_VICTIM -> surprise != null ? surprise.player() : currentPlayer();
            default -> currentPlayer();
        };
    }

    /**
     * @return what the game is waiting for right now
     */
    public Phase phase() {
        return phase;
    }

    /**
     * @return the current round, starting at 1; a new round begins each time play returns to the first player
     *         (TD-07)
     */
    public int round() {
        return round;
    }

    /**
     * @return {@code true} once the match has ended
     */
    public boolean isOver() {
        return phase == Phase.GAME_OVER;
    }

    /**
     * @return the most recent roll, or empty before the first roll
     */
    public Optional<Dice.Roll> lastRoll() {
        return Optional.ofNullable(lastRoll);
    }

    /**
     * @return {@code true} if the most recent roll was a surprise extra roll with the UltraBoost die (FR-53)
     */
    public boolean lastRollWasBonus() {
        return lastRollWasBonus;
    }

    /**
     * @return {@code true} if the next roll of the current player is a surprise extra roll with the UltraBoost die
     */
    public boolean nextRollIsBonus() {
        return phase == Phase.AWAITING_ROLL && bonusRollsOwed > 0;
    }

    /**
     * @return how many faces the multiplier die of the next roll has: those of the level's die (0 on Easy), or of the
     *         UltraBoost die for a surprise extra roll (FR-53)
     */
    public int nextRollMultiplierFaces() {
        return nextRollIsBonus() ? Dice.ULTRA_BOOST_FACES : level.multiplierDieFaces();
    }

    /**
     * @return the moves allowed with the current roll (empty unless the game waits for a move)
     */
    public List<Move> legalMoves() {
        return legalMoves;
    }

    /**
     * @return the pieces the current player may click; only these are highlighted (FR-31)
     */
    public Set<Piece> movablePieces() {
        return legalMoves.stream().map(Move::piece).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @return the notice being shown, or empty
     */
    public Optional<TurnNotice> notice() {
        return Optional.ofNullable(notice);
    }

    /**
     * @return the question on screen, or empty
     */
    public Optional<Question> question() {
        return Optional.ofNullable(question);
    }

    /**
     * @return the surprise on screen or being resolved, or empty
     */
    public Optional<SurpriseEvent> surprise() {
        return Optional.ofNullable(surprise);
    }

    /**
     * @param player a player
     * @return {@code true} if that player will skip their next turn (FR-52)
     */
    public boolean losesNextTurn(Player player) {
        return skipNextTurn.contains(player);
    }

    /**
     * @return how many sixes in a row the current player has rolled this turn with the normal dice (FR-28)
     */
    public int consecutiveSixes() {
        return consecutiveSixes;
    }

    /**
     * @return the players who finished so far, best first; after the game ends, the full final ranking (FR-55). In a
     *         match that was quit only the players who finished have a place.
     */
    public List<Player> ranking() {
        return List.copyOf(ranking);
    }

    /**
     * @return the time since Start; it stops growing once the game is over (FR-04, FR-54)
     */
    public Duration elapsed() {
        return Duration.between(startedAt, endedAt != null ? endedAt : clock.instant());
    }

    /**
     * States of the turn state machine.
     */
    public enum Phase {
        /** The current player must press Roll. */
        AWAITING_ROLL,
        /** The current player must choose one of the legal moves. */
        AWAITING_MOVE,
        /** A question is on screen; the player must pick an answer (FR-42). */
        AWAITING_ANSWER,
        /** The answer feedback is on screen; Continue moves the piece (FR-44). */
        SHOWING_ANSWER,
        /** A surprise event is on screen; OK applies it (FR-47). */
        SHOWING_SURPRISE,
        /** The player must click the opponent piece to move back (FR-49). */
        CHOOSING_VICTIM,
        /** A turn notice is displayed; the controller calls {@link Game#acknowledgeNotice()} afterwards (FR-29). */
        SHOWING_NOTICE,
        /** The match has ended (FR-54). */
        GAME_OVER
    }

    /**
     * A short message the game shows when a turn ends without a normal move: the roll was useless (FR-29), it was the
     * third 6 in a row (FR-28), or the player loses this turn because of a surprise (FR-52). While a notice is
     * showing the game waits in {@link Game.Phase#SHOWING_NOTICE}; the controller calls
     * {@link Game#acknowledgeNotice()} after a moment.
     *
     * @param player     the player the notice is about
     * @param kind       why the turn could not continue normally
     * @param rollsAgain {@code true} if the same player rolls again afterwards (a 6 that could not be used)
     * @param reasons    for {@link Kind#NO_LEGAL_MOVE}: why no piece can move
     * @param nextPlayer the player who plays after the notice
     */
    public record TurnNotice(Player player, Kind kind, boolean rollsAgain, Set<Move.NoMoveReason> reasons,
                             Player nextPlayer) {

        /**
         * The reasons a notice can be shown.
         */
        public enum Kind {
            /** No piece can move with this roll (FR-29). */
            NO_LEGAL_MOVE,
            /** Third consecutive 6: the roll is cancelled (FR-28). */
            THIRD_SIX,
            /** The player skips this turn because of a "lose next turn" surprise (FR-52). */
            LOST_TURN
        }
    }

    /**
     * A given answer (FR-44).
     *
     * @param player      who answered
     * @param question    the question
     * @param chosenIndex index of the chosen answer
     * @param wasCorrect  {@code true} if it was the right answer
     */
    public record Answer(Player player, Question question, int chosenIndex, boolean wasCorrect) {
    }

    /**
     * A surprise square event (FR-46).
     *
     * @param player    the player whose piece stopped on the surprise square
     * @param piece     that piece
     * @param surprise  the drawn event
     * @param victims   for {@link Surprise#OPPONENT_BACK}: the opponent pieces that may be chosen; if empty, the event
     *                  is cancelled
     * @param inOwnTurn {@code true} if it is this player's turn; {@code false} if an opponent's surprise moved the
     *                  piece there, so an extra roll waits for this player's next turn
     */
    public record SurpriseEvent(Player player, Piece piece, Surprise surprise, List<Piece> victims,
                                boolean inOwnTurn) {

        /**
         * @return {@code true} if nothing happens: no opponent piece can be moved back
         */
        public boolean cancelled() {
            return surprise == Surprise.OPPONENT_BACK && victims.isEmpty();
        }
    }

    /**
     * Difficulty level chosen before a match starts; fixed for the whole match (FR-09). Each level knows the numbers
     * of its board (squares, stars, question and surprise squares) and of its dice.
     */
    public enum Level {
        EASY("Easy", 1, 52, 4, 4, 0, 0, 4, 0, "", 1),
        MEDIUM("Medium", 2, 116, 8, 8, 2, 2, 4, 3, "Boost", 2),
        HARD("Hard", 3, 188, 12, 12, 3, 3, 4, Dice.ULTRA_BOOST_FACES, Dice.ULTRA_BOOST_NAME, 3);

        private final String displayName;
        private final int sharedTracks;
        private final int sharedTrackSquares;
        private final int protectionSquares;
        private final int arrowSquares;
        private final int questionSquaresPerDifficulty;
        private final int surpriseSquares;
        private final int startSquares;
        private final int multiplierDieFaces;
        private final String multiplierDieName;
        private final int answerSteps;

        /**
         * @param displayName                  human-readable level name
         * @param sharedTracks                 number of shared tracks, one inside the other
         * @param sharedTrackSquares           number of shared-track squares (home lanes excluded)
         * @param protectionSquares            number of star (protection) squares
         * @param arrowSquares                 number of fixed arrow squares
         * @param questionSquaresPerDifficulty question squares per question difficulty (easy/medium/hard)
         * @param surpriseSquares              number of surprise squares
         * @param startSquares                 number of fixed start squares
         * @param multiplierDieFaces           faces of the multiplier die, or 0 when the level uses the step die only
         * @param multiplierDieName            display name of the multiplier die, or empty when there is none
         * @param answerSteps                  steps a question of this difficulty moves a piece (FR-43)
         */
        Level(String displayName, int sharedTracks, int sharedTrackSquares, int protectionSquares, int arrowSquares,
              int questionSquaresPerDifficulty, int surpriseSquares, int startSquares, int multiplierDieFaces,
              String multiplierDieName, int answerSteps) {
            this.displayName = displayName;
            this.sharedTracks = sharedTracks;
            this.sharedTrackSquares = sharedTrackSquares;
            this.protectionSquares = protectionSquares;
            this.arrowSquares = arrowSquares;
            this.questionSquaresPerDifficulty = questionSquaresPerDifficulty;
            this.surpriseSquares = surpriseSquares;
            this.startSquares = startSquares;
            this.multiplierDieFaces = multiplierDieFaces;
            this.multiplierDieName = multiplierDieName;
            this.answerSteps = answerSteps;
        }

        /**
         * @return human-readable level name
         */
        public String displayName() {
            return displayName;
        }

        /**
         * @return number of shared tracks, one inside the other: 1 on Easy, 2 on Medium, 3 on Hard
         */
        public int sharedTracks() {
            return sharedTracks;
        }

        /**
         * @return number of shared-track squares (home lanes excluded)
         */
        public int sharedTrackSquares() {
            return sharedTrackSquares;
        }

        /**
         * @return number of star (protection) squares
         */
        public int protectionSquares() {
            return protectionSquares;
        }

        /**
         * @return question squares per question difficulty (easy/medium/hard)
         */
        public int questionSquaresPerDifficulty() {
            return questionSquaresPerDifficulty;
        }

        /**
         * @return total number of question squares on the board
         */
        public int questionSquares() {
            return questionSquaresPerDifficulty * 3;
        }

        /**
         * @return number of surprise squares
         */
        public int surpriseSquares() {
            return surpriseSquares;
        }

        /**
         * @return faces of the multiplier die, or 0 when the level uses the step die only
         */
        public int multiplierDieFaces() {
            return multiplierDieFaces;
        }

        /**
         * @return display name of the multiplier die, or empty when there is none
         */
        public String multiplierDieName() {
            return multiplierDieName;
        }

        /**
         * @return how many steps a question of this difficulty moves a piece: forward for a right answer, back for
         *         a wrong one (FR-43)
         */
        public int answerSteps() {
            return answerSteps;
        }

        /**
         * @return {@code true} if this level rolls a Boost/UltraBoost die in addition to the step die
         */
        public boolean hasMultiplierDie() {
            return multiplierDieFaces > 0;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    /**
     * Keeps the actions of a match, so it can be saved and played again from the same start to continue it later
     * (F11).
     */
    public interface Recorder {

        /**
         * An action is about to be performed; nothing random has been drawn for it yet.
         *
         * @param step    the action
         * @param first   its first value (a player, or the number of an answer), or 0
         * @param second  its second value (the number of a panther), or 0
         * @param elapsed the playing time of the match so far
         */
        void before(SavedGame.Step step, int first, int second, Duration elapsed);
    }

    /**
     * Observer pattern (NFR-21): receives model events so views can update without the model knowing about Swing.
     * All methods have empty defaults; implement only what is needed.
     */
    public interface Listener {

        /**
         * Called after a roll; legal moves are already computed.
         *
         * @param player the roller
         * @param roll   the result
         */
        default void diceRolled(Player player, Dice.Roll roll) {
        }

        /**
         * Called after a move was applied to the model.
         *
         * @param result what happened
         */
        default void pieceMoved(Move.Result result) {
        }

        /**
         * Called when a roll cannot be used and a notice must be shown.
         *
         * @param notice the notice
         */
        default void noticeRaised(Game.TurnNotice notice) {
        }

        /**
         * Called when a player must roll, either at the start of their turn or for an extra roll.
         *
         * @param player    the player to roll
         * @param extraRoll {@code true} if this is an extra roll within the same turn
         */
        default void turnStarted(Player player, boolean extraRoll) {
        }

        /**
         * Called when a piece stopped on a question square and the question must be shown (FR-42).
         *
         * @param player   the player who must answer
         * @param question the question
         */
        default void questionAsked(Player player, Question question) {
        }

        /**
         * Called when the question was answered; the feedback must be shown until Continue (FR-44).
         *
         * @param answer the answer and whether it was right
         */
        default void questionAnswered(Game.Answer answer) {
        }

        /**
         * Called when the player who answers used a lifeline; the question window shows what it did. After Skip the
         * question on screen is another one.
         *
         * @param player   the player who used it
         * @param lifeline the lifeline
         */
        default void lifelineUsed(Player player, Lifeline lifeline) {
        }

        /**
         * Called when a chaos event starts to rule a round of a Chaos match.
         *
         * @param event the event
         * @param round the round it rules
         */
        default void chaosStarted(Chaos event, int round) {
        }

        /**
         * Called when the round of a chaos event is over and the next round has none.
         */
        default void chaosEnded() {
        }

        /**
         * Called when a piece stopped on a surprise square; the event must be shown until OK (FR-46, FR-47).
         *
         * @param event the drawn event
         */
        default void surpriseDrawn(Game.SurpriseEvent event) {
        }

        /**
         * Called when the player must click the opponent piece to move back (FR-49).
         *
         * @param event the surprise, with the pieces that may be chosen
         */
        default void victimRequested(Game.SurpriseEvent event) {
        }

        /**
         * Called when the step die was rolled for the chosen opponent piece, just before it moves back (FR-49).
         *
         * @param victim   the chosen piece
         * @param stepRoll the step-die value
         * @param steps    squares it goes back: half the roll, rounded up
         */
        default void victimRolled(Piece victim, int stepRoll, int steps) {
        }

        /**
         * A player went out of an elimination match; their panthers have left the board.
         *
         * @param player the player who is out
         */
        default void playerEliminated(Player player) {
        }

        /**
         * Called once when the match ends.
         *
         * @param ranking  players from first to last place
         * @param duration time from Start to completion
         */
        default void gameOver(List<Player> ranking, Duration duration) {
        }

        /**
         * Called when the admin changed a test game by hand, for example put a panther on another square, so the
         * screens draw it again.
         */
        default void testChanged() {
        }
    }

    /**
     * The admin's controls of a test game (NFR-30). Each control only works while the game waits for a roll, so a
     * question, surprise or move on screen is never cut off. A control never throws for a choice that does not fit
     * the game: it leaves the game as it was and answers with an {@link Outcome} that says why.
     */
    public final class TestControls {

        /**
         * What the game answers to a choice of the admin.
         */
        public enum Outcome {
            /** The choice was carried out. */
            DONE,
            /** Refused: the game does not wait for a roll now. */
            NOT_NOW,
            /** Refused: a value of the choice does not fit the dice, the panther or the player whose turn it is. */
            DOES_NOT_FIT,
            /** Refused: the current player has no panther on the board. */
            NO_PANTHER_ON_BOARD,
            /** Refused: the question bank has no question of that difficulty about that topic. */
            NO_SUCH_QUESTION;

            /**
             * @return {@code true} if the choice was carried out
             */
            public boolean isDone() {
                return this == DONE;
            }
        }

        /** The rolls the admin chose; they are used before the real dice roll again. */
        private final Deque<Dice.Roll> chosenRolls;

        /**
         * @param chosenRolls the queue shared with the dice of the test game
         */
        private TestControls(Deque<Dice.Roll> chosenRolls) {
            this.chosenRolls = chosenRolls;
        }

        /**
         * Chooses the result of the next roll.
         *
         * @param step       step-die value, 1–6
         * @param multiplier Boost or UltraBoost value (1 to the faces of the level's die), or 0 on Easy
         * @return {@link Outcome#DONE}, or {@link Outcome#DOES_NOT_FIT} if a value does not fit the dice of this level
         */
        public Outcome setNextRoll(int step, int multiplier) {
            boolean bonusNext = bonusRollsOwed > 0;
            int faces = bonusNext ? Dice.ULTRA_BOOST_FACES : level.multiplierDieFaces();
            if (step < 1 || step > Dice.STEP_DIE_FACES
                    || (faces == 0 ? multiplier != Dice.Roll.NO_MULTIPLIER : multiplier < 1 || multiplier > faces)) {
                return Outcome.DOES_NOT_FIT;
            }
            chosenRolls.clear();
            chosenRolls.add(new Dice.Roll(step, multiplier));
            return Outcome.DONE;
        }

        /**
         * @return the chosen next roll, or empty if the dice roll normally
         */
        public Optional<Dice.Roll> chosenRoll() {
            return Optional.ofNullable(chosenRolls.peek());
        }

        /**
         * Puts a panther on a square of its path, or back in its castle, without any effect of that square.
         *
         * @param piece    a panther of the game
         * @param progress {@link Piece#IN_CASTLE}, or a square of its path before its home square
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#DOES_NOT_FIT} if the panther is not in this game, or the square is not on its path or
         *         is its home square
         */
        public Outcome placePiece(Piece piece, int progress) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            if (!players.contains(piece.owner()) || progress < Piece.IN_CASTLE || progress >= piece.lastIndex()) {
                return Outcome.DOES_NOT_FIT;
            }
            if (progress == Piece.IN_CASTLE) {
                piece.sendToCastle();
            } else {
                piece.setProgress(progress);
            }
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Moves one of the current player's panthers this many squares now, as a real move: the normal movement rules
         * apply (a Double Block stops it, the home square needs the exact count), it captures, and the square it stops
         * on starts its question or surprise. Afterwards the same player rolls again, as after a 6, so the admin can go
         * on testing with that player.
         *
         * @param piece a panther of the current player that is on the board
         * @param steps squares to move: positive forward, negative back (not 0)
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#DOES_NOT_FIT} if it is not a panther of the current player, it is in its castle or
         *         home, or it cannot move that far
         */
        public Outcome movePiece(Piece piece, int steps) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            if (piece.owner() != currentPlayer() || piece.isInCastle() || piece.isFinished()) {
                return Outcome.DOES_NOT_FIT;
            }
            int target = steps == 0 ? piece.progress() : Move.progressAfterEffect(piece, steps, players);
            if (target == piece.progress()) {
                return Outcome.DOES_NOT_FIT;
            }
            regularRollOwed = true;
            Move move = new Move(piece, steps > 0 ? Move.Kind.FULL : Move.Kind.SURPRISE_BACK, piece.progress(), target);
            applyMove(move);
            if (piece.isFinished()) {
                endAction();
            } else {
                resolveLanding(piece);
            }
            return Outcome.DONE;
        }

        /**
         * Asks the current player a question of a difficulty now, about their panther that is furthest on the board.
         *
         * @param difficulty the difficulty of the question
         * @return as {@link #askQuestion(Level, Question.Topic)} for any topic
         */
        public Outcome askQuestion(Level difficulty) {
            return askQuestion(difficulty, null);
        }

        /**
         * Asks the current player a question of a difficulty and a topic now, about their panther that is furthest on
         * the board. A wrong or right answer then plays by the normal rules of that difficulty.
         *
         * @param difficulty the difficulty of the question
         * @param topic      the topic of the question, or {@code null} for any topic
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#NO_PANTHER_ON_BOARD} if the current player has no panther on the board;
         *         {@link Outcome#NO_SUCH_QUESTION} if the question bank has no question of that difficulty about that
         *         topic
         */
        public Outcome askQuestion(Level difficulty, Question.Topic topic) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            Optional<Piece> piece = pieceOnBoard();
            if (piece.isEmpty()) {
                return Outcome.NO_PANTHER_ON_BOARD;
            }
            try {
                Game.this.askQuestion(piece.get(), difficulty, topic);
            } catch (NoSuchElementException noSuchQuestion) {
                return Outcome.NO_SUCH_QUESTION;
            }
            return Outcome.DONE;
        }

        /**
         * Shows a surprise now for the current player's panther that is furthest on the board.
         *
         * @param kind the surprise
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#NO_PANTHER_ON_BOARD} if the current player has no panther on the board
         */
        public Outcome drawSurprise(Surprise kind) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            Optional<Piece> piece = pieceOnBoard();
            if (piece.isEmpty()) {
                return Outcome.NO_PANTHER_ON_BOARD;
            }
            showSurprise(piece.get(), kind);
            return Outcome.DONE;
        }

        /**
         * Gives the turn to a player, who rolls next: each step of the tutorial starts with the turn of the player
         * who learns, whatever the computer did before.
         *
         * @param player the player
         * @return {@link Outcome#DONE}, or {@link Outcome#DOES_NOT_FIT} for a player who is not playing
         */
        public Outcome giveTurn(Player player) {
            if (isOver() || !players.contains(player) || isOut(player)) {
                return Outcome.DOES_NOT_FIT;
            }
            currentIndex = players.indexOf(player);
            notice = null;
            question = null;
            lastAnswer = null;
            surprise = null;
            legalMoves = List.of();
            consecutiveSixes = 0;
            bonusSixes = 0;
            regularRollOwed = false;
            bonusRollsOwed = 0;
            startRoll(true);
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Puts a panther of a player at home, as if it had walked all the way (the last step of the tutorial).
         *
         * @param piece the panther
         * @return {@link Outcome#DONE}, or {@link Outcome#NOT_NOW} while the game does not wait for a roll
         */
        public Outcome placeHome(Piece piece) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            if (!players.contains(piece.owner())) {
                return Outcome.DOES_NOT_FIT;
            }
            piece.setProgress(piece.lastIndex());
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Changes a square of the shared track to another kind, so the admin can test what happens there: a question
         * square of a difficulty, a surprise square, a star or a plain square. Start squares and arrows keep their
         * kind. A panther standing on it stays; the new square works the next time a panther stops on it.
         *
         * @param square        a square of the shared track
         * @param type          {@link Square.Type#QUESTION}, {@link Square.Type#SURPRISE}, {@link Square.Type#STAR} or
         *                      {@link Square.Type#REGULAR}
         * @param questionLevel the difficulty of a question square; ignored for the other kinds
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#DOES_NOT_FIT} if the square is not on the shared track, is a start square or an arrow,
         *         the kind is another one, a question square has no difficulty, or this level has no questions and
         *         surprises
         */
        public Outcome changeSquare(Square square, Square.Type type, Level questionLevel) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            boolean onTrack = board.sharedTrack().stream().anyMatch(s -> s == square);
            boolean fixed = square.type() == Square.Type.START || square.type() == Square.Type.ARROW;
            boolean kind = type == Square.Type.QUESTION || type == Square.Type.SURPRISE || type == Square.Type.STAR
                    || type == Square.Type.REGULAR;
            boolean special = type == Square.Type.QUESTION || type == Square.Type.SURPRISE;
            if (!onTrack || fixed || !kind || type == Square.Type.QUESTION && questionLevel == null
                    || special && level.questionSquares() == 0) {
                return Outcome.DOES_NOT_FIT;
            }
            board.replaceSquare(square, Square.create(square.id(), type, square.position(), null,
                    type == Square.Type.QUESTION ? questionLevel : null));
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Puts a whole board of the board editor on the board of this test game.
         *
         * @param design a board of the level of this game
         * @return {@link Outcome#DONE}; {@link Outcome#NOT_NOW} if the game does not wait for a roll;
         *         {@link Outcome#DOES_NOT_FIT} if the board is of another level
         */
        public Outcome applyDesign(BoardDesign design) {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            try {
                design.applyTo(board);
            } catch (IllegalArgumentException e) {
                return Outcome.DOES_NOT_FIT;
            }
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Gives the board of this test game a look from the board editor. The rules do not change, so the look
         * can be set at any moment of the game.
         *
         * @param look the look of the board
         * @return {@link Outcome#DONE}
         */
        public Outcome changeLook(BoardLook look) {
            board.setLook(look);
            listeners.forEach(Listener::testChanged);
            return Outcome.DONE;
        }

        /**
         * Ends the game now, as if it had been played to the end: players who finished keep their places, the others
         * follow by how far their panthers got.
         *
         * @return {@link Outcome#DONE}, or {@link Outcome#NOT_NOW} if the game does not wait for a roll
         */
        public Outcome finishNow() {
            if (phase != Phase.AWAITING_ROLL) {
                return Outcome.NOT_NOW;
            }
            unfinishedPlayers().stream()
                    .filter(p -> !ranking.contains(p))
                    .sorted(Comparator.comparingInt(TestControls::distance).reversed())
                    .forEach(ranking::add);
            finish();
            return Outcome.DONE;
        }

        /**
         * How far all panthers of a player got together, castle panthers counting as 0.
         */
        private static int distance(Player player) {
            return player.pieces().stream().mapToInt(p -> Math.max(0, p.progress() + 1)).sum();
        }

        /**
         * @return the current player's panther that is furthest on the board, not yet home; empty if there is none
         */
        private Optional<Piece> pieceOnBoard() {
            return currentPlayer().pieces().stream()
                    .filter(p -> !p.isInCastle() && !p.isFinished())
                    .max(Comparator.comparingInt(Piece::progress));
        }
    }

    /**
     * The inactivity timer of FR-30. It measures how long the current player has done nothing:
     * <ul>
     *     <li>every roll and every move starts it again ({@link #reset()});</li>
     *     <li>the screen shows the seconds left for the whole turn; after 30 idle seconds it enters the warning phase
     *         ({@link #isWarning()}) and the players are warned; the last 10 seconds are urgent ({@link #isUrgent()});
     *         </li>
     *     <li>after 60 idle seconds it expires and the controller lets the computer play for the player
     *         ({@link Move#chooseMove}, TD-15).</li>
     * </ul>
     * The timer never reads the system clock itself. The controller feeds in the time that passed with
     * {@link #tick(long)}, and simply stops feeding it while the timer must pause (notices, animations, questions,
     * surprises, the Rules window). That keeps the class deterministic and easy to unit-test.
     */
    public static final class TurnTimer {

        /** Time left at which the countdown turns red. */
        private static final long URGENT_MILLIS = 10_000;

        private long limitMillis;
        private long warningMillis;
        private final long standardWarningMillis;
        private long remainingMillis;

        /**
         * Creates a timer that starts full.
         *
         * @param limitSeconds   idle seconds until the timer expires
         * @param warningSeconds seconds still left when the warning (visible countdown) starts
         * @throws IllegalArgumentException if the limit is not positive or the warning does not fit inside it
         */
        public TurnTimer(int limitSeconds, int warningSeconds) {
            if (limitSeconds <= 0 || warningSeconds <= 0 || warningSeconds > limitSeconds) {
                throw new IllegalArgumentException("Invalid turn timer: " + limitSeconds + "/" + warningSeconds);
            }
            this.limitMillis = limitSeconds * 1000L;
            this.warningMillis = warningSeconds * 1000L;
            this.standardWarningMillis = warningMillis;
            this.remainingMillis = limitMillis;
        }

        /**
         * Changes the length of every turn from now on, for the test mode (NFR-30), and starts the countdown again
         * with it. The warning comes at the usual time, or at once if the turn is shorter than that.
         *
         * @param limitSeconds seconds per turn, at least 1
         * @throws IllegalArgumentException if it is less than 1
         */
        public void setLimitSeconds(int limitSeconds) {
            if (limitSeconds <= 0) {
                throw new IllegalArgumentException("Invalid turn time: " + limitSeconds);
            }
            limitMillis = limitSeconds * 1000L;
            warningMillis = Math.min(standardWarningMillis, limitMillis);
            remainingMillis = limitMillis;
        }

        /**
         * Sets how much time the current turn has left, for the test mode (NFR-30).
         *
         * @param seconds seconds left; kept between 0 and the length of a turn
         */
        public void setRemainingSeconds(int seconds) {
            remainingMillis = Math.max(0, Math.min(limitMillis, seconds * 1000L));
        }

        /**
         * @return the length of a turn in seconds
         */
        public int limitSeconds() {
            return (int) (limitMillis / 1000);
        }

        /**
         * @return a timer with the SRS values: 60 s limit, countdown shown for the last 30 s
         */
        public static TurnTimer standard() {
            return new TurnTimer(Game.TURN_TIME_LIMIT_SECONDS, Game.TURN_WARNING_SECONDS);
        }

        /**
         * Starts counting from the full limit again. Called after every roll, every move and at the start of each turn.
         */
        public void reset() {
            remainingMillis = limitMillis;
        }

        /**
         * Lets time pass. The remaining time never drops below zero, and negative values are ignored so a clock glitch
         * cannot add time.
         *
         * @param elapsedMillis milliseconds that passed while the player could have acted
         */
        public void tick(long elapsedMillis) {
            remainingMillis = Math.max(0, remainingMillis - Math.max(0, elapsedMillis));
        }

        /**
         * @return milliseconds left until the computer takes over
         */
        public long remainingMillis() {
            return remainingMillis;
        }

        /**
         * @return whole seconds left, rounded up, so the display shows 30 when the countdown appears and 1 just before
         *         the computer takes over
         */
        public int remainingSeconds() {
            return (int) ((remainingMillis + 999) / 1000);
        }

        /**
         * How full the countdown ring is. The ring is shown for the whole turn, so it is measured against the whole
         * limit (60 s).
         *
         * @return 1.0 at the start of a turn, falling to 0.0 when the computer takes over
         */
        public double fractionLeft() {
            return (double) remainingMillis / limitMillis;
        }

        /**
         * @return {@code true} in the last 10 seconds, when the countdown turns red
         */
        public boolean isUrgent() {
            return remainingMillis <= URGENT_MILLIS;
        }

        /**
         * @return {@code true} once the player has been idle long enough that the countdown must be shown
         */
        public boolean isWarning() {
            return remainingMillis <= warningMillis;
        }

        /**
         * @return {@code true} when no time is left and the turn must pass
         */
        public boolean isExpired() {
            return remainingMillis == 0;
        }
    }

    /**
     * What the screens may read of a match. The screens get the match only through this interface, so they can show
     * it and listen to it, but never change it; every change goes through a controller.
     */
    public interface State {

        /**
         * Registers a screen or controller that wants to hear about game events.
         *
         * @param listener the observer to notify
         */
        void addListener(Listener listener);

        /**
         * @return the player whose turn it is
         */
        Player currentPlayer();

        /**
         * Team decision TD-05: when every legal move has the same effect (only one piece can move, several pieces stand
         * on the same square, or a 6 with only castle pieces able to move), there is no real choice, so the controller
         * may play the move without waiting for a click.
         *
         * @return the piece to move if the choice is forced, otherwise empty
         */
        Optional<Piece> onlyMove();

        /**
         * @return {@code true} once the match has ended
         */
        boolean isOver();

        /**
         * @return the most recent roll, or empty before the first roll
         */
        Optional<Dice.Roll> lastRoll();

        /**
         * @return the level of this match
         */
        Level level();

        /**
         * @return {@code true} if the next roll of the current player is a surprise extra roll with the UltraBoost die
         */
        boolean nextRollIsBonus();

        /**
         * @return how many faces the multiplier die of the next roll has: those of the level's die (0 on Easy), or of
         *         the UltraBoost die for a surprise extra roll (FR-53)
         */
        int nextRollMultiplierFaces();

        /**
         * @return what the game is waiting for right now
         */
        Phase phase();

        /**
         * @return {@code true} if this match is played with lifelines
         */
        boolean hasLifelines();

        /**
         * @return {@code true} if this is a Chaos match
         */
        boolean hasChaos();

        /**
         * @return the big moments of the match so far, in the order they happened
         */
        List<BigMoment> bigMoments();

        /**
         * @return the chaos event that rules the round now; empty in a round without one
         */
        Optional<Chaos> chaos();

        /**
         * @param player a player of this match
         * @return the lifelines this player can still use
         */
        Set<Lifeline> lifelinesLeft(Player player);

        /**
         * @return the answers of the question on screen that 50:50 took away
         */
        Set<Integer> hiddenAnswers();

        /**
         * @return the share of the votes of the panthers for every answer, in percent; empty if they were not asked
         */
        List<Integer> votes();
    

        /**
         * @return the board of this match
         */
        Board board();

        /**
         * @return the moves allowed with the current roll (empty unless the game waits for a move)
         */
        List<Move> legalMoves();

        /**
         * @return the pieces the current player may click; only these are highlighted (FR-31)
         */
        Set<Piece> movablePieces();

        /**
         * @return the notice being shown, or empty
         */
        Optional<TurnNotice> notice();

        /**
         * @return all players in clockwise turn order (not in the order they were entered)
         */
        List<Player> players();

        /**
         * @return the players who finished so far, best first; after the game ends, the full final ranking (FR-55).
         *         In a match that was quit only the players who finished have a place.
         */
        List<Player> ranking();

        /**
         * @return {@code true} if a player quit the match before it was decided
         */
        boolean wasQuitEarly();

        /**
         * @return the winner, or empty while nobody has finished (and for a match quit before anybody finished)
         */
        Optional<Player> winner();

        /**
         * @return how the match is played
         */
        Mode mode();

        /**
         * @param player a player of the match
         * @return the number of the player's team (see {@link Game#team})
         */
        int team(Player player);

        /**
         * @param team 0 or 1
         * @return the color of the team in a match of two teams
         */
        Player.Color teamColor(int team);

        /**
         * @return the team that won a match of two teams, or empty (see {@link Game#winningTeam})
         */
        Optional<Integer> winningTeam();

        /**
         * @return the players who are out of an elimination match, in the order they went out
         */
        List<Player> eliminated();

        /**
         * @return the playing time until the next player goes out, or empty (see {@link Game#timeToNextElimination})
         */
        Optional<Duration> timeToNextElimination();

        /**
         * @return the players still in an elimination match, safest first; the last one is next out
         */
        List<Player> eliminationOrder();

        /**
         * Stops notifying an observer, for example when the game screen is closed.
         *
         * @param listener the observer to remove
         */
        void removeListener(Listener listener);

        /**
         * @return the current round, starting at 1; a new round begins each time play returns to the first player
         *         (TD-07)
         */
        int round();

        /**
         * @return what every player did so far (captures, sixes, questions, ...)
         */
        GameStats stats();

        /**
         * @return the pieces the player may choose for the "move an opponent back" surprise, or an empty set
         */
        Set<Piece> victimChoices();
    

        /**
         * @return the time since Start; it stops growing once the game is over (FR-04, FR-54)
         */
        Duration elapsed();

        /**
         * @return {@code true} if the most recent roll was a surprise extra roll with the UltraBoost die (FR-53)
         */
        boolean lastRollWasBonus();

        /**
         * @return {@code true} for a test game of the admin's test mode
         */
        boolean isTestGame();

        /**
         * @return how close the match is to its end, 0–2, for the music
         */
        int tension();
    }

    /**
     * The read-only window on this match that {@link #state()} hands out: every method only reads the match, or adds
     * or removes a listener.
     */
    private final class ReadOnlyState implements State {

        @Override
        public void addListener(Listener listener) {
            Game.this.addListener(listener);
        }

        @Override
        public Player currentPlayer() {
            return Game.this.currentPlayer();
        }

        @Override
        public Optional<Piece> onlyMove() {
            return Game.this.onlyMove();
        }

        @Override
        public boolean isOver() {
            return Game.this.isOver();
        }

        @Override
        public Optional<Dice.Roll> lastRoll() {
            return Game.this.lastRoll();
        }

        @Override
        public Level level() {
            return Game.this.level();
        }

        @Override
        public boolean nextRollIsBonus() {
            return Game.this.nextRollIsBonus();
        }

        @Override
        public int nextRollMultiplierFaces() {
            return Game.this.nextRollMultiplierFaces();
        }

        @Override
        public Phase phase() {
            return Game.this.phase();
        }

        @Override
        public boolean hasLifelines() {
            return Game.this.hasLifelines();
        }

        @Override
        public boolean hasChaos() {
            return Game.this.hasChaos();
        }

        @Override
        public List<BigMoment> bigMoments() {
            return Game.this.bigMoments();
        }

        @Override
        public Optional<Chaos> chaos() {
            return Game.this.chaos();
        }

        @Override
        public Set<Lifeline> lifelinesLeft(Player player) {
            return Game.this.lifelinesLeft(player);
        }

        @Override
        public Set<Integer> hiddenAnswers() {
            return Game.this.hiddenAnswers();
        }

        @Override
        public List<Integer> votes() {
            return Game.this.votes();
        }

        @Override
        public Board board() {
            return Game.this.board();
        }

        @Override
        public List<Move> legalMoves() {
            return Game.this.legalMoves();
        }

        @Override
        public Set<Piece> movablePieces() {
            return Game.this.movablePieces();
        }

        @Override
        public Optional<TurnNotice> notice() {
            return Game.this.notice();
        }

        @Override
        public List<Player> players() {
            return Game.this.players();
        }

        @Override
        public List<Player> ranking() {
            return Game.this.ranking();
        }

        @Override
        public boolean wasQuitEarly() {
            return Game.this.wasQuitEarly();
        }

        @Override
        public Optional<Player> winner() {
            return Game.this.winner();
        }

        @Override
        public Mode mode() {
            return Game.this.mode();
        }

        @Override
        public int team(Player player) {
            return Game.this.team(player);
        }

        @Override
        public Player.Color teamColor(int team) {
            return Game.this.teamColor(team);
        }

        @Override
        public Optional<Integer> winningTeam() {
            return Game.this.winningTeam();
        }

        @Override
        public List<Player> eliminated() {
            return Game.this.eliminated();
        }

        @Override
        public Optional<Duration> timeToNextElimination() {
            return Game.this.timeToNextElimination();
        }

        @Override
        public List<Player> eliminationOrder() {
            return Game.this.eliminationOrder();
        }

        @Override
        public void removeListener(Listener listener) {
            Game.this.removeListener(listener);
        }

        @Override
        public int round() {
            return Game.this.round();
        }

        @Override
        public GameStats stats() {
            return Game.this.stats();
        }

        @Override
        public Set<Piece> victimChoices() {
            return Game.this.victimChoices();
        }

        @Override
        public Duration elapsed() {
            return Game.this.elapsed();
        }

        @Override
        public boolean lastRollWasBonus() {
            return Game.this.lastRollWasBonus();
        }

        @Override
        public boolean isTestGame() {
            return Game.this.isTestGame();
        }

        @Override
        public int tension() {
            return Game.this.tension();
        }
    }
}
