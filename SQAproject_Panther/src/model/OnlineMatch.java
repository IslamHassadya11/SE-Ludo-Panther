package model;


import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * One online match as one computer sees it. Every computer in the room builds the same {@link Game} from what the
 * room server sent when the host pressed Start, and then performs the same actions in the same order. Because the
 * rules of the game are in the model and all random choices come from one shared random source
 * ({@link SharedRandom}), every computer always shows the same board, dice, questions and surprises.
 * <ul>
 *     <li>The rules are not copied: the match plays through the same {@link Game} as a match at one computer.</li>
 *     <li>An action is performed only if the game allows it now and it came from the computer that may act for that
 *         player; anything else is ignored, on every computer alike.</li>
 *     <li>The computer of the player who must act sends that player's actions. When a player has left or lost the
 *         connection, the computer plays for them (TD-15) and the first player who is still connected sends those
 *         actions.</li>
 * </ul>
 */
public final class OnlineMatch {

    /** The most bytes the questions of a room may have once unpacked: many times a bank of hundreds of questions. */
    static final int MAX_QUESTION_BYTES = 8 * 1024 * 1024;

    /**
     * The actions of a match that are sent through the room.
     */
    public enum Action {
        /** The dice are rolled. */
        ROLL(true),
        /** A panther moves. Values: the player (number in turn order) and the number of the panther. */
        MOVE(true),
        /** A panther of an opponent is chosen to move back (FR-49). Values: its player and its number. */
        VICTIM(true),
        /** An answer to the question is chosen. Value: the number of the answer, from 0. */
        ANSWER(true),
        /** Continue is pressed in the question window. */
        CONTINUE(true),
        /** OK is pressed in the surprise window. */
        SURPRISE(true),
        /** The notice in the middle of the board is closed. */
        NOTICE(true),
        /** The turn time of a player ran out: the computer plays the rest of this turn (TD-15). Value: the player. */
        AUTO_ON(false),
        /** The player took the control back from the computer (TD-15). Value: the player. */
        AUTO_OFF(false),
        /**
         * The player who answers uses a lifeline, in a match the host started with lifelines. Value: the number of
         * the lifeline in {@link Game.Lifeline}.
         */
        LIFELINE(true);

        private final boolean changesGame;

        Action(boolean changesGame) {
            this.changesGame = changesGame;
        }

        /**
         * @return {@code true} if the action is a step of the game itself; {@code false} if it only says who plays
         */
        public boolean changesGame() {
            return changesGame;
        }
    }

    /**
     * An action with its values.
     *
     * @param action what is done
     * @param first  the first value of the action, or 0
     * @param second the second value of the action, or 0
     */
    public record Command(Action action, int first, int second) {

        /**
         * @param action an action without values
         */
        public Command(Action action) {
            this(action, 0, 0);
        }

        /**
         * @return the command as text, for the room server
         */
        public String encode() {
            return action.name() + " " + first + " " + second;
        }

        /**
         * @param text a text written by {@link #encode()}
         * @return the command, or empty if the text is not a command
         */
        public static Optional<Command> parse(String text) {
            try {
                String[] parts = text.strip().split(" ");
                return Optional.of(new Command(Action.valueOf(parts[0]), Integer.parseInt(parts[1]),
                        Integer.parseInt(parts[2])));
            } catch (RuntimeException ex) {
                return Optional.empty();
            }
        }
    }

    /**
     * The random source of an online match. Every computer in the room starts it from the same number, and before
     * every action mixes in a number the room server chose for that action, so:
     * <ul>
     *     <li>all computers get the same dice, questions and surprises;</li>
     *     <li>nobody can work out the next roll, because the server chooses its number only after the action was
     *         sent.</li>
     * </ul>
     */
    public static final class SharedRandom implements RandomGenerator {

        private long state;

        /**
         * @param seed the number the room server chose for this match
         */
        public SharedRandom(long seed) {
            this.state = mix(seed);
        }

        /**
         * Mixes in the number the room server chose for the next action.
         *
         * @param salt that number
         */
        public void stir(long salt) {
            state = mix(state ^ mix(salt + 0x632BE59BD9B4E019L));
        }

        @Override
        public long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            return mix(state);
        }

