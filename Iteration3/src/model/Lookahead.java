package model;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

/**
 * How the hard computer opponent thinks ahead (Monte Carlo search, used by {@link ComputerPlayer.Expert}): for every
 * move it could play, it plays the next turns of the match many times in its head, with dice of its own, and keeps the
 * move after which its panthers stand best on average.
 * <p>The matches in its head use a small copy of the board made of numbers, so thousands of turns take a few hundredths
 * of a second and the real match is never touched. The copy knows the rules that matter for a good move: the dice of the
 * level, releases, exact finishes, captures, protected squares, Double Blocks, extra rolls, questions and surprises. It
 * leaves out rare details, such as an effect square reached by another effect. The real rules stay in {@link Game}: this
 * class only advises which legal move to choose.
 */
final class Lookahead {

    /** How many times the next turns are played for every possible move. */
    private static final int MATCHES = 260;
    /**
     * How many turns of each player are played ahead. Tried out against the medium opponent: with 14 the hard one even lost
     * more often on a Medium board, with 40 it wins about two of three matches, and more brought nothing.
     */
    private static final int ROUNDS = 40;
    /** How often of 100 the players in its head answer a question right. */
    private static final int KNOWLEDGE = 60;
    /** What a panther on the board is worth besides its squares: it needed a 6 to come out. */
    private static final int OUT_OF_CASTLE = 14;
    /** What a panther that is home is worth besides its squares: it is safe and needed the exact number. */
    private static final int HOME = 25;
    private static final int CASTLE = Piece.IN_CASTLE;

    private static final byte NORMAL = 0;
    private static final byte PROTECTED = 1;
    private static final byte GIFT = 2;
    /** A question square of the easiest difficulty; the harder ones are the next two numbers. */
    private static final byte QUESTION = 3;

    private final int players;
    /** The number of every square on the way of each player; the same square has the same number for everyone. */
    private final int[][] way;
    private final byte[][] kind;
    private final int[] homeLane;
    private final int multiplierFaces;
    /** Where every panther really stands: the player times 4 plus the panther. */
    private final int[] start;
    private final boolean[] missesTurn;

    /** The state of the match in its head. */
    private final int[] at;
    private SplittableRandom dice;

    /**
     * Copies a match.
     *
     * @param level   its level, which decides the dice
     * @param players its players, in turn order
     */
    Lookahead(Game.Level level, List<Player> players) {
        this.players = players.size();
        this.way = new int[this.players][];
        this.kind = new byte[this.players][];
        this.homeLane = new int[this.players];
        this.start = new int[this.players * Player.PIECES_PER_PLAYER];
        this.at = new int[start.length];
        this.missesTurn = new boolean[this.players];
        this.multiplierFaces = level.hasMultiplierDie() ? level.multiplierDieFaces() : 0;
        Map<Square, Integer> numbers = new IdentityHashMap<>();
        for (int p = 0; p < this.players; p++) {
            List<Square> path = players.get(p).pieces().get(0).path();
            way[p] = new int[path.size()];
            kind[p] = new byte[path.size()];
            homeLane[p] = path.size();
            for (int i = 0; i < path.size(); i++) {
                Square square = path.get(i);
                way[p][i] = numbers.computeIfAbsent(square, s -> numbers.size());
                kind[p][i] = switch (square.type()) {
                    case QUESTION -> (byte) (QUESTION + square.questionLevel().ordinal());
                    case SURPRISE -> GIFT;
                    default -> square.isProtected() ? PROTECTED : NORMAL;
                };
                if (square.type() == Square.Type.HOME_LANE && homeLane[p] == path.size()) {
                    homeLane[p] = i;
                }
            }
            for (Piece piece : players.get(p).pieces()) {
                start[p * Player.PIECES_PER_PLAYER + piece.number() - 1] = piece.progress();
            }
        }
    }

    /**
     * @param moves  the legal moves of one player (not empty)
     * @param mover  the place of that player in the turn order
     * @param random random source
     * @return the move after which the player stands best on average
     */
    Move best(List<Move> moves, int mover, RandomGenerator random) {
        long[] seeds = random.longs(MATCHES).toArray();
        Move best = null;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (Move move : moves) {
            double value = 0;
            for (long seed : seeds) {
                // Every move is tried with the same luck, so the difference comes from the move.
                dice = new SplittableRandom(seed);
                System.arraycopy(start, 0, at, 0, at.length);
                Arrays.fill(missesTurn, false);
                land(mover, move.piece().number() - 1, move.to());
                playOn(mover);
                value += worth(mover);
            }
            if (value > bestValue) {
                best = move;
                bestValue = value;
            }
        }
        return best;
    }

    /**
     * Plays the next turns, starting with the player after the mover.
     */
    private void playOn(int mover) {
        for (int turn = 1; turn <= ROUNDS * players; turn++) {
            int player = (mover + turn) % players;
            if (missesTurn[player]) {
                missesTurn[player] = false;
            } else if (!allHome(player)) {
                playTurn(player);
                if (allHome(player)) {
                    return;
                }
            }
        }
    }

    /**
     * Plays one turn: a 6 rolls again, the third 6 in a row is cancelled.
     */
    private void playTurn(int player) {
        for (int roll = 1; roll <= 3; roll++) {
            int step = dice.nextInt(6) + 1;
            if (step == Dice.RELEASE_ROLL && roll == 3) {
                return;
            }
            int steps = multiplierFaces == 0 ? step : step * dice.nextInt(multiplierFaces);
            movePiece(player, step, steps);
            if (step != Dice.RELEASE_ROLL || missesTurn[player]) {
                return;
            }
        }
    }

