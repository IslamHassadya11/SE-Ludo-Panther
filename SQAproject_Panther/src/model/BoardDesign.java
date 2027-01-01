package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * A board made in the board editor: its name, its level, and for every square of the shared track what stands on it.
 * A design is kept as one line of text, so it can be saved, written to a board file and typed in as a share code. The
 * start squares and the arrows are not part of a design: they stay where the level puts them.
 *
 * @param name    the name the admin gave the board
 * @param level   the level whose board it is
 * @param squares one letter for every square of the shared track, in the order of the track: {@link #PLAIN},
 *                {@link #STAR}, {@link #SURPRISE}, or {@code E}, {@code M}, {@code H} for a question square of that
 *                difficulty
 * @param look    the look the admin gave the board: colors of kinds of squares, painted squares and pictures; it
 *                is kept with the board in the library, in a board file and in a saved game, and is not part of a
 *                share code
 */
public record BoardDesign(String name, Game.Level level, String squares, BoardLook look) {

    /** A plain square. */
    public static final char PLAIN = '.';
    /** A star: a protected square. */
    public static final char STAR = '*';
    /** A surprise square. */
    public static final char SURPRISE = 'S';
    /** The longest name a board can have. */
    public static final int MAX_NAME = 24;
    /** What a share code starts with. */
    public static final String CODE_START = "BRD-";

    /** The 32 signs of a share code: no 0, O, 1 or I, which are easy to mix up. */
    private static final String SIGNS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String KINDS = "" + STAR + SURPRISE + "EMH";

    /**
     * @throws IllegalArgumentException if the name is empty or too long, or a square has an unknown letter
     */
    public BoardDesign {
        Objects.requireNonNull(level);
        look = look == null ? BoardLook.NONE : look.fitting(squares.length());
        name = name == null ? "" : name.strip();
        if (name.isEmpty() || name.length() > MAX_NAME || name.contains("|")) {
            throw new IllegalArgumentException("A board needs a name of 1 to " + MAX_NAME + " letters");
        }
        for (char sign : squares.toCharArray()) {
            if (sign != PLAIN && KINDS.indexOf(sign) < 0) {
                throw new IllegalArgumentException("Unknown square: " + sign);
            }
        }
    }

    /**
     * A design with no look of its own: the board is drawn as its level draws it.
     *
     * @param name    the name the admin gave the board
     * @param level   the level whose board it is
     * @param squares one letter for every square of the shared track
     * @throws IllegalArgumentException if the name is empty or too long, or a square has an unknown letter
     */
    public BoardDesign(String name, Game.Level level, String squares) {
        this(name, level, squares, BoardLook.NONE);
    }

    /**
     * Reads the design off a board as it stands now.
     *
     * @param name  the name of the design
     * @param board the board
     * @return its design
     */
    public static BoardDesign of(String name, Board board) {
        StringBuilder squares = new StringBuilder();
        for (Square square : board.sharedTrack()) {
            squares.append(signOf(square));
        }
        return new BoardDesign(name, board.level(), squares.toString(), board.look());
    }

    private static char signOf(Square square) {
        return switch (square.type()) {
            case STAR -> STAR;
            case SURPRISE -> SURPRISE;
            case QUESTION -> square.questionLevel().name().charAt(0);
            default -> PLAIN;
        };
    }

    /**
     * Puts the design on a board of its level: every square of the shared track that is not a start square or an
     * arrow becomes what the design says.
     *
     * @param board a board of the level of this design
     * @throws IllegalArgumentException if the board is of another level or has another number of squares
     */
    public void applyTo(Board board) {
        if (board.level() != level || board.sharedTrack().size() != squares.length()) {
            throw new IllegalArgumentException("This design is for another board");
        }
        List<Square> track = new ArrayList<>(board.sharedTrack());
        for (int i = 0; i < track.size(); i++) {
            Square square = track.get(i);
            if (square.type() == Square.Type.START || square.type() == Square.Type.ARROW
                    || signOf(square) == squares.charAt(i)) {
                continue;
            }
            char sign = squares.charAt(i);
            Square.Type type = sign == STAR ? Square.Type.STAR : sign == SURPRISE ? Square.Type.SURPRISE
                    : sign == PLAIN ? Square.Type.REGULAR : Square.Type.QUESTION;
            board.replaceSquare(square, Square.create(square.id(), type, square.position(), null,
                    type == Square.Type.QUESTION ? levelOf(sign) : null));
        }
        board.setLook(look);
    }

    private static Game.Level levelOf(char sign) {
        return sign == 'E' ? Game.Level.EASY : sign == 'M' ? Game.Level.MEDIUM : Game.Level.HARD;
    }

    /**
     * @return how many question squares the design has
     */
    public int questions() {
        return (int) squares.chars().filter(c -> c == 'E' || c == 'M' || c == 'H').count();
    }

    /**
     * @return how many surprise squares the design has
     */
    public int surprises() {
        return (int) squares.chars().filter(c -> c == SURPRISE).count();
    }

    /**
     * @return how many stars the design has
     */
    public int stars() {
        return (int) squares.chars().filter(c -> c == STAR).count();
    }

    /**
     * @return how many special squares the design has: questions, surprises and stars
     */
    public int specials() {
        return questions() + surprises() + stars();
    }

    /**
     * A board can be played if it has no more question squares, surprise squares and stars than its level has.
     *
     * @return {@code true} if the design keeps the numbers of its level
     */
    public boolean isPlayable() {
        return questions() <= level.questionSquares() && surprises() <= level.surpriseSquares()
                && stars() <= level.protectionSquares();
    }

    /**
     * @param other the name to give the copy
     * @return this design under another name
     */
    public BoardDesign named(String other) {
        return new BoardDesign(other, level, squares, look);
    }

    // ------------------------------------------------------------------ as a line of text

    /**
     * @return the design as one line: name, level and squares, and after them the look if the board has one
     */
    public String encode() {
        return name + "|" + level.name() + "|" + squares + (look.isNone() ? "" : "|" + look.encode());
    }

    /**
     * @param line a line written by {@link #encode()}
     * @return the design
     * @throws IllegalArgumentException if the line is not a design
     */
    public static BoardDesign decode(String line) {
        String[] parts = line == null ? new String[0] : line.strip().split("\\|", -1);
        if (parts.length != 3 && parts.length != 4) {
            throw new IllegalArgumentException("Not a board");
        }
        return new BoardDesign(parts[0], Game.Level.valueOf(parts[1]), parts[2],
                parts.length == 4 ? BoardLook.decode(parts[3]) : BoardLook.NONE);
    }

    // ------------------------------------------------------------------ as a share code

    /**
     * The design as a share code a friend can type in: BRD- and groups of four signs. It holds the level, the number
     * of squares, and every special square with its place; the name is not part of it. A board with a look of its
     * own (colors of its squares, painted squares, panther pictures) carries the look after the signs, behind a
     * {@value #LOOK_MARK}, so the friend gets the board as it was painted.
     *
     * @return the share code
     */
    public String shareCode() {
        return squaresCode() + (look.isNone() ? "" : LOOK_MARK + look.encode());
    }

    /** What stands between the signs of a share code and the look of the board. */
    private static final String LOOK_MARK = "~";

    /**
     * @return the signs of the share code: the level and the squares, without the look
     */
    private String squaresCode() {
        List<Integer> bits = new ArrayList<>();
        put(bits, level.ordinal(), 2);
        put(bits, squares.length(), 9);
        put(bits, specials(), 7);
        for (int i = 0; i < squares.length(); i++) {
            int kind = KINDS.indexOf(squares.charAt(i));
            if (kind >= 0) {
                put(bits, i, 9);
                put(bits, kind, 3);
            }
        }
        // A check number at the end catches a sign that was typed wrong.
        int check = 7;
        for (int bit : bits) {
            check = (check * 31 + bit) % 1024;
        }
        put(bits, check, 10);
        while (bits.size() % 5 != 0) {
            bits.add(0);
        }
        StringBuilder code = new StringBuilder(CODE_START);
        for (int i = 0; i < bits.size(); i += 5) {
            int value = 0;
            for (int k = 0; k < 5; k++) {
                value = value << 1 | bits.get(i + k);
            }
            if (i > 0 && i / 5 % 4 == 0) {
                code.append('-');
            }
            code.append(SIGNS.charAt(value));
        }
        return code.toString();
    }

    private static void put(List<Integer> bits, int value, int count) {
        for (int k = count - 1; k >= 0; k--) {
            bits.add(value >> k & 1);
        }
    }

    /**
     * Reads a share code back into a design.
     *
     * @param code the code as it was typed: small letters, spaces and missing dashes are fine
     * @param name the name to give the board
     * @return the design
     * @throws IllegalArgumentException if the code is not a share code of a board, or a sign of it is wrong
     */
    public static BoardDesign fromShareCode(String code, String name) {
        // The look of the board, if the code carries one, stands behind the signs and is read as it is.
        String whole = code == null ? "" : code.strip();
        int mark = whole.indexOf(LOOK_MARK);
        BoardLook look = mark < 0 ? BoardLook.NONE : BoardLook.decode(whole.substring(mark + 1));
        String typed = (mark < 0 ? whole : whole.substring(0, mark)).toUpperCase(Locale.ROOT)
                .replaceAll("[\\s-]", "");
        String start = CODE_START.replace("-", "");
        if (!typed.startsWith(start) || typed.length() <= start.length()) {
            throw new IllegalArgumentException("Not a share code of a board");
        }
        List<Integer> bits = new ArrayList<>();
        for (char sign : typed.substring(start.length()).toCharArray()) {
            int value = SIGNS.indexOf(sign);
            if (value < 0) {
                throw new IllegalArgumentException("Not a share code of a board");
            }
            put(bits, value, 5);
        }
        int[] at = {0};
        try {
            Game.Level level = Game.Level.values()[take(bits, at, 2)];
            int length = take(bits, at, 9);
            int specials = take(bits, at, 7);
            char[] squares = new char[length];
            java.util.Arrays.fill(squares, PLAIN);
            for (int i = 0; i < specials; i++) {
                int place = take(bits, at, 9);
                squares[place] = KINDS.charAt(take(bits, at, 3));
            }
            int check = 7;
            for (int i = 0; i < at[0]; i++) {
                check = (check * 31 + bits.get(i)) % 1024;
            }
            if (check != take(bits, at, 10)) {
                throw new IllegalArgumentException("A sign of the share code is wrong");
            }
            return new BoardDesign(name, level, new String(squares), look.fitting(length));
        } catch (IndexOutOfBoundsException e) {
            throw new IllegalArgumentException("Not a share code of a board", e);
        }
    }

    private static int take(List<Integer> bits, int[] at, int count) {
        int value = 0;
        for (int k = 0; k < count; k++) {
            value = value << 1 | bits.get(at[0]++);
        }
        return value;
    }
}