        /**
         * Spreads the bits of a number (the SplitMix64 finalizer).
         */
        private static long mix(long value) {
            long z = value;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            return z ^ (z >>> 31);
        }
    }

    /**
     * Performs the actions of a match that is watched again from a recording, in place of the game of a room.
     */
    interface Tape {

        /**
         * @param command the action the screen was given
         * @return {@code true} if it was performed
         */
        boolean perform(Command command);
    }

    private final Game game;
    private final SharedRandom rng;
    /** Performs the actions of a match that is watched again; {@code null} for a match of a room. */
    private final Tape tape;
    /** The room seat of every player of the game, in the turn order of {@link Game#players()}. */
    private final List<Integer> seats = new ArrayList<>();
    /** For every player of the game: {@code false} once they left or while their connection is lost. */
    private final List<Boolean> present = new ArrayList<>();
    /** How many actions of the room were handled so far (also the ones that were ignored). */
    private int handled;

    /**
     * Builds the match every computer in the room starts with.
     *
     * @param start the START event of the room
     * @throws IllegalArgumentException if the event cannot start a match
     */
    public OnlineMatch(RoomMessages.Event start) {
        if (start.type() != RoomMessages.Type.START) {
            throw new IllegalArgumentException("Not a START event");
        }
        Game.Level level = Game.Level.valueOf(start.get("level"));
        Map<String, String> players = RoomMessages.decode(start.get("players"));
        Map<String, String> wishes = RoomMessages.decode(start.get("colors"));
        List<Integer> roomSeats = new ArrayList<>();
        List<Player.Color> wanted = new ArrayList<>();
        for (String seat : players.keySet()) {
            roomSeats.add(Integer.parseInt(seat));
            wanted.add(colorOf(wishes.get(seat)));
        }
        List<Player.Color> colors = assignColors(wanted);
        List<Player.Setup> setups = new ArrayList<>();
        for (String name : players.values()) {
            setups.add(new Player.Setup(name, colors.get(setups.size())));
        }
        List<Question> questions = decodeQuestions(start.get("questions"));
        tape = null;
        rng = new SharedRandom(Long.parseLong(start.get("seed")));
        // The same order of random choices as a match at one computer: the board, then the game.
        Board board = Board.build(level, Board.Seat.forPlayers(setups.size()), rng);
        game = new Game(level, board, setups, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), new Question.Deck(questions, rng),
                () -> Surprise.draw(rng), rng, Clock.systemUTC());
        // The host can start the match with lifelines: 50:50, Ask the panther and Skip, once each for a player.
        game.setLifelines("1".equals(start.get("lifelines")));
        for (Player player : game.players()) {
            for (int i = 0; i < setups.size(); i++) {
                if (setups.get(i).trimmedName().equals(player.name())) {
                    seats.add(roomSeats.get(i));
                    present.add(Boolean.TRUE);
                }
            }
        }
        if (seats.size() != game.players().size()) {
            throw new IllegalArgumentException("The players of the room do not match the game");
        }
        for (String away : start.get("away").split(",")) {
            if (!away.isBlank()) {
                setPresent(Integer.parseInt(away.strip()), false);
            }
        }
    }

    /**
     * Wraps a match that is watched again from a recording, so the screen of a room match can show it: the players
     * sit in the seats 0, 1, 2 and 3 in turn order, all present, and every action goes to the recording.
     *
     * @param game the match, at its start
     * @param tape performs the actions
     */
    OnlineMatch(Game game, Tape tape) {
        this.game = game;
        this.tape = tape;
        this.rng = new SharedRandom(0);
        for (int i = 0; i < game.players().size(); i++) {
            seats.add(i);
            present.add(Boolean.TRUE);
        }
    }

    /**
     * @return the game of this match
     */
    public Game game() {
        return game;
    }

    /**
     * @return how many actions of the room were handled so far; the next action a computer sends carries this number
     */
    public int handled() {
        return handled;
    }

    /**
     * @param seat a seat of the room
     * @return the player of the game in that seat, or empty if nobody of this match sits there
     */
    public Optional<Player> playerAt(int seat) {
        int index = seats.indexOf(seat);
        return index < 0 ? Optional.empty() : Optional.of(game.players().get(index));
    }

    /**
     * @param player a player of the game
     * @return the room seat of that player
     */
    public int seatOf(Player player) {
        return seats.get(game.players().indexOf(player));
    }

    /**
     * @param player a player of the game
     * @return {@code true} if that player left the room or lost the connection, so the computer plays for them
     */
    public boolean isAbsent(Player player) {
        return !present.get(game.players().indexOf(player));
    }

    /**
     * Notes that a player left, lost the connection or came back.
     *
     * @param seat      the room seat of the player
     * @param isPresent {@code true} if the player is connected now
     */
    public void setPresent(int seat, boolean isPresent) {
        int index = seats.indexOf(seat);
        if (index >= 0) {
            present.set(index, isPresent);
        }
    }

    /**
     * The room seat whose computer sends the actions of a player: the player's own computer, or, while that player is
     * absent, the first seat that is still connected.
     *
     * @param player a player of the game
     * @return that seat, or -1 if nobody is connected
     */
    public int driverOf(Player player) {
        if (!isAbsent(player)) {
            return seatOf(player);
        }
        int first = -1;
        for (int i = 0; i < seats.size(); i++) {
            if (present.get(i) && (first < 0 || seats.get(i) < first)) {
                first = seats.get(i);
            }
        }
        return first;
    }

    /**
     * Handles the next action of the room. It is performed only if the game allows it now and the sender may act for
     * the player who must act; otherwise the game stays as it is. Either way it counts as handled, so every computer
     * keeps the same count.
     *
     * @param command the action
     * @param sender  the room seat it came from
     * @param salt    the number the room server chose for this action
     * @return {@code true} if the action was performed
     */
    public boolean perform(Command command, int sender, long salt) {
        handled++;
        if (tape != null) {
            // A match that is watched again: the recording performs the action exactly as it was played.
            try {
                return tape.perform(command);
            } catch (IllegalStateException | IllegalArgumentException ex) {
                return false;
            }
        }
        if (!command.action().changesGame()) {
            return mayChangeControl(command, sender);
        }
        rng.stir(salt);
        if (game.isOver() || sender != driverOf(game.playerToAct())) {
            return false;
        }
        try {
            return performOnGame(command);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            // The game refused the action; every computer gets the same refusal.
            return false;
        }
    }

    /**
     * @return {@code true} if an AUTO_ON or AUTO_OFF action is about the player who must act now and came from that
     *         player's own computer
     */
    private boolean mayChangeControl(Command command, int sender) {
        if (game.isOver()) {
            return false;
        }
        Player actor = game.playerToAct();
        return game.players().indexOf(actor) == command.first() && seatOf(actor) == sender && !isAbsent(actor);
    }

    /**
     * Passes an action to the game if its phase fits.
     */
    private boolean performOnGame(Command command) {
        Game.Phase phase = game.phase();
        switch (command.action()) {
            case ROLL -> {
                if (phase != Game.Phase.AWAITING_ROLL) {
                    return false;
                }
                game.roll();
            }
            case MOVE -> {
                Optional<Piece> piece = piece(command);
                if (phase != Game.Phase.AWAITING_MOVE || piece.isEmpty() || !game.movablePieces().contains(piece.get())) {
                    return false;
                }
                game.move(piece.get());
            }
            case VICTIM -> {
                Optional<Piece> piece = piece(command);
                if (phase != Game.Phase.CHOOSING_VICTIM || piece.isEmpty()
                        || !game.victimChoices().contains(piece.get())) {
                    return false;
                }
                game.chooseVictim(piece.get());
            }
            case ANSWER -> {
                if (phase != Game.Phase.AWAITING_ANSWER || command.first() < 0
                        || command.first() >= Question.ANSWER_COUNT) {
                    return false;
                }
                game.answer(command.first());
            }
            case CONTINUE -> {
                if (phase != Game.Phase.SHOWING_ANSWER) {
                    return false;
                }
                game.continueAfterAnswer();
            }
            case SURPRISE -> {
                if (phase != Game.Phase.SHOWING_SURPRISE) {
                    return false;
                }
                game.acknowledgeSurprise();
            }
            case NOTICE -> {
                if (phase != Game.Phase.SHOWING_NOTICE) {
                    return false;
                }
                game.acknowledgeNotice();
            }
            case LIFELINE -> {
                if (phase != Game.Phase.AWAITING_ANSWER || command.first() < 0
                        || command.first() >= Game.Lifeline.values().length) {
                    return false;
                }
                // The game refuses a lifeline the player has used already, or a match without lifelines.
                game.useLifeline(Game.Lifeline.values()[command.first()]);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * @return the panther a MOVE or VICTIM command names, or empty if there is no such panther
     */
    private Optional<Piece> piece(Command command) {
        if (command.first() < 0 || command.first() >= game.players().size()) {
            return Optional.empty();
        }
        return game.players().get(command.first()).pieces().stream()
                .filter(p -> p.number() == command.second()).findFirst();
    }

    /**
     * @param piece a panther of the game
     * @return the command that moves it
     */
    public Command move(Piece piece) {
        return new Command(Action.MOVE, game.players().indexOf(piece.owner()), piece.number());
    }

    /**
     * @param piece a panther of an opponent
     * @return the command that chooses it to move back (FR-49)
     */
    public Command victim(Piece piece) {
        return new Command(Action.VICTIM, game.players().indexOf(piece.owner()), piece.number());
    }

    /**
     * @param action AUTO_ON or AUTO_OFF
     * @param player the player it is about
     * @return the command
     */
    public Command control(Action action, Player player) {
        return new Command(action, game.players().indexOf(player), 0);
    }

    /**
     * A short text of where the game stands: whose turn it is, the phase and where every panther is. Two computers
     * that performed the same actions have the same text; a different text means they no longer show the same game.
     *
     * @return that text
     */
    public String digest() {
        StringBuilder text = new StringBuilder();
        text.append(game.phase().ordinal()).append('.').append(game.players().indexOf(game.currentPlayer()))
                .append('.').append(game.round()).append('.')
                .append(game.lastRoll().map(r -> r.step() + "x" + r.multiplier()).orElse("-"));
        for (Player player : game.players()) {
            text.append('|');
            for (Piece piece : player.pieces()) {
                text.append(piece.progress()).append(',');
            }
        }
        return text.toString();
    }

    // ------------------------------------------------------------------ the colors of the players

    /**
     * Decides the panther color of every player from their wishes, the same way on every computer. Two players never
     * get the same color or colors that look alike (FR-11):
     * <ul>
     *     <li>first the wishes are granted in seat order: a wish that clashes with a color already given is not
     *         granted;</li>
     *     <li>then every player without a color gets the first ready-made color of the game that is still easy to
     *         tell apart from the others.</li>
     * </ul>
     *
     * @param wanted the wish of every player in seat order; {@code null} for a player without a wish
     * @return the color of every player, in the same order
     */
    public static List<Player.Color> assignColors(List<Player.Color> wanted) {
        List<Player.Color> given = new ArrayList<>();
        for (Player.Color wish : wanted) {
            given.add(wish != null && fits(wish, given) ? wish : null);
        }
        for (int i = 0; i < given.size(); i++) {
            if (given.get(i) == null) {
                given.set(i, freeColor(given));
            }
        }
        return given;
    }

    /**
     * @return {@code true} if a color is easy to tell apart from every color already given
     */
    private static boolean fits(Player.Color color, List<Player.Color> given) {
        for (Player.Color other : given) {
            if (other != null && (other.rgb() == color.rgb() || other.isTooSimilarTo(color))) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return the first ready-made color that fits the colors already given; if custom colors leave none, the
     *         ready-made color that is farthest from all of them
     */
    private static Player.Color freeColor(List<Player.Color> given) {
        Player.Color farthest = Player.Color.PRESETS.get(0);
        double best = -1;
        for (Player.Color preset : Player.Color.PRESETS) {
            if (fits(preset, given)) {
                return preset;
            }
            double nearest = Double.MAX_VALUE;
            for (Player.Color other : given) {
                if (other != null) {
                    nearest = Math.min(nearest, other.distanceTo(preset));
                }
            }
            if (nearest > best) {
                best = nearest;
                farthest = preset;
            }
        }
        return farthest;
    }

    /**
     * @param text a color wish as the room sends it: an RGB number, or nothing
     * @return the color, or {@code null} for no wish
     */
    public static Player.Color colorOf(String text) {
        try {
            int rgb = Integer.parseInt(text == null ? "" : text.strip());
            return rgb >= 0 && rgb <= 0xFFFFFF ? Player.Color.of(rgb) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ the questions of the match

    /**
     * Packs the questions of the host for the room, so every computer asks the same questions. They are written as
     * the same CSV table the admin exports (FR-67), compressed, and kept in memory only: the questions of a room are
     * never written to a disk.
     *
     * @param questions the questions of the host's question bank
     * @return the questions as one line of text
     */
    public static String encodeQuestions(Collection<Question> questions) {
        if (questions.isEmpty()) {
            return "";
        }
        try {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(packed)) {
                gzip.write(QuestionFileCreator.Csv.toText(questions).getBytes(StandardCharsets.UTF_8));
            }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /**
     * Unpacks the questions another computer sent. They come from a stranger, so at most
     * {@value #MAX_QUESTION_BYTES} bytes are unpacked: a small text that was made to grow to a huge size (a "zip bomb")
     * is refused before it can fill the memory of this computer.
     *
     * @param text questions packed by {@link #encodeQuestions}
     * @return the questions, in the same order
     * @throws IllegalArgumentException if the text does not hold questions, or holds far too much
     */
    public static List<Question> decodeQuestions(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(
                Base64.getUrlDecoder().decode(text.strip())))) {
            byte[] plain = gzip.readNBytes(MAX_QUESTION_BYTES + 1);
            if (plain.length > MAX_QUESTION_BYTES) {
                throw new IllegalArgumentException("The questions of the room are too big");
            }
            return QuestionFileCreator.Csv.fromText(new String(plain, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalArgumentException("The questions of the room cannot be read", ex);
        }
    }

    /**
     * @param seatsAndNames the room seat and the name of every player, in seat order
     * @return the players as one value of the START event
     */
    public static String encodePlayers(Map<Integer, String> seatsAndNames) {
        Map<String, String> players = new LinkedHashMap<>();
        seatsAndNames.forEach((seat, name) -> players.put(String.valueOf(seat), name));
        return RoomMessages.encode(players);
    }
}
