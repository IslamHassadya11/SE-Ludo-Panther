package model;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The log of one game, move by move: who rolled what, which panther came out, who was eaten, how a question was
 * answered, which surprise was opened and who won, each with the moment of the game it happened at. It listens to
 * the game and writes nothing but numbers, so the same log can be shown in every language, kept in a small file,
 * sent to the admin with a report, and played again.
 * <ul>
 *     <li>The game at a computer keeps the log of every game beside the game history.</li>
 *     <li>The Panther server keeps a log of every online game it follows, so a report carries moves the players
 *         cannot change.</li>
 * </ul>
 */
public final class GameRecord implements Game.Listener {

    /** What a line of the log says. */
    public enum Kind {
        /** A roll that moved a panther along the track. Numbers: the step and the boost of the roll. */
        ROLL,
        /** A panther came out of its castle. Number: the step that was rolled. */
        OUT,
        /** A panther of another player was eaten. Numbers: that player, and how many panthers. */
        CHOMP,
        /** A panther reached its home. Number: how many panthers of the player are home now. */
        HOME,
        /** A roll no panther could move with. Number: the step that was rolled. */
        NO_MOVE,
        /** A third six in a row: the roll did not count. */
        THREE_SIXES,
        /** The player lost this turn to a surprise. */
        LOST_TURN,
        /** A question was answered. Numbers: 1 for right and 0 for wrong, and the level of the question. */
        QUESTION,
        /** A surprise was opened. Number: which one, as its place in {@link Surprise}. */
        SURPRISE,
        /** The player won the game. */
        WIN
    }

    /**
     * One line of the log.
     *
     * @param millis how long after the start of the game it happened, in milliseconds
     * @param kind   what happened
     * @param player the player it is about, as the number in the turn order
     * @param first  the first number of the line, see {@link Kind}
     * @param second the second number of the line, see {@link Kind}
     */
    public record Line(long millis, Kind kind, int player, int first, int second) {
    }

    /**
     * What stands over the lines: the game they are the log of.
     *
     * @param level   the level of the game
     * @param names   the names of the players, in turn order
     * @param colors  the colors of their panthers as RGB numbers, in the same order
     * @param started when the game started, in milliseconds since 1970
     */
    public record Head(Game.Level level, List<String> names, List<Integer> colors, long started) {

        /**
         * Keeps unmodifiable copies of the lists.
         */
        public Head {
            names = List.copyOf(names);
            colors = List.copyOf(colors);
        }
    }

    private static final String MARK = "PLLOG1";

    private final Head head;
    private final List<Line> lines = new ArrayList<>();
    private final List<Player> players;
    private final Clock clock;
    private final long startedAt;
    private Dice.Roll lastRoll;
    /** How often each player rolled, and how many of the rolls were a six. */
    private final int[] rolls;
    private final int[] sixes;

    /**
     * Starts the log of a game and listens to it from now on.
     *
     * @param game  the game
     * @param clock tells the time
     */
    public GameRecord(Game game, Clock clock) {
        this.players = List.copyOf(game.players());
        this.clock = Objects.requireNonNull(clock);
        this.startedAt = clock.millis();
        this.head = new Head(game.level(), players.stream().map(Player::name).toList(),
                players.stream().map(player -> player.color().rgb() & 0xFFFFFF).toList(), startedAt);
        this.rolls = new int[players.size()];
        this.sixes = new int[players.size()];
        game.addListener(this);
    }

    private GameRecord(Head head, List<Line> read) {
        this.head = head;
        this.lines.addAll(read);
        this.players = List.of();
        this.clock = Clock.systemUTC();
        this.startedAt = head.started();
        this.rolls = new int[head.names().size()];
        this.sixes = new int[head.names().size()];
    }

    private void add(Kind kind, Player player, int first, int second) {
        int who = players.indexOf(player);
        if (who >= 0) {
            lines.add(new Line(clock.millis() - startedAt, kind, who, first, second));
        }
    }

    /**
     * @return the game the lines are the log of
     */
    public Head head() {
        return head;
    }

    /**
     * @return the lines so far, in the order they happened
     */
    public List<Line> lines() {
        return List.copyOf(lines);
    }

    /**
     * @return how long ago the game started, in milliseconds, by the clock of the log
     */
    public long now() {
        return Math.max(0, clock.millis() - startedAt);
    }

    /**
     * @return how long the game lasted up to its last line
     */
    public Duration length() {
        return Duration.ofMillis(lines.isEmpty() ? 0 : lines.get(lines.size() - 1).millis());
    }