    /**
     * Moves the panther a sensible player would move: home, then a capture, then a release, otherwise the one that is
     * furthest along (like {@link Move#chooseMove}).
     */
    private void movePiece(int player, int step, int steps) {
        int last = way[player].length - 1;
        int chosen = -1;
        int goal = 0;
        int bestScore = -1;
        for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
            int from = at[player * Player.PIECES_PER_PLAYER + i];
            int to;
            int score;
            if (from == last) {
                continue;
            } else if (from == CASTLE) {
                if (step != Dice.RELEASE_ROLL || blockedBy(player, 0)) {
                    continue;
                }
                to = 0;
                score = 1000;
            } else {
                int distance = from >= homeLane[player] ? step : steps;
                to = from + distance;
                if (distance == 0 || to > last || blockBetween(player, from, to)) {
                    continue;
                }
                score = to == last ? 3000 : to;
            }
            if (score < 2000 && kind[player][to] != PROTECTED && kind[player][to] != GIFT && captures(player, to)) {
                score = 2000 + to;
            }
            if (score > bestScore) {
                bestScore = score;
                chosen = i;
                goal = to;
            }
        }
        if (chosen >= 0) {
            land(player, chosen, goal);
        }
    }

    /**
     * Puts a panther on a square with everything that happens there: a capture, a question or a surprise.
     */
    private void land(int player, int piece, int to) {
        int index = player * Player.PIECES_PER_PLAYER + piece;
        at[index] = to;
        byte square = kind[player][to];
        if (square >= QUESTION) {
            capture(player, to);
            int steps = square - QUESTION + 1;
            int last = way[player].length - 1;
            int next = dice.nextInt(100) < KNOWLEDGE ? (to + steps <= last ? to + steps : to) : Math.max(0, to - steps);
            at[index] = next;
            if (kind[player][next] == NORMAL) {
                capture(player, next);
            }
        } else if (square == NORMAL) {
            capture(player, to);
        } else if (square == GIFT) {
            int event = dice.nextInt(10);
            if (event == 0) {
                at[index] = way[player].length - 1;
            } else if (event == 1) {
                at[index] = CASTLE;
            } else if (event <= 4) {
                at[index] = Math.max(0, to - Surprise.BACK_STEPS);
            } else if (event <= 7) {
                missesTurn[player] = true;
            }
            // Sending an opponent back and the extra roll (2 of 10) are left out: both are small.
        }
    }

    private void capture(int player, int to) {
        int square = way[player][to];
        for (int other = 0; other < players; other++) {
            if (other != player && count(other, square) == 1) {
                for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
                    int index = other * Player.PIECES_PER_PLAYER + i;
                    if (at[index] != CASTLE && way[other][at[index]] == square) {
                        at[index] = CASTLE;
                    }
                }
            }
        }
    }

    private boolean captures(int player, int to) {
        int square = way[player][to];
        for (int other = 0; other < players; other++) {
            if (other != player && count(other, square) == 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return how many panthers of a player stand on a square
     */
    private int count(int player, int square) {
        int count = 0;
        int[] squares = way[player];
        for (int i = player * Player.PIECES_PER_PLAYER; i < (player + 1) * Player.PIECES_PER_PLAYER; i++) {
            if (at[i] != CASTLE && squares[at[i]] == square) {
                count++;
            }
        }
        return count;
    }

    /**
     * @return {@code true} if an opponent has a Double Block on this square of the player's way
     */
    private boolean blockedBy(int player, int to) {
        int square = way[player][to];
        for (int other = 0; other < players; other++) {
            if (other != player && count(other, square) >= 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return {@code true} if an opponent's Double Block stands on the way. Only squares where an opponent has two
     *         panthers matter, and in most positions there are none.
     */
    private boolean blockBetween(int player, int from, int to) {
        for (int other = 0; other < players; other++) {
            if (other == player) {
                continue;
            }
            int first = other * Player.PIECES_PER_PLAYER;
            for (int i = first; i < first + Player.PIECES_PER_PLAYER; i++) {
                if (at[i] == CASTLE || at[i] >= homeLane[other]) {
                    continue;
                }
                for (int j = i + 1; j < first + Player.PIECES_PER_PLAYER; j++) {
                    if (at[i] == at[j]) {
                        for (int k = from + 1; k <= to; k++) {
                            if (way[player][k] == way[other][at[i]]) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean allHome(int player) {
        for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
            if (at[player * Player.PIECES_PER_PLAYER + i] != way[player].length - 1) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return how well a player stands: the value of the own panthers minus that of the best opponent
     */
    private double worth(int player) {
        double opponents = Double.NEGATIVE_INFINITY;
        for (int other = 0; other < players; other++) {
            if (other != player) {
                opponents = Math.max(opponents, value(other));
            }
        }
        return value(player) - opponents;
    }

    private double value(int player) {
        double value = allHome(player) ? 150 : 0;
        for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
            int place = at[player * Player.PIECES_PER_PLAYER + i];
            if (place != CASTLE) {
                value += place + OUT_OF_CASTLE + (place == way[player].length - 1 ? HOME : 0);
            }
        }
        return value;
    }
}