    /**
     * @return the player who won, as the number in the turn order; empty while nobody won
     */
    public Optional<Integer> winner() {
        return lines.stream().filter(line -> line.kind() == Kind.WIN).map(Line::player).findFirst();
    }

    /**
     * @param player a player, as the number in the turn order
     * @return how often that player rolled so far
     */
    public int rollsOf(int player) {
        return rolls[player];
    }

    /**
     * @param player a player, as the number in the turn order
     * @return how many of that player's rolls were a six
     */
    public int sixesOf(int player) {
        return sixes[player];
    }

    // ------------------------------------------------------------------ what the game tells

    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        lastRoll = roll;
        int who = players.indexOf(player);
        if (who >= 0) {
            rolls[who]++;
            if (roll.isSix()) {
                sixes[who]++;
            }
        }
    }

    @Override
    public void pieceMoved(Move.Result result) {
        Move move = result.move();
        Player mover = move.piece().owner();
        int step = lastRoll == null ? 0 : lastRoll.step();
        switch (move.kind()) {
            case RELEASE -> add(Kind.OUT, mover, step, 0);
            case FULL, STOP_BEFORE_BLOCK -> {
                if (result.captured().isEmpty() && !result.pieceFinished()) {
                    add(Kind.ROLL, mover, step, lastRoll == null ? 1 : lastRoll.multiplier());
                }
            }
            default -> {
                // What a question or a surprise does to a panther stands on the line of that question or surprise.
            }
        }
        if (!result.captured().isEmpty()) {
            add(Kind.CHOMP, mover, players.indexOf(result.captured().get(0).owner()), result.captured().size());
        }
        if (result.pieceFinished()) {
            add(Kind.HOME, mover, mover.finishedCount(), 0);
        }
    }

    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        switch (notice.kind()) {
            case NO_LEGAL_MOVE -> add(Kind.NO_MOVE, notice.player(), lastRoll == null ? 0 : lastRoll.step(), 0);
            case THIRD_SIX -> add(Kind.THREE_SIXES, notice.player(), 0, 0);
            case LOST_TURN -> add(Kind.LOST_TURN, notice.player(), 0, 0);
        }
    }

    @Override
    public void questionAnswered(Game.Answer answer) {
        add(Kind.QUESTION, answer.player(), answer.wasCorrect() ? 1 : 0, answer.question().level().ordinal());
    }

    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        add(Kind.SURPRISE, event.player(), event.surprise().ordinal(), 0);
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        if (!ranking.isEmpty()) {
            add(Kind.WIN, ranking.get(0), 0, 0);
        }
    }

    // ------------------------------------------------------------------ as text

    /**
     * @return the log as text: a first line with the game, then one line for every line of the log
     */
    public String encode() {
        StringBuilder text = new StringBuilder(MARK).append(' ').append(head.level().name()).append(' ')
                .append(head.started());
        for (int i = 0; i < head.names().size(); i++) {
            text.append('\n').append("P ").append(head.colors().get(i)).append(' ')
                    .append(head.names().get(i).replace('\n', ' '));
        }
        for (Line line : lines) {
            text.append('\n').append(line.millis()).append(' ').append(line.kind().name()).append(' ')
                    .append(line.player()).append(' ').append(line.first()).append(' ').append(line.second());
        }
        return text.toString();
    }

    /**
     * @param text a text written by {@link #encode()}
     * @return the log; empty if the text is not a log
     */
    public static Optional<GameRecord> decode(String text) {
        try {
            String[] rows = text.strip().split("\n");
            String[] first = rows[0].split(" ");
            if (!MARK.equals(first[0])) {
                return Optional.empty();
            }
            List<String> names = new ArrayList<>();
            List<Integer> colors = new ArrayList<>();
            List<Line> read = new ArrayList<>();
            for (int i = 1; i < rows.length; i++) {
                String row = rows[i];
                if (row.startsWith("P ")) {
                    int space = row.indexOf(' ', 2);
                    colors.add(Integer.parseInt(row.substring(2, space)));
                    names.add(row.substring(space + 1));
                } else if (!row.isBlank()) {
                    String[] parts = row.split(" ");
                    int player = Integer.parseInt(parts[2]);
                    if (player < 0 || player >= names.size()) {
                        return Optional.empty();
                    }
                    read.add(new Line(Long.parseLong(parts[0]), Kind.valueOf(parts[1]), player,
                            Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
                }
            }
            return Optional.of(new GameRecord(new Head(Game.Level.valueOf(first[1]), names, colors,
                    Long.parseLong(first[2])), read));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }
}
