package view;

import model.*;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The admin's test panel (NFR-30): a column on the left of the game screen of a test game, a pink card with a white box
 * for each part, like the other cards of the game. With it the admin reaches any situation of the game in seconds, for testing and for the
 * screenshots of the report:
 * <ul>
 *     <li>choose the result of the next roll: the step die and the Boost die (the UltraBoost die when a surprise gave
 *         an extra roll); SET rolls it at once;</li>
 *     <li>put any panther on any square of its path, or back in its castle;</li>
 *     <li>ask a question of any difficulty and topic, or show any surprise, right now;</li>
 *     <li>end the game now.</li>
 * </ul>
 * The panel only passes the admin's choices to its {@link Listener}, which answers whether the game accepted them; the
 * game model checks them. It is also an observer
 * of the game (Observer pattern): its log lists everything that happens in the test game, with the time and a comic tag
 * like the game's own action log.
 */
public final class TestPanel extends JPanel implements Game.Listener, BoardPanel.TestEdits {

    /**
     * Receives the admin's choices on the test panel.
     */
    public interface Listener {

        /**
         * @param step       step-die value, 1–6
         * @param multiplier Boost or UltraBoost value, or 0 when the level has no such die
         * @return {@code true} if the game accepted the choice
         */
        boolean nextRollChosen(int step, int multiplier);

        /**
         * @param piece    the panther to put somewhere else
         * @param progress the square of its path, or {@link Piece#IN_CASTLE}
         * @return {@code true} if the game accepted the choice
         */
        boolean placeChosen(Piece piece, int progress);

        /**
         * MOVE was pressed: the current player's panther moves this many squares, by the rules of the game.
         *
         * @param piece the panther to move
         * @param steps squares to move: positive forward, negative back
         * @return {@code true} if the game accepted the choice
         */
        boolean moveChosen(Piece piece, int steps);

        /**
         * @param difficulty the difficulty of the question to ask now
         * @param topic      the topic of the question, or {@code null} for any topic
         * @return {@code true} if the game accepted the choice
         */
        boolean questionChosen(Game.Level difficulty, Question.Topic topic);

        /**
         * @param surprise the surprise to show now
         * @return {@code true} if the game accepted the choice
         */
        boolean surpriseChosen(Surprise surprise);

        /**
         * End the game now was pressed.
         *
         * @return {@code true} if the game accepted the choice
         */
        boolean finishChosen();

        /**
         * The turn timer was switched on or off.
         *
         * @param on {@code true} for on
         * @return {@code true} if the game accepted the choice
         */
        boolean timerSwitched(boolean on);

        /**
         * @param seconds the new length of every turn
         * @return {@code true} if the game accepted the choice
         */
        boolean turnTimeChosen(int seconds);

        /**
         * @param seconds the time left in the current turn
         * @return {@code true} if the game accepted the choice
         */
        boolean timeLeftChosen(int seconds);

        /**
         * @param pause {@code true} to stop the countdown, {@code false} to continue it
         * @return {@code true} if the game accepted the choice
         */
        boolean timerPauseChosen(boolean pause);

        /**
         * TIME OUT NOW was pressed: the time of the current turn ends, so the computer plays it.
         *
         * @return {@code true} if the game accepted the choice
         */
        boolean timeOutChosen();

        /**
         * The admin puts a panther at home, by dropping it on the home in the middle of the board.
         *
         * @param piece the panther
         * @return {@code true} if the game did it
         */
        boolean homeChosen(Piece piece);

        /**
         * The admin changes a square of the board to another kind.
         *
         * @param square        the square clicked on the board
         * @param type          its new kind
         * @param questionLevel the difficulty of a question square, or {@code null}
         * @return {@code true} if the game changed it
         */
        boolean squareChosen(Square square, Square.Type type, Game.Level questionLevel);

        /**
         * The BOARD EDITOR tab at the top of the panel was pressed: the board editor opens in the place of this panel.
         */
        default void editorChosen() {
        }
    }

    /**
     * A kind of square the admin can put on the board: a question square of a difficulty, a surprise, a star or a
     * plain square.
     *
     * @param type  the kind
     * @param level the difficulty of a question square, or {@code null}
     */
    private record SquareKind(Square.Type type, Game.Level level) {

        /**
         * @param level the level of the game
         * @return the kinds the admin can put on that level's board: no questions or surprises on a level without them
         */
        static List<SquareKind> of(Game.Level level) {
            List<SquareKind> kinds = new ArrayList<>();
            if (level.questionSquares() > 0) {
                for (Game.Level difficulty : Game.Level.values()) {
                    kinds.add(new SquareKind(Square.Type.QUESTION, difficulty));
                }
                kinds.add(new SquareKind(Square.Type.SURPRISE, null));
            }
            kinds.add(new SquareKind(Square.Type.STAR, null));
            kinds.add(new SquareKind(Square.Type.REGULAR, null));
            return kinds;
        }

        /**
         * @return the kind in words
         */
        String text() {
            return type == Square.Type.QUESTION ? Assets.Texts.get("test.kind.QUESTION", Assets.Texts.level(level))
                    : Assets.Texts.get("test.kind." + type.name());
        }
    }

    /** The turn lengths the admin can choose, in seconds. */
    private static final Integer[] TURN_SECONDS = {10, 20, 30, 45, 60, 90, 120};

    /** Pink of the frame, the PUT button and the hover tips. */
    private static final Color PINK = Theme.Brand.DEEP_PINK;
    /** Purple of the section headings and the arrows of the drop-downs. */
    private static final Color PURPLE = Theme.Brand.DEEP_PURPLE;
    /** Lavender border of the drop-downs and the number fields. */
    private static final Color FIELD_BORDER = new Color(0xC9B8F5);
    /** Dark ink of the labels and the values. */
    private static final Color INK = new Color(0x1A1530);
    /** Grey of the units, the times and the hints. */
    private static final Color MUTED = new Color(0x6E6888);
    /** Very light lavender of the log. */
    private static final Color LOG_BACK = new Color(0xF8F6FD);
    /** Width of the panel: room for the longest words of every language (topics, units) without cutting them. */
    static final int WIDTH = 460;
    /** Width of every action button (SET, MOVE, PUT, ASK, SHOW), so they line up in one column. */
    private static final int BUTTON_WIDTH = 86;
    /** Width of the small drop-downs and number fields (Step, Boost, Panther, Walk, Put on). */
    private static final int SMALL_FIELD = 72;
    /** Height of every drop-down, number field and button, with the side of the raised keys. */
    private static final int ROW_HEIGHT = 36;
    /** The light purple of the arrow boxes of the drop-downs and number fields. */
    private static final Color TINT = new Color(0xEDE4FF);
    /** The side under the drop-downs and number fields. */
    private static final Color SIDE = Theme.Brand.PURPLE;

    // The colors of the panel in the appearance in use: light on the light look, the dark panel colors of the game,
    // with neon edges, on the dark look.

    /**
     * @return the face of the panel
     */
    static Color panelFace() {
        return Keys.dark() ? Theme.surface() : Color.WHITE;
    }

    /**
     * @return the face of the boxes, the drop-downs and the number fields
     */
    static Color face() {
        return Keys.dark() ? Theme.surfaceHighlight() : Color.WHITE;
    }

    /**
     * @return the frames of the panel and its boxes
     */
    static Color frame() {
        return Keys.dark() ? new Color(0x3A3A5E) : INK;
    }

    /**
     * @return the hard shadow under a box
     */
    static Color shadow() {
        return Keys.dark() ? Color.BLACK : INK;
    }

    /**
     * @return the letters of the labels and the values
     */
    static Color letters() {
        return Keys.dark() ? Theme.text() : INK;
    }

    /**
     * @return the grey of the units, the times and the hints
     */
    static Color muted() {
        return Keys.dark() ? Theme.textMuted() : MUTED;
    }

    /**
     * @return the border of the drop-downs and the number fields
     */
    static Color fieldBorder() {
        return Keys.dark() ? new Color(0x55557A) : FIELD_BORDER;
    }

    /**
     * @return the light purple of the arrow boxes, the chosen item and the small boxes inside a box
     */
    private static Color tint() {
        return Keys.dark() ? new Color(0x2A2350) : TINT;
    }

    /**
     * @return the back of the log
     */
    private static Color logBack() {
        return Keys.dark() ? new Color(0x11111D) : LOG_BACK;
    }
    /** Width of the labels at the start of a row. */
    private static final int LABEL_WIDTH = 66;
    /** Pixels the log moves for one notch of the mouse wheel. */
    private static final int LOG_SCROLL_STEP = 22;
    /** Pixels the whole panel moves for one notch of the mouse wheel. */
    public static final int SCROLL_STEP = 48;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Game.State game;
    private final JComboBox<Integer> step = new JComboBox<>(new Integer[]{1, 2, 3, 4, 5, 6});
    private final JComboBox<Integer> multiplier = new JComboBox<>();
    /** Whose panther the Move section moves or puts: the player whose turn it is, unless the admin picks another. */
    private final PlayerPicker player = new PlayerPicker();
    private final JComboBox<Integer> panther = new JComboBox<>(new Integer[]{1, 2, 3, 4});
    /** Squares to move with MOVE: positive forward, negative back. */
    private final JSpinner steps = new JSpinner(new SpinnerNumberModel(3, -20, 60, 1));
    private final JSpinner square = new JSpinner();
    private final JComboBox<Game.Level> questionLevel = new JComboBox<>(Game.Level.values());
    /** The topic of the question to ask: "any topic" first, then every topic of the course. */
    private final JComboBox<Object> questionTopic = new JComboBox<>();
    private final JComboBox<Surprise> surprise = new JComboBox<>(Surprise.values());
    /** The kind of square a click on the board puts there. */
    private final JComboBox<SquareKind> squareKind = new JComboBox<>();
    /** On: a click on a square of the board changes it to the chosen kind. */
    private final OnOffSwitch editSwitch = new OnOffSwitch();
    private boolean editing;
    /** Receives the admin's choices. */
    private final Listener choices;
    private final LogView log = new LogView();
    /** Why a choice was refused; long reasons wrap over several lines instead of being cut. */
    private final Widgets.Paragraph problem = new Widgets.Paragraph(" ", Theme.Fonts.SMALL, Theme.error(), WIDTH - 60)
            .setCentered(true);
    /** The countdown of the current turn, as a colored bar. */
    private final TimerBar timerBar = new TimerBar();
    /** Turns the turn timer on or off. */
    private final OnOffSwitch timerSwitch = new OnOffSwitch();
    private final JComboBox<Integer> turnSeconds = new JComboBox<>(TURN_SECONDS);
    private final JSpinner secondsLeft = new JSpinner(new SpinnerNumberModel(5, 1, 120, 1));
    private Widgets.Button pauseButton;
    private boolean timerPaused;
    /** The short explanation that appears under MOVE or PUT while the mouse rests on it. */
    private final TipLine tip = new TipLine();
    /** The name of the multiplier die next to its drop-down: the level's die, or UltraBoost for an extra roll. */
    private final JLabel multiplierName = label(" ");
    /** {@code true} while the multiplier drop-down offers the UltraBoost die of an extra roll. */
    private boolean bonusFaces;

    /** The title of the panel. */
    private final JComponent heading = new Title(Assets.Texts.get("test.title").toUpperCase(java.util.Locale.ROOT));
    /** The short neon line under the title. */
    private final JComponent underline = new Keys.Underline(130);

    /**
     * Builds the panel of a test game: a white card with the neon stripe along its top and a framed white box for each
     * part, every control in the same columns.
     *
     * @param game     the test game
     * @param listener receives the admin's choices
     */
    public TestPanel(Game.State game, Listener listener) {
        super(new GridBagLayout());
        this.game = game;
        this.choices = listener;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(24, 18, 16, 18));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(0, 0, 6, 0);

        // The two tabs of the panel beside the board: this panel and the board editor.
        c.insets = new Insets(0, 0, 14, 0);
        add(new Tabs(false, choices::editorChosen), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 6, 0);
        // Title in the middle, with the short neon line under it.
        add(heading, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 10, 0);
        add(underline, c);
        c.insets = new Insets(0, 0, 14, 0);

        for (Box box : List.of(rollBox(listener), moveBox(listener), boardBox(), questionBox(listener),
                surpriseBox(listener), timerBox(listener))) {
            c.gridy++;
            add(box, c);
        }

        // End the game, in the middle, and under it why a choice was refused.
        c.gridy++;
        c.insets = new Insets(2, 0, 12, 0);
        add(finishRow(listener), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 6, 0);
        add(problem, c);

        // The log takes the room that is left.
        c.gridy++;
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.insets = new Insets(0, 0, 0, 0);
        add(logBox(), c);

        styleFields();
        game.addListener(this);
        log.add("TEST", PURPLE, Assets.Texts.get("test.log.started", Assets.Texts.level(game.level()),
                game.players().size()));
    }

    /**
     * @param listener receives the admin's choices
     * @return the box of the next roll: Step, Boost and SET in one row
     */
    private Box rollBox(Listener listener) {
        bonusFaces = !game.nextRollIsBonus();
        refreshRollChoices();
        Widgets.Button setRoll = button(Assets.Texts.get("test.set"), Theme.Brand.LIGHT_PURPLE,
                Theme.Brand.DEEP_PURPLE);
        setRoll.addActionListener(e -> run(() -> {
            if (listener.nextRollChosen((Integer) step.getSelectedItem(), (Integer) multiplier.getSelectedItem())) {
                log.add("SET", PINK, Assets.Texts.get("test.log.rollSet", step.getSelectedItem(), multiplierText()));
            }
        }));
        Box roll = new Box(Assets.Texts.get("test.nextRoll"));
        multiplierName.setHorizontalAlignment(SwingConstants.TRAILING);
        // Two drop-downs and a button share this row, so its drop-downs are a little narrower.
        roll.row(label(Assets.Texts.get("test.step")), fixed(step, SMALL_FIELD - 10), multiplierName,
                fixed(multiplier, SMALL_FIELD - 10), setRoll);
        return roll;
    }

    /**
     * @param listener receives the admin's choices
     * @return the box that moves a panther: the player, the panther, then MOVE (a real move) and PUT (no effect)
     */
    private Box moveBox(Listener listener) {
        panther.addActionListener(e -> updateSquareRange());
        player.onChange(this::updateSquareRange);
        Widgets.Button move = button(Assets.Texts.get("test.move"), new Color(0x2CC8FF), new Color(0x2E8BFF));
        // The move itself is written in the log when the game reports it.
        move.addActionListener(e -> run(() -> listener.moveChosen(selectedPiece(), (Integer) steps.getValue())));
        Widgets.Button put = button(Assets.Texts.get("test.put"), new Color(0xFF7AB6), PINK);
        put.addActionListener(e -> run(() -> {
            Piece piece = selectedPiece();
            int to = (Integer) square.getValue();
            if (listener.placeChosen(piece, to)) {
                log.add("PUT", PINK, Assets.Texts.get("test.log.placed", piece.owner().name(), piece.number(),
                        squareText(to)));
            }
        }));
        tip.explain(move, Assets.Texts.get("test.tip.move"));
        tip.explain(put, Assets.Texts.get("test.tip.put"));
        Box moving = new Box(Assets.Texts.get("test.place"));
        moving.row(label(Assets.Texts.get("test.player")), stretch(player));
        moving.row(label(Assets.Texts.get("test.panther")), fixed(panther, SMALL_FIELD), null);
        moving.row(label(Assets.Texts.get("test.walk")), fixed(steps, SMALL_FIELD), unit(Assets.Texts.get("test.walkUnit")),
                move);
        moving.row(label(Assets.Texts.get("test.putOn")), fixed(square, SMALL_FIELD), unit(Assets.Texts.get("test.putUnit")),
                put);
        moving.line(tip);
        return moving;
    }

    /**
     * @return the box that changes the board: the kind of square and a switch; while it is on, a click on a square of
     *         the board changes it to that kind. Under them, how to take a panther across the board.
     */
    private Box boardBox() {
        for (SquareKind kind : SquareKind.of(game.level())) {
            squareKind.addItem(kind);
        }
        squareKind.setRenderer(renderer(v -> v instanceof SquareKind k ? k.text() : v));
        editSwitch.setOn(false);
        editSwitch.setToolTipText(Assets.Texts.get("test.boardEdit"));
        editSwitch.onChange(on -> {
            editing = on;
            editSwitch.setOn(on);
        });
        Box board = new Box(Assets.Texts.get("test.board"));
        board.row(label(Assets.Texts.get("test.boardKind")), stretch(squareKind), editSwitch);
        board.line(hint(Assets.Texts.get("test.boardHint")));
        return board;
    }

    @Override
    public void squareClicked(Square square) {
        if (!editing || !(squareKind.getSelectedItem() instanceof SquareKind kind)) {
            return;
        }
        run(() -> {
            if (choices.squareChosen(square, kind.type(), kind.level())) {
                log.add("BOARD", Theme.Brand.GOLD, Assets.Texts.get("test.log.square", kind.text()));
            }
        });
    }

    @Override
    public void pantherDropped(Piece piece, Square square, boolean inCastle) {
        run(() -> {
            if (inCastle) {
                if (choices.placeChosen(piece, Piece.IN_CASTLE)) {
                    log.add("PUT", PINK, Assets.Texts.get("test.log.placed", piece.owner().name(), piece.number(),
                            squareText(Piece.IN_CASTLE)));
                }
                return;
            }
            int progress = square == null ? -2 : piece.path().indexOf(square);
            if (progress == piece.lastIndex()) {
                if (choices.homeChosen(piece)) {
                    log.add("PUT", PINK, Assets.Texts.get("test.log.home", piece.owner().name(), piece.number()));
                }
            } else if (progress < 0) {
                showProblem(Assets.Texts.get("test.notOnPath", piece.owner().name(), piece.number()));
            } else if (choices.placeChosen(piece, progress)) {
                log.add("PUT", PINK, Assets.Texts.get("test.log.placed", piece.owner().name(), piece.number(),
                        squareText(progress)));
            }
        });
    }

    /**
     * Tells the admin that this square keeps its kind.
     */
    public void showSquareFixed() {
        showProblem(Assets.Texts.get("test.squareFixed"));
    }

    /**
     * @param listener receives the admin's choices
     * @return the box that asks a question: the level and the topic in one row and ASK under them; in a level without
     *         questions its controls are off and a line says why
     */
    private Box questionBox(Listener listener) {
        boolean questions = game.level().questionSquares() > 0;
        questionLevel.setRenderer(renderer(v -> v instanceof Game.Level l ? Assets.Texts.level(l) : v));
        questionTopic.addItem(Assets.Texts.get("test.anyTopic"));
        for (Question.Topic topic : Question.Topic.values()) {
            questionTopic.addItem(topic);
        }
        questionTopic.setRenderer(renderer(v -> v instanceof Question.Topic t ? Assets.Texts.topic(t) : v));
        Widgets.Button ask = button(Assets.Texts.get("test.ask"), new Color(0x2CC8FF), new Color(0x2E8BFF));
        ask.addActionListener(e -> run(() -> listener.questionChosen((Game.Level) questionLevel.getSelectedItem(),
                selectedTopic())));
        Box question = new Box(Assets.Texts.get("test.question"));
        // The level and the topic side by side, the topic with all the room left so long topics are never cut, and
        // ASK under them at the end of the row.
        question.row(fixed(questionLevel, 110), stretch(questionTopic));
        question.row(null, ask);
        for (JComponent part : List.of(questionLevel, questionTopic, ask)) {
            part.setEnabled(questions);
        }
        if (!questions) {
            question.line(hint(Assets.Texts.get("test.easyHasNone")));
        }
        return question;
    }

    /**
     * @param listener receives the admin's choices
     * @return the box that shows a surprise: the surprise and SHOW in one row; off in a level without surprises
     */
    private Box surpriseBox(Listener listener) {
        surprise.setRenderer(renderer(v -> v instanceof Surprise s ? Assets.Texts.surpriseTitle(s) : v));
        Widgets.Button draw = button(Assets.Texts.get("test.draw"), new Color(0xFF7AB6), PINK);
        draw.addActionListener(e -> run(() -> listener.surpriseChosen((Surprise) surprise.getSelectedItem())));
        Box surprises = new Box(Assets.Texts.get("test.surprise"));
        surprises.row(stretch(surprise), draw);
        boolean questions = game.level().questionSquares() > 0;
        surprise.setEnabled(questions);
        draw.setEnabled(questions);
        return surprises;
    }

    /**
     * @param listener receives the admin's choices
     * @return the box of the turn timer: on or off, the length of a turn, the time left now, pause, and time out now
     */
    private Box timerBox(Listener listener) {
        timerSwitch.onChange(on -> run(() -> {
            if (listener.timerSwitched(on)) {
                log.add("TIMER", Theme.Brand.SKY, Assets.Texts.get(on ? "test.log.timerOn" : "test.log.timerOff"));
            }
        }));
        turnSeconds.setSelectedItem(Game.TURN_TIME_LIMIT_SECONDS);
        Widgets.Button setTurn = button(Assets.Texts.get("test.set"), Theme.Brand.LIGHT_PURPLE,
                Theme.Brand.DEEP_PURPLE);
        setTurn.addActionListener(e -> run(() -> {
            int seconds = (Integer) turnSeconds.getSelectedItem();
            if (listener.turnTimeChosen(seconds)) {
                log.add("TIMER", Theme.Brand.SKY, Assets.Texts.get("test.log.timerTurn", seconds));
            }
        }));
        Widgets.Button setLeft = button(Assets.Texts.get("test.set"), Theme.Brand.LIGHT_PURPLE,
                Theme.Brand.DEEP_PURPLE);
        setLeft.addActionListener(e -> run(() -> {
            int seconds = (Integer) secondsLeft.getValue();
            if (listener.timeLeftChosen(seconds)) {
                log.add("TIMER", Theme.Brand.SKY, Assets.Texts.get("test.log.timerLeft", seconds));
            }
        }));
        pauseButton = button(Assets.Texts.get("test.timerPause"), new Color(0x2CC8FF), new Color(0x2E8BFF));
        pauseButton.addActionListener(e -> run(() -> {
            boolean pause = !timerPaused;
            if (listener.timerPauseChosen(pause)) {
                log.add("TIMER", Theme.Brand.SKY,
                        Assets.Texts.get(pause ? "test.log.timerPaused" : "test.log.timerResumed"));
            }
        }));
        Widgets.Button timeOut = button(Assets.Texts.get("test.timeOut"), new Color(0xFDBA74), new Color(0xF97316));
        timeOut.addActionListener(e -> run(() -> {
            if (listener.timeOutChosen()) {
                log.add("TIMER", Theme.Brand.SKY, Assets.Texts.get("test.log.timeOut"));
            }
        }));
        Box timerBox = new Box(Assets.Texts.get("test.timer"));
        timerSwitch.setToolTipText(Assets.Texts.get("test.timerOnOff"));
        timerBox.row(stretch(timerBar), timerSwitch);
        // Turn and Left now together in a light inner box, "Change the time".
        Box change = new Box(Assets.Texts.get("test.changeTime"), null, true);
        change.row(label(Assets.Texts.get("test.timerTurn")), fixed(turnSeconds, SMALL_FIELD),
                smallUnit(Assets.Texts.get("test.timerTurnUnit")), setTurn);
        change.row(label(Assets.Texts.get("test.timerLeft")), fixed(secondsLeft, SMALL_FIELD),
                smallUnit(Assets.Texts.get("test.timerLeftUnit")), setLeft);
        timerBox.line(change);
        timerBox.row(stretch(pauseButton), stretch(timeOut));
        return timerBox;
    }

    /**
     * @param listener receives the admin's choices
     * @return the row with the button that ends the game, in the middle
     */
    private JPanel finishRow(Listener listener) {
        Widgets.Button finish = button(Assets.Texts.get("test.finish"), new Color(0xFF6B81), new Color(0xE0284A));
        finish.addActionListener(e -> run(listener::finishChosen));
        JPanel end = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        end.setOpaque(false);
        end.add(finish);
        return end;
    }

    /**
     * @return the box of the log, which can be scrolled and cleared
     */
    private Box logBox() {
        JScrollPane logScroll = new JScrollPane(log, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        logScroll.setBorder(BorderFactory.createLineBorder(new Color(0xE4DCFA), 2, true));
        logScroll.getViewport().setBackground(logBack());
        logScroll.setPreferredSize(new Dimension(WIDTH - 60, 210));
        logScroll.setMinimumSize(new Dimension(WIDTH - 60, 170));
        logScroll.getVerticalScrollBar().setUnitIncrement(LOG_SCROLL_STEP);
        passWheelOnAtTheEnds(logScroll);
        log.setScroll(logScroll);
        Box logBox = new Box(Assets.Texts.get("test.log"), clearLogButton());
        logBox.fill(logScroll);
        return logBox;
    }

    /**
     * Gives every drop-down and number field of the panel the look of the keys, lays the panel out in the reading
     * direction and lines up the labels of each box.
     */
    private void styleFields() {
        for (JComboBox<?> combo : List.of(step, multiplier, panther, questionLevel, questionTopic, surprise,
                squareKind)) {
            styleCombo(combo);
        }
        styleSpinner(steps);
        styleSpinner(secondsLeft);
        styleCombo(turnSeconds);
        refreshPlayer();
        styleSpinner(square);
        Assets.Texts.applyOrientation(this);
        // Laying out the panel in the reading direction puts the numbers back at the end of their fields.
        centerNumber(steps);
        centerNumber(square);
        centerNumber(secondsLeft);
        for (Component part : getComponents()) {
            if (part instanceof Box box) {
                lineUpLabels(box, widestLabel(box, 0));
            }
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(WIDTH, super.getPreferredSize().height);
    }

    /**
     * Stops observing the game, when the test game ends or is left.
     */
    public void close() {
        game.removeListener(this);
    }

    /**
     * Shows the countdown of the current turn in the Timer part.
     *
     * @param remaining seconds left in the turn
     * @param limit     seconds per turn
     * @param on        {@code true} if the turn timer is on
     * @param paused    {@code true} if the admin paused it
     * @param urgent    {@code true} in the last seconds of the turn
     */
    public void showTimer(int remaining, int limit, boolean on, boolean paused, boolean urgent) {
        timerPaused = paused;
        timerSwitch.setOn(on);
        timerBar.show(remaining, on, paused, urgent);
        if (pauseButton != null) {
            pauseButton.setText(Assets.Texts.get(paused ? "test.timerResume" : "test.timerPause"));
        }
        if (((SpinnerNumberModel) secondsLeft.getModel()).getMaximum() instanceof Integer max && max != limit) {
            SpinnerNumberModel model = (SpinnerNumberModel) secondsLeft.getModel();
            model.setMaximum(limit);
            if ((Integer) model.getValue() > limit) {
                model.setValue(limit);
            }
        }
    }

    /**
     * Tells the admin, in the panel itself, that the game refused the last choice.
     */
    public void showRefused() {
        showProblem(Assets.Texts.get("test.refused"));
    }

    /**
     * Tells the admin that the bank has no question of the chosen difficulty and topic.
     *
     * @param difficulty the chosen difficulty
     * @param topic      the chosen topic, or {@code null} for any topic
     */
    public void showNoQuestion(Game.Level difficulty, Question.Topic topic) {
        showProblem(Assets.Texts.get("test.noQuestion", Assets.Texts.level(difficulty),
                topic != null ? Assets.Texts.topic(topic) : Assets.Texts.get("test.anyTopic")));
    }

    /**
     * Tells the admin that MOVE works only for the player whose turn it is.
     *
     * @param current the player whose turn it is
     */
    public void showNotOnTurn(Player current) {
        showProblem(Assets.Texts.get("test.moveTurnOnly", current.name()));
    }

    /**
     * Shows why a choice was not carried out, under the buttons and in the log.
     *
     * @param text what is wrong and what to do
     */
    private void showProblem(String text) {
        problem.setText(text);
        log.add("NO", Theme.error(), text);
    }

    /**
     * The card with a frame and the neon stripe of the game along its top: white with a dark frame on the light look,
     * the dark panel color with a soft frame on the dark look.
     */
    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth();
        int h = getHeight();
        RoundRectangle2D card = new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 24, 24);
        g2.setColor(panelFace());
        g2.fill(card);
        // The neon stripe along the top, raised by a dark edge under it.
        Shape clip = g2.getClip();
        g2.clip(card);
        g2.setPaint(new LinearGradientPaint(3, 0, w - 3, 0, new float[]{0f, 0.5f, 1f}, Keys.STRIPE));
        g2.fillRect(3, 3, w - 6, 9);
        g2.setColor(shadow());
        g2.fillRect(3, 12, w - 6, 2);
        g2.setClip(clip);
        g2.setColor(frame());
        g2.setStroke(new BasicStroke(2.5f));
        g2.draw(card);
        g2.dispose();
    }

    // ------------------------------------------------------------------ the log (Observer pattern)

    @Override
    public void diceRolled(Player p, Dice.Roll roll) {
        log.add("ROLL", Theme.Brand.SKY, Assets.Texts.get("test.log.rolled", p.name(),
                Assets.Texts.roll(roll, game.level().multiplierDieName())));
    }

    @Override
    public void pieceMoved(Move.Result result) {
        Piece piece = result.move().piece();
        log.add("MOVE", new Color(0x1FAA63), Assets.Texts.get("test.log.moved", piece.owner().name(), piece.number(),
                squareText(result.move().from()), squareText(result.move().to())));
        for (Piece victim : result.captured()) {
            log.add("EAT", new Color(0xF97316), Assets.Texts.get("test.log.captured", piece.owner().name(),
                    victim.owner().name()));
        }
    }

    @Override
    public void questionAsked(Player p, Question question) {
        log.add("QUIZ", PURPLE, Assets.Texts.get("test.log.question", p.name(),
                Assets.Texts.levelInQuestion(question.level()), Assets.Texts.topic(question.topic()), question.id()));
    }

    @Override
    public void questionAnswered(Game.Answer answer) {
        Question q = Assets.Texts.question(answer.question());
        String chosen = q.answers().get(answer.chosenIndex());
        if (answer.wasCorrect()) {
            log.add("SMART", new Color(0x1FAA63), Assets.Texts.get("test.log.right", answer.player().name(), chosen));
        } else {
            log.add("OOPS", Theme.error(), Assets.Texts.get("test.log.wrong", answer.player().name(), chosen,
                    q.correctAnswer()));
        }
    }

    @Override
    public void turnStarted(Player p, boolean extraRoll) {
        if (!extraRoll) {
            log.add("TURN", Theme.Brand.BLUE, Assets.Texts.get("test.log.turn", p.name()));
        }
        refreshRollChoices();
        refreshPlayer();
    }

    @Override
    public void testChanged() {
        refreshRollChoices();
        refreshPlayer();
    }

    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        log.add("SURPRISE", new Color(0xA855F7), Assets.Texts.get("test.log.surprise", event.player().name(),
                Assets.Texts.surpriseTitle(event.surprise())));
    }

    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        log.add("NOMOVE", new Color(0x8A84A3), Assets.Texts.noticeTitle(notice));
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        log.add("HOME", PURPLE, Assets.Texts.get("test.log.over", Assets.Texts.formatDuration(duration)));
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Clears the last explanation and passes a choice on.
     */
    private void run(Runnable choice) {
        problem.setText(" ");
        choice.run();
    }

    /**
     * @return the chosen topic of the question, or {@code null} for any topic
     */
    private Question.Topic selectedTopic() {
        return questionTopic.getSelectedItem() instanceof Question.Topic t ? t : null;
    }

    /**
     * Offers the faces of the die the next roll really uses: the level's Boost die, none on Easy, or the UltraBoost
     * die (1–6) when a surprise gave the current player an extra roll. The chosen value is kept when it still fits.
     */
    private void refreshRollChoices() {
        boolean bonus = game.nextRollIsBonus();
        if (bonus == bonusFaces && multiplier.getItemCount() > 0) {
            return;
        }
        bonusFaces = bonus;
        Object kept = multiplier.getSelectedItem();
        multiplier.removeAllItems();
        int faces = game.nextRollMultiplierFaces();
        if (faces == 0) {
            multiplier.addItem(Dice.Roll.NO_MULTIPLIER);
        } else {
            for (int m = 1; m <= faces; m++) {
                multiplier.addItem(m);
            }
        }
        multiplier.setEnabled(faces > 0);
        if (kept != null) {
            multiplier.setSelectedItem(kept);
        }
        multiplierName.setText(bonus ? Dice.ULTRA_BOOST_NAME
                : game.level().hasMultiplierDie() ? game.level().multiplierDieName() : " ");
        revalidate();
    }

    /**
     * @return the lines of the log, oldest first, as "tag: text" (for the tests)
     */
    List<String> logLines() {
        return log.lines();
    }

    /**
     * The panther chosen in the drop-downs.
     */
    private Piece selectedPiece() {
        Player owner = player.selected() != null ? player.selected() : game.currentPlayer();
        int number = (Integer) panther.getSelectedItem();
        return owner.pieces().stream().filter(p -> p.number() == number).findFirst().orElseThrow();
    }

    /**
     * Chooses the player whose turn it is in the Move section, and the squares that player's chosen panther can be put
     * on.
     */
    private void refreshPlayer() {
        player.offer(game.players(), game.currentPlayer());
        updateSquareRange();
    }

    /**
     * The squares a panther can be put on: its castle (-1) up to the square before its home square.
     */
    private void updateSquareRange() {
        if (panther.getSelectedItem() == null) {
            return;
        }
        if (player.selected() == null && game.players().isEmpty()) {
            return;
        }
        Piece piece = selectedPiece();
        int current = Math.max(Piece.IN_CASTLE, Math.min(piece.progress(), piece.lastIndex() - 1));
        square.setModel(new SpinnerNumberModel(current, Piece.IN_CASTLE, piece.lastIndex() - 1, 1));
        styleSpinner(square);
        square.applyComponentOrientation(getComponentOrientation());
        centerNumber(square);
    }

    /**
     * @param root  a part of the panel
     * @param widest the widest row label found so far
     * @return the width of the widest label at the start of a row
     */
    private static int widestLabel(Container root, int widest) {
        for (Component part : root.getComponents()) {
            if (part instanceof JLabel label && Boolean.TRUE.equals(label.getClientProperty(ROW_LABEL))) {
                // The size the label needs with its font now, not the size it was given when its row was built.
                widest = Math.max(widest, Math.max(LABEL_WIDTH, label.getUI().getPreferredSize(label).width + 2));
            } else if (part instanceof Container inner) {
                widest = widestLabel(inner, widest);
            }
        }
        return widest;
    }

    /**
     * Gives the labels at the start of the rows of one box the same width, so every control of the box starts in the
     * same column, also in languages with longer words.
     */
    private static void lineUpLabels(Container root, int width) {
        for (Component part : root.getComponents()) {
            if (part instanceof JLabel label && Boolean.TRUE.equals(label.getClientProperty(ROW_LABEL))) {
                Dimension size = new Dimension(width, ROW_HEIGHT);
                label.setPreferredSize(size);
                label.setMinimumSize(size);
            } else if (part instanceof Container inner) {
                lineUpLabels(inner, width);
            }
        }
    }

    /**
     * @return "castle" for the castle, otherwise the square number
     */
    private static String squareText(int progress) {
        return progress == Piece.IN_CASTLE ? Assets.Texts.get("test.castle") : String.valueOf(progress);
    }

    /**
     * @return the chosen multiplier, or a dash when the level has no multiplier die
     */
    private String multiplierText() {
        Integer m = (Integer) multiplier.getSelectedItem();
        return m == null || m == Dice.Roll.NO_MULTIPLIER ? "-" : "×" + m;
    }

    /**
     * The small CLEAR button of the log.
     */
    private Widgets.Button clearLogButton() {
        Widgets.Button clear = button(Assets.Texts.get("test.clearLog"), new Color(0x2CC8FF), new Color(0x2E8BFF));
        clear.setFont(Theme.Fonts.baseFont(13, true));
        clear.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        clear.setPreferredSize(null);
        clear.addActionListener(e -> {
            log.clear();
            log.add("TEST", PURPLE, Assets.Texts.get("test.log.cleared"));
        });
        return clear;
    }

    /**
     * Lets the mouse wheel go on to the whole panel when the log is already at its top or bottom, so scrolling over
     * the log never gets stuck.
     */
    private static void passWheelOnAtTheEnds(JScrollPane inner) {
        inner.setWheelScrollingEnabled(false);
        inner.addMouseWheelListener(e -> {
            JScrollBar bar = inner.getVerticalScrollBar();
            int delta = (int) Math.round(e.getPreciseWheelRotation() * bar.getUnitIncrement() * 3);
            boolean atTop = bar.getValue() <= bar.getMinimum();
            boolean atBottom = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum();
            if (delta != 0 && !(delta < 0 && atTop) && !(delta > 0 && atBottom)) {
                bar.setValue(bar.getValue() + delta);
                return;
            }
            JScrollPane outer = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, inner);
            if (outer != null) {
                outer.dispatchEvent(SwingUtilities.convertMouseEvent(inner, e, outer));
            }
        });
    }

    /**
     * Gives a control a fixed width and the height of a row.
     */
    private static <T extends JComponent> T fixed(T control, int width) {
        Dimension size = new Dimension(width, ROW_HEIGHT);
        control.setPreferredSize(size);
        control.setMinimumSize(size);
        control.setMaximumSize(size);
        return control;
    }

    /** Marks a control that takes the width that is left in its row. */
    private static final String STRETCH = "testPanel.stretch";

    /** Marks the label at the start of a row. */
    private static final String ROW_LABEL = "testPanel.rowLabel";
    /** Marks a row of a box; it holds the layout of the row on a computer. */
    private static final String ROW = "testPanel.row";

    /**
     * Lets a control take the width that is left in its row.
     */
    private static <T extends JComponent> T stretch(T control) {
        control.putClientProperty(STRETCH, true);
        Dimension size = new Dimension(60, ROW_HEIGHT);
        control.setMinimumSize(size);
        control.setPreferredSize(size);
        return control;
    }

    /**
     * A label at the start of a row.
     */
    static JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.Fonts.BOLD);
        label.setForeground(letters());
        return label;
    }

    /**
     * The grey unit after a number field ("squares", "square").
     */
    private static JLabel unit(String text) {
        JLabel unit = new JLabel(text);
        unit.setFont(Theme.Fonts.baseFont(15, false));
        unit.setForeground(muted());
        return unit;
    }

    /**
     * The unit in the inner box of the timer, a little smaller, so the row keeps room for its SET button.
     */
    private static JLabel smallUnit(String text) {
        JLabel unit = unit(text);
        unit.setFont(Theme.Fonts.baseFont(13, false));
        return unit;
    }

    /**
     * A small hint, wrapped to the width of a box.
     */
    static JComponent hint(String text) {
        return new Widgets.Paragraph(text, Theme.Fonts.SMALL, muted(), WIDTH - 90);
    }

    /**
     * A gradient pill button of the panel; every action button has the same size, so they line up.
     */
    static Widgets.Button button(String text, Color from, Color to) {
        Widgets.Button button = new Widgets.Button(text, from, true);
        button.setGradient(from, to);
        button.setFont(Theme.Fonts.baseFont(16, true));
        button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        button.setPreferredSize(new Dimension(Math.max(BUTTON_WIDTH, button.getPreferredSize().width), ROW_HEIGHT));
        // Never squeezed by a full row, so every action button keeps the same size.
        button.setMinimumSize(button.getPreferredSize());
        return button;
    }

    /**
     * The two tabs at the top of the panel beside the board, in the look of the game's switch: two halves of the same
     * size joined in one round switch, TEST PANEL and BOARD EDITOR. The half of the panel that is shown is purple;
     * pressing the other half opens the other panel in its place.
     */
    static final class Tabs extends JPanel {

        /**
         * @param editorShown {@code true} on the board editor, {@code false} on the test panel
         * @param toOther     opens the other panel
         */
        Tabs(boolean editorShown, Runnable toOther) {
            super(new GridLayout(1, 2, 0, 0));
            setOpaque(false);
            Half test = new Half(Assets.Texts.get("test.title"), !editorShown);
            Half editor = new Half(Assets.Texts.get("editor.title"), editorShown);
            editor.setToolTipText(Assets.Texts.get("editor.keyTip"));
            (editorShown ? test : editor).addActionListener(e -> toOther.run());
            add(test);
            add(editor);
        }

        /**
         * One half of the tabs.
         */
        private static final class Half extends JButton {

            private final boolean chosen;

            /**
             * @param text   the name of the panel
             * @param chosen {@code true} for the panel that is shown
             */
            /** The face of the chosen half: the light purple of a chosen key of Settings. */
            private static final Color CHOSEN = new Color(0xC4A8FF);

            Half(String text, boolean chosen) {
                super(text);
                this.chosen = chosen;
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                // The letters of the chosen keys of Settings.
                setFont(Theme.Fonts.BOLD);
                setCursor(Cursor.getPredefinedCursor(chosen ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
            }

            @Override
            public Dimension getPreferredSize() {
                return new Dimension(120, ROW_HEIGHT + 4);
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(60, ROW_HEIGHT + 4);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight() - Keys.DEPTH;
                // The two halves are one round switch: each half draws its end of it and is cut in the middle.
                boolean first = getX() < getParent().getWidth() / 2;
                double x = first ? 1.5 : 1.5 - w;
                g2.clipRect(0, 0, w, getHeight());
                RoundRectangle2D under = new RoundRectangle2D.Double(x, 1.5 + Keys.DEPTH, 2 * w - 3, h - 3, h - 3,
                        h - 3);
                g2.setColor(Theme.Brand.DEEP_PURPLE);
                g2.fill(under);
                g2.setColor(frame());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(under);
                RoundRectangle2D face = new RoundRectangle2D.Double(x, 1.5, 2 * w - 3, h - 3, h - 3, h - 3);
                if (chosen) {
                    // The light purple of a chosen key of Settings.
                    g2.setColor(CHOSEN);
                } else {
                    g2.setColor(face());
                }
                g2.fill(face);
                g2.setColor(INK);
                g2.draw(face);
                // The line between the two halves.
                g2.fillRect(first ? w - 1 : 0, 2, 1, h - 3);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(chosen ? Theme.Brand.INK : muted());
                g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f,
                        (h + fm.getAscent() - fm.getDescent()) / 2f);
                g2.dispose();
            }
        }
    }

    /**
     * Paints the card of a panel beside the board: its face, the neon stripe along its top and its frame.
     *
     * @param g the graphics of the panel
     * @param w its width
     * @param h its height
     */
    static void paintCard(Graphics g, int w, int h) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D card = new RoundRectangle2D.Double(3, 3, w - 6, h - 6, 24, 24);
        g2.setColor(panelFace());
        g2.fill(card);
        Shape clip = g2.getClip();
        g2.clip(card);
        g2.setPaint(new LinearGradientPaint(3, 0, w - 3, 0, new float[]{0f, 0.5f, 1f}, Keys.STRIPE));
        g2.fillRect(3, 3, w - 6, 9);
        g2.setColor(shadow());
        g2.fillRect(3, 12, w - 6, 2);
        g2.setClip(clip);
        g2.setColor(frame());
        g2.setStroke(new BasicStroke(2.5f));
        g2.draw(card);
        g2.dispose();
    }

    /**
     * A drop-down that shows values through a function, in the middle of the field.
     */
    private static ListCellRenderer<Object> renderer(java.util.function.UnaryOperator<Object> shown) {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                                                          boolean focus) {
                JLabel c = (JLabel) super.getListCellRendererComponent(list, shown.apply(value), index, selected, focus);
                c.setHorizontalAlignment(SwingConstants.CENTER);
                c.setFont(Theme.Fonts.baseFont(15, true));
                c.setBackground(selected ? tint() : face());
                c.setOpaque(index >= 0);
                c.setForeground(list.isEnabled() ? letters() : muted());
                // The value in the closed key sits in the middle of the face next to the arrow box, which leaves room
                // for two digits in the small fields.
                c.setBorder(index < 0 ? BorderFactory.createEmptyBorder()
                        : BorderFactory.createEmptyBorder(4, 6, 4, 6));
                return c;
            }
        };
    }

    /** Width of the arrow of a drop-down. */
    private static final int ARROW_WIDTH = 28;

    /**
     * A drop-down as a round key: a white face with a dark outline, raised on a purple side, the value in the middle
     * and the arrow in a light purple box at the end.
     */
    private static void styleCombo(JComboBox<?> combo) {
        combo.setFont(Theme.Fonts.baseFont(15, true));
        combo.setFocusable(false);
        combo.setOpaque(false);
        if (!(combo.getRenderer() instanceof DefaultListCellRenderer custom) || custom.getClass()
                == DefaultListCellRenderer.UIResource.class) {
            @SuppressWarnings("unchecked")
            JComboBox<Object> any = (JComboBox<Object>) combo;
            any.setRenderer(renderer(v -> v));
        }
        combo.setUI(new Keys.DropDownLook(() -> arrowButton(true), null) {
            @Override
            protected void paintFace(Graphics2D g2, JComponent c, Rectangle arrowBox) {
                Keys.paintKey(g2, c, c.isEnabled() ? SIDE : fieldBorder(), tint(), arrowBox, true, face(),
                        c.isEnabled() ? frame() : fieldBorder());
            }

            @Override
            @SuppressWarnings("unchecked")
            public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
                ListCellRenderer<Object> shown = (ListCellRenderer<Object>) comboBox.getRenderer();
                Component value = shown.getListCellRendererComponent((JList<Object>) (JList<?>) listBox,
                        comboBox.getSelectedItem(), -1, false, false);
                // A long word (for example in Russian) first uses the room kept for centering, then a smaller font,
                // so it is never cut to "...".
                if (value instanceof JLabel label && label.getPreferredSize().width > bounds.width) {
                    label.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
                    float size = label.getFont().getSize2D();
                    while (size > 11 && label.getPreferredSize().width > bounds.width) {
                        size--;
                        label.setFont(label.getFont().deriveFont(size));
                    }
                }
                currentValuePane.paintComponent(g, value, comboBox, bounds.x, bounds.y, bounds.width, bounds.height,
                        false);
            }
        });
        // The look-and-feel sets its own colors when the new look is installed, so these come after it.
        combo.setBackground(face());
        combo.setForeground(letters());
        // Room for the side under the key.
        combo.setBorder(BorderFactory.createEmptyBorder(1, 4, 1 + Keys.DEPTH, 2));
    }

    /**
     * A white arrow button with a small purple triangle, down for a drop-down, up or down for a number field.
     */
    private static JButton arrowButton(boolean down) {
        return arrowButton(down, false);
    }

    /**
     * An arrow button; a button of a number field also gets a thin line between it and the number.
     */
    private static JButton arrowButton(boolean down, boolean ofNumberField) {
        JButton arrow = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double cx = getWidth() / 2.0;
                double cy = getHeight() / 2.0;
                Path2D p = new Path2D.Double();
                if (down && ofNumberField) {
                    p.moveTo(cx - 4, cy - 2);
                    p.lineTo(cx + 4, cy - 2);
                    p.lineTo(cx, cy + 2);
                } else if (down) {
                    p.moveTo(cx - 5, cy - 2);
                    p.lineTo(cx + 5, cy - 2);
                    p.lineTo(cx, cy + 4);
                } else {
                    p.moveTo(cx - 4, cy + 2);
                    p.lineTo(cx + 4, cy + 2);
                    p.lineTo(cx, cy - 2);
                }
                p.closePath();
                // The arrow lies in the light purple box the key paints behind it.
                g2.setColor(isEnabled() ? letters() : fieldBorder());
                g2.fill(p);
                g2.dispose();
            }
        };
        arrow.setBorder(BorderFactory.createEmptyBorder());
        arrow.setPreferredSize(new Dimension(ARROW_WIDTH, ROW_HEIGHT - 4));
        arrow.setFocusable(false);
        arrow.setContentAreaFilled(false);
        return arrow;
    }

    /**
     * A white number field with the value in the middle and small purple arrows.
     */
    private static void styleSpinner(JSpinner spinner) {
        spinner.setUI(new javax.swing.plaf.basic.BasicSpinnerUI() {
            @Override
            public void paint(Graphics g, JComponent c) {
                // A rounded key on a purple side, with the arrows in a light purple box at the end.
                Rectangle arrows = null;
                for (Component part : c.getComponents()) {
                    if (part instanceof JButton button) {
                        arrows = arrows == null ? button.getBounds() : arrows.union(button.getBounds());
                    }
                }
                Graphics2D g2 = (Graphics2D) g.create();
                Keys.paintKey(g2, c, SIDE, tint(), arrows, false, face(), frame());
                g2.dispose();
                super.paint(g, c);
            }

            @Override
            protected Component createNextButton() {
                JButton next = arrowButton(false, true);
                next.setPreferredSize(new Dimension(18, (ROW_HEIGHT - 4) / 2));
                installNextButtonListeners(next);
                return next;
            }

            @Override
            protected Component createPreviousButton() {
                JButton previous = arrowButton(true, true);
                previous.setPreferredSize(new Dimension(18, (ROW_HEIGHT - 4) / 2));
                installPreviousButtonListeners(previous);
                return previous;
            }
        });
        spinner.setFont(Theme.Fonts.baseFont(15, true));
        spinner.setOpaque(false);
        spinner.setBackground(face());
        // Room for the side under the key; the arrows touch the end of the key.
        spinner.setBorder(BorderFactory.createEmptyBorder(2, 4, 2 + Keys.DEPTH, 2));
        // Plain digits and a plain minus in every language: a Hebrew or Arabic number format would add an invisible
        // direction mark that shows -1 as 1-.
        JSpinner.NumberEditor plain = new JSpinner.NumberEditor(spinner, "0");
        plain.getFormat().setDecimalFormatSymbols(java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT));
        spinner.setEditor(plain);
        JFormattedTextField number = plain.getTextField();
        number.setValue(spinner.getValue());
        // The game lays every screen out right to left in Hebrew and Arabic; the number itself stays left to right.
        number.addPropertyChangeListener("componentOrientation", e -> {
            if (!number.getComponentOrientation().isLeftToRight()) {
                number.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
                number.setHorizontalAlignment(SwingConstants.CENTER);
            }
        });
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            JFormattedTextField field = editor.getTextField();
            editor.setOpaque(false);
            field.setOpaque(false);
            field.setBackground(face());
            field.setForeground(letters());
            field.setCaretColor(letters());
            field.setFont(Theme.Fonts.baseFont(15, true));
            field.setHorizontalAlignment(SwingConstants.CENTER);
            field.setBorder(BorderFactory.createEmptyBorder());
            field.setColumns(2);
        }
        fixed(spinner, SMALL_FIELD);
    }

    /**
     * Puts the number of a number field in the middle of the field.
     */
    private static void centerNumber(JSpinner spinner) {
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            // A number is written left to right in every language, so -1 never turns into 1-.
            editor.getTextField().putClientProperty(Assets.Texts.KEEPS_DIRECTION, Boolean.TRUE);
            editor.getTextField().setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
            editor.getTextField().setHorizontalAlignment(SwingConstants.CENTER);
        }
    }

    /**
     * One part of the panel: a white rounded box with a dark frame, a small hard shadow and a dark heading, then rows of
     * controls (or, inside another box, a light lavender box with a dashed frame). In every row the label
     * comes first, the last control is pushed to the end, and the controls in between keep their widths, so the same
     * kinds of controls line up from box to box.
     */
    static final class Box extends JPanel {

        private final GridBagConstraints c = new GridBagConstraints();

        /**
         * @param heading the heading of the box
         */
        Box(String heading) {
            this(heading, null);
        }

        /** {@code true} for a light box inside another box. */
        private final boolean inner;

        /**
         * @param heading the heading of the box
         * @param action  a small button at the end of the heading, or {@code null}
         */
        Box(String heading, JComponent action) {
            this(heading, action, false);
        }

        /** The heading of the box. */
        private final JLabel title;

        /**
         * @param heading the heading of the box
         * @param action  a small button at the end of the heading, or {@code null}
         * @param inner   {@code true} for a light lavender box with a dashed frame inside another box
         */
        Box(String heading, JComponent action, boolean inner) {
            super(new GridBagLayout());
            this.inner = inner;
            setOpaque(false);
            setBorder(inner ? BorderFactory.createEmptyBorder(8, 6, 4, 6)
                    : BorderFactory.createEmptyBorder(12, 14, 14 + 4, 14 + 4));
            title = new JLabel(heading.toUpperCase(java.util.Locale.ROOT));
            title.setFont(Theme.Fonts.comicFont(inner ? 15f : 21f, title.getText()));
            // Dark headings; a box of the panel has a small pink-purple mark before its heading.
            title.setForeground(inner ? (Keys.dark() ? Theme.neonPurple() : PURPLE) : letters());
            if (!inner) {
                title.setIcon(new Icon() {
                    @Override
                    public void paintIcon(Component c, Graphics g, int x, int y) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.setPaint(new GradientPaint(x, y, Keys.STRIPE[0], x, y + 14, Keys.STRIPE[1]));
                        g2.fill(new RoundRectangle2D.Double(x, y, 5, 14, 4, 4));
                        g2.dispose();
                    }

                    @Override
                    public int getIconWidth() {
                        return 5;
                    }

                    @Override
                    public int getIconHeight() {
                        return 14;
                    }
                });
                title.setIconTextGap(8);
            }
            JPanel top = new JPanel(new BorderLayout(8, 0));
            top.setOpaque(false);
            top.add(title, BorderLayout.CENTER);
            if (action != null) {
                top.add(action, BorderLayout.LINE_END);
            }
            c.gridx = 0;
            c.gridy = 0;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(0, 0, 8, 0);
            add(top, c);
        }

        /**
         * Adds a row. A {@code null} part keeps its place empty.
         *
         * @param parts the label first (if any), then the controls; the last one goes to the end of the row
         */
        void row(Component... parts) {
            JPanel row = new JPanel(new GridBagLayout());
            row.setOpaque(false);
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = 0;
            boolean anyStretch = false;
            for (Component part : parts) {
                anyStretch |= part instanceof JComponent j && Boolean.TRUE.equals(j.getClientProperty(STRETCH));
            }
            for (int i = 0; i < parts.length; i++) {
                Component part = parts[i] == null ? javax.swing.Box.createHorizontalStrut(0) : parts[i];
                boolean stretch = part instanceof JComponent j && Boolean.TRUE.equals(j.getClientProperty(STRETCH));
                boolean pushedToEnd = !anyStretch && i == parts.length - 1 && i > 0;
                g.gridx = i;
                g.weightx = stretch || pushedToEnd ? 1 : 0;
                g.fill = stretch ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
                g.anchor = pushedToEnd ? GridBagConstraints.LINE_END : GridBagConstraints.LINE_START;
                g.insets = new Insets(0, i == 0 ? 0 : 8, 0, 0);
                if (i == 0 && part instanceof JLabel label) {
                    // Every row starts with a label of the same width, so the controls after it line up.
                    Dimension size = new Dimension(Math.max(LABEL_WIDTH, label.getPreferredSize().width), ROW_HEIGHT);
                    label.setPreferredSize(size);
                    label.setMinimumSize(size);
                    label.putClientProperty(ROW_LABEL, true);
                }
                row.add(part, g);
            }
            row.putClientProperty(ROW, row.getLayout());
            line(row);
        }

        /**
         * Adds a full-width line, for example a hint.
         *
         * @param line the component
         */
        void line(JComponent line) {
            c.gridy++;
            c.insets = new Insets(0, 0, 8, 0);
            add(line, c);
        }

        /**
         * Adds a component that takes all the room that is left (the log).
         *
         * @param body the component
         */
        void fill(JComponent body) {
            c.gridy++;
            c.weighty = 1;
            c.fill = GridBagConstraints.BOTH;
            c.insets = new Insets(0, 0, 0, 0);
            add(body, c);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (inner) {
                // A light lavender box with a dashed lavender frame.
                RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
                g2.setColor(Keys.dark() ? new Color(0x1C1A33) : new Color(0xF4F0FF));
                g2.fill(box);
                g2.setColor(fieldBorder());
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f,
                        new float[]{6f, 4f}, 0f));
                g2.draw(box);
            } else {
                // A white box with a dark frame and a small hard shadow.
                int s = 4;
                RoundRectangle2D box = new RoundRectangle2D.Double(1.25, 1.25, getWidth() - s - 2.5,
                        getHeight() - s - 2.5, 16, 16);
                g2.setColor(shadow());
                g2.fill(new RoundRectangle2D.Double(1.25 + s, 1.25 + s, getWidth() - s - 2.5, getHeight() - s - 2.5,
                        16, 16));
                g2.setColor(face());
                g2.fill(box);
                g2.setColor(frame());
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(box);
            }
            g2.dispose();
        }
    }

    /**
     * "TEST PANEL" in comic letters in the middle, in the dark letters of the other screens' titles.
     */
    static final class Title extends JComponent {

        private final String text;
        private final Font font;

        /**
         * @param text the title
         */
        Title(String text) {
            this.text = text;
            this.font = Theme.Fonts.comicFont(38f, text);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font);
            return new Dimension(fm.stringWidth(text) + 12 + Theme.textSlack(fm, text), fm.getHeight());
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            String shown = Assets.Texts.directional(text);
            int x = (getWidth() - fm.stringWidth(shown)) / 2;
            float y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2f;
            // A soft blue shadow, then the letters: dark on the light look, white on the dark look.
            g2.setColor(Keys.dark() ? new Color(0x2563EB) : new Color(0xA5D8FF));
            g2.drawString(shown, x + 2, y + 2);
            g2.setColor(Keys.dark() ? Color.WHITE : new Color(0x2A2560));
            g2.drawString(shown, x, y);
            g2.dispose();
        }
    }

    /**
     * Chooses whose panther the Move section moves or puts: looks like the other drop-downs (a white field with the
     * player's color dot and name in the middle, and a purple arrow); a click opens the list of players. It follows the
     * player whose turn it is at every new turn.
     */
    private static final class PlayerPicker extends JComponent {

        private final Font font = Theme.Fonts.baseFont(15, true);
        private List<Player> players = List.of();
        private Player selected;
        private Runnable onChange = () -> { };

        /**
         * Creates an empty picker.
         */
        PlayerPicker() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    if (isEnabled()) {
                        openList();
                    }
                }
            });
        }

        /**
         * @param action runs when the admin picks another player
         */
        void onChange(Runnable action) {
            onChange = action;
        }

        /**
         * Offers the players and picks one.
         *
         * @param all     every player of the game
         * @param current the player to pick
         */
        void offer(List<Player> all, Player current) {
            players = List.copyOf(all);
            selected = current;
            getAccessibleContext().setAccessibleName(selected == null ? "" : Assets.Texts.nameAndColor(selected));
            revalidate();
            repaint();
        }

        /**
         * @return the picked player, or {@code null} before the first {@link #offer}
         */
        Player selected() {
            return selected;
        }

        /**
         * @return the words in the field
         */
        String text() {
            return selected == null ? "" : Assets.Texts.nameAndColor(selected);
        }

        /**
         * Opens the list of players under the field.
         */
        private void openList() {
            JPopupMenu menu = new JPopupMenu();
            menu.setBorder(BorderFactory.createLineBorder(fieldBorder(), 2));
            menu.setBackground(face());
            for (Player p : players) {
                JMenuItem item = new JMenuItem(Assets.Texts.nameAndColor(p));
                item.setFont(font);
                item.setForeground(new Color(p.color().rgb()).darker());
                item.setBackground(p == selected ? tint() : face());
                item.setHorizontalAlignment(SwingConstants.CENTER);
                item.setPreferredSize(new Dimension(getWidth(), ROW_HEIGHT));
                item.addActionListener(e -> {
                    selected = p;
                    getAccessibleContext().setAccessibleName(Assets.Texts.nameAndColor(p));
                    repaint();
                    onChange.run();
                });
                menu.add(item);
            }
            menu.applyComponentOrientation(getComponentOrientation());
            menu.show(this, 0, getHeight());
        }

        /**
         * @return the accessible context, so screen readers and the screen test can read the chosen player
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(160, ROW_HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, ROW_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            int w = getWidth();
            int h = getHeight();
            // A round key on a purple side, the arrow in a light purple box at the end.
            Rectangle box = new Rectangle(rtl ? 2 : w - ARROW_WIDTH - 4, 0, ARROW_WIDTH + 2, h);
            Keys.paintKey(g2, this, SIDE, tint(), box, true, face(), frame());
            h -= Keys.DEPTH;
            double ax = box.getCenterX();
            double cy = h / 2.0;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(ax - 5, cy - 2);
            arrow.lineTo(ax + 5, cy - 2);
            arrow.lineTo(ax, cy + 4);
            arrow.closePath();
            g2.setColor(letters());
            g2.fill(arrow);
            if (selected != null) {
                // The color dot and the name together in the middle of the field.
                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics();
                String shown = Assets.Texts.directional(Assets.Texts.nameAndColor(selected));
                double dot = 11;
                double total = dot + 8 + fm.stringWidth(shown);
                double start = (rtl ? ARROW_WIDTH + 4 : 0) + (w - ARROW_WIDTH - 4 - total) / 2;
                double dx = rtl ? start + total - dot : start;
                double tx = rtl ? start : start + dot + 8;
                g2.setColor(new Color(selected.color().rgb()));
                g2.fill(new java.awt.geom.Ellipse2D.Double(dx, (h - dot) / 2, dot, dot));
                g2.setColor(letters());
                g2.drawString(shown, (float) tx, (h + fm.getAscent() - fm.getDescent()) / 2f);
            }
            g2.dispose();
        }
    }

    /**
     * The countdown of the turn as a round raised bar with a small clock: purple, red in the last seconds, light when the
     * timer is off.
     */
    private static final class TimerBar extends JComponent {

        private final Font font = Theme.Fonts.comicFont(22f, "0:00");
        private String text = " ";
        private Color from = Theme.Brand.LIGHT_PURPLE;
        private Color to = PURPLE;

        /**
         * Creates the bar.
         */
        TimerBar() {
            setOpaque(false);
        }

        /**
         * @param remaining seconds left
         * @param on        {@code true} if the timer is on
         * @param paused    {@code true} if it is paused
         * @param urgent    {@code true} in the last seconds
         */
        void show(int remaining, boolean on, boolean paused, boolean urgent) {
            String time = String.format("%d:%02d", remaining / 60, remaining % 60);
            if (!on) {
                text = Assets.Texts.get("test.timerOffShow");
                from = Keys.dark() ? new Color(0x22223A) : new Color(0xECE8F6);
                to = from;
            } else {
                text = Assets.Texts.get(paused ? "test.timerPausedShow" : "test.timerShow", time);
                from = urgent ? new Color(0xFF7A88) : Theme.Brand.LIGHT_PURPLE;
                to = urgent ? new Color(0xE0284A) : PURPLE;
            }
            getAccessibleContext().setAccessibleName(text);
            repaint();
        }

        /**
         * @return the words on the bar
         */
        String text() {
            return text;
        }

        /**
         * Gives the drawn bar a name that screen readers and the screen test can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, 40 + Keys.DEPTH);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double w = getWidth() - 3;
            double h = getHeight() - Keys.DEPTH - 3;
            boolean off = from.equals(to);
            // A round bar with a dark outline on a deeper side, and a small clock before the time.
            RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, h, h);
            g2.setColor(off ? fieldBorder() : to.darker());
            g2.fill(under);
            g2.setColor(frame());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(under);
            RoundRectangle2D bar = new RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
            g2.setPaint(new GradientPaint(0, 0, from, (float) w, 0, to));
            g2.fill(bar);
            g2.setColor(frame());
            g2.draw(bar);
            String shown = Assets.Texts.directional(text);
            Font f = font.canDisplayUpTo(shown) == -1 ? font : Theme.Fonts.baseFont(18, true);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            double clock = 14;
            double total = clock + 8 + fm.stringWidth(shown);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double start = 1.5 + (w - total) / 2;
            double cx = ltr ? start + clock / 2 : start + total - clock / 2;
            double cy = 1.5 + h / 2;
            Color ink = off ? muted() : Color.WHITE;
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(cx - clock / 2, cy - clock / 2, clock, clock));
            g2.draw(new java.awt.geom.Line2D.Double(cx, cy, cx, cy - 4));
            g2.draw(new java.awt.geom.Line2D.Double(cx, cy, cx + 3, cy));
            double tx = ltr ? start + clock + 8 : start;
            g2.drawString(shown, (float) tx, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }
    }

    /**
     * Two halves of the same size joined in one round switch, ON and OFF: the chosen half is green, the other white.
     */
    private static final class OnOffSwitch extends JComponent {

        private final Font font = Theme.Fonts.baseFont(14, true);
        private boolean on = true;
        private java.util.function.Consumer<Boolean> onChange = value -> { };

        /**
         * Creates the switch, on.
         */
        OnOffSwitch() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    boolean leftHalf = e.getX() < getWidth() / 2;
                    boolean wantOn = leftHalf == getComponentOrientation().isLeftToRight();
                    if (isEnabled() && wantOn != on) {
                        onChange.accept(wantOn);
                    }
                }
            });
            getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.on"));
        }

        /**
         * @param action runs with the new state when the admin clicks the other half
         */
        void onChange(java.util.function.Consumer<Boolean> action) {
            onChange = action;
        }

        /**
         * @param value {@code true} for on
         */
        void setOn(boolean value) {
            if (on != value) {
                on = value;
                getAccessibleContext().setAccessibleName(Assets.Texts.get(on ? "settings.on" : "settings.off"));
                repaint();
            }
        }

        /**
         * Gives the drawn switch a name that screen readers and the screen test can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(130, ROW_HEIGHT + 2);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            // One round switch on a green side: two halves of the same size, the chosen half green.
            h -= Keys.DEPTH;
            RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w - 3, h - 3, h - 3, h - 3);
            g2.setColor(new Color(0x16A34A));
            g2.fill(under);
            g2.setColor(frame());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(under);
            RoundRectangle2D frame = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, h - 3, h - 3);
            g2.setColor(face());
            g2.fill(frame);
            Shape clip = g2.getClip();
            g2.clip(frame);
            int half = w / 2;
            int onX = ltr ? 0 : half;
            g2.setColor(new Color(0x4ADE80));
            g2.fillRect(on ? onX : (ltr ? half : 0), 0, w - half, h);
            g2.setColor(INK);
            g2.fillRect(half - 1, 0, 2, h);
            g2.setClip(clip);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(frame);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            String onText = Assets.Texts.get("settings.on").toUpperCase(java.util.Locale.ROOT);
            String offText = Assets.Texts.get("settings.off").toUpperCase(java.util.Locale.ROOT);
            float base = (h + fm.getAscent() - fm.getDescent()) / 2f;
            int offX = ltr ? half : 0;
            // The chosen half is green with dark letters; the other half has the grey of the look.
            g2.setColor(on ? INK : muted());
            g2.drawString(onText, onX + (half - fm.stringWidth(onText)) / 2f, base);
            g2.setColor(on ? muted() : INK);
            g2.drawString(offText, offX + (w - half - fm.stringWidth(offText)) / 2f, base);
            g2.dispose();
        }
    }

    /**
     * The short explanation of MOVE or PUT: a small white bubble with a pink frame that appears under the button the
     * mouse rests on, and fades out after three seconds. It has a fixed place under the two buttons, so it never covers
     * the other parts of the panel.
     */
    private static final class TipLine extends JComponent {

        /** How long the tip stays before it fades out. */
        private static final int SHOW_MILLIS = 2_400;
        /** How long the fading takes. */
        private static final int FADE_MILLIS = 600;

        private final Font font = Theme.Fonts.baseFont(12, true);
        private final List<String> texts = new ArrayList<>();
        private String text = "";
        private JComponent anchor;
        private float alpha;
        private long shownAt;
        private final Timer timer = new Timer(40, e -> step());

        /**
         * Creates a hidden tip.
         */
        TipLine() {
            setOpaque(false);
        }

        /**
         * Shows a tip when the mouse rests on a button.
         *
         * @param button the button
         * @param words  what the button does
         */
        void explain(JComponent button, String words) {
            texts.add(words);
            button.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseEntered(java.awt.event.MouseEvent e) {
                    show(button, words);
                }
            });
        }

        /**
         * Shows a tip under a button, at full strength, and starts the clock that fades it out.
         *
         * @param button the button
         * @param words  the tip
         */
        void show(JComponent button, String words) {
            anchor = button;
            text = words;
            alpha = 1f;
            shownAt = System.currentTimeMillis();
            timer.restart();
            repaint();
        }

        /**
         * Fades the tip out once its time is over.
         */
        private void step() {
            long age = System.currentTimeMillis() - shownAt;
            if (age <= SHOW_MILLIS) {
                return;
            }
            alpha = Math.max(0f, 1f - (age - SHOW_MILLIS) / (float) FADE_MILLIS);
            if (alpha == 0f) {
                timer.stop();
            }
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, getFontMetrics(font).getHeight() + 16);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (alpha <= 0f || text.isEmpty()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            String shown = Assets.Texts.directional(text);
            int w = Math.min(getWidth() - 2, fm.stringWidth(shown) + 18);
            int h = fm.getHeight() + 8;
            int top = 7;
            // Under the middle of its button, but always inside the panel.
            int middle = getWidth() / 2;
            if (anchor != null && anchor.isShowing() && isShowing()) {
                middle = SwingUtilities.convertPoint(anchor, anchor.getWidth() / 2, 0, this).x;
            }
            int x = Math.max(1, Math.min(getWidth() - w - 1, middle - w / 2));
            RoundRectangle2D bubble = new RoundRectangle2D.Double(x, top, w, h, 12, 12);
            Path2D point = new Path2D.Double();
            point.moveTo(middle - 6, top + 1);
            point.lineTo(middle, top - 6);
            point.lineTo(middle + 6, top + 1);
            point.closePath();
            g2.setColor(face());
            g2.fill(bubble);
            g2.fill(point);
            g2.setColor(PINK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(bubble);
            g2.drawLine(middle - 6, top, middle, top - 6);
            g2.drawLine(middle, top - 6, middle + 6, top);
            g2.setColor(letters());
            g2.drawString(shown, x + (w - fm.stringWidth(shown)) / 2f, top + 4 + fm.getAscent());
            g2.dispose();
        }
    }

    /**
     * The test log: one line per event, oldest on top, each with its time and a colored comic tag like the game's
     * action log (ROLL, GO, CHOMP, QUIZ, SURPRISE, ...). Long texts wrap.
     */
    private static final class LogView extends JComponent implements Scrollable {

        /** One line of the log. */
        private record Entry(String time, String tag, Color color, String text) {
        }

        /** The lines; safe to read while drawing even if a line is added at the same moment. */
        private final List<Entry> entries = new java.util.concurrent.CopyOnWriteArrayList<>();
        private JScrollPane scroll;

        /**
         * Creates an empty log.
         */
        LogView() {
            setOpaque(true);
            setBackground(logBack());
        }

        /**
         * @param scroll the scroll pane that shows the log, so it can follow the newest line
         */
        void setScroll(JScrollPane scroll) {
            this.scroll = scroll;
        }

        /**
         * Adds a line and scrolls to it.
         *
         * @param tag   kind of event (a key of {@code log.*} or {@code test.tag.*})
         * @param color the tag's color
         * @param text  what happened
         */
        void add(String tag, Color color, String text) {
            entries.add(new Entry(LocalTime.now().format(TIME), tag, color, text));
            revalidate();
            repaint();
            SwingUtilities.invokeLater(() -> {
                if (scroll != null) {
                    JScrollBar bar = scroll.getVerticalScrollBar();
                    bar.setValue(bar.getMaximum());
                }
            });
        }

        /**
         * Removes every line.
         */
        void clear() {
            entries.clear();
            revalidate();
            repaint();
        }

        /**
         * @return every line as "tag: text", oldest first
         */
        List<String> lines() {
            return entries.stream().map(e -> e.tag() + ": " + e.text()).toList();
        }

        @Override
        public Dimension getPreferredSize() {
            int width = scroll != null ? scroll.getViewport().getWidth() : WIDTH - 44;
            FontMetrics fm = getFontMetrics(Theme.Fonts.SMALL);
            int height = GAP;
            for (Entry e : entries) {
                height += boxHeight(fm, e, width) + GAP;
            }
            return new Dimension(Math.max(100, width), Math.max(60, height));
        }

        /** Space around and between the boxes of the lines. */
        private static final int GAP = 6;
        /** Space inside the box of a line. */
        private static final int PAD = 7;
        /** Width of the time chip. */
        private static final int TIME_WIDTH = 62;

        /**
         * @return the height of the box of one line of the log
         */
        private int boxHeight(FontMetrics fm, Entry e, int width) {
            return Math.max(20, lines(fm, e, width).size() * fm.getHeight()) + 2 * PAD;
        }

        /**
         * Each line of the log is its own rounded box with a thin border. The time is in a grey chip; right answers
         * are tinted green, wrong answers red and captures orange, the time chip in the same color.
         */
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(getBackground());
            g2.fillRect(0, 0, getWidth(), getHeight());
            FontMetrics fm = getFontMetrics(Theme.Fonts.SMALL);
            Font timeFont = new Font(Font.MONOSPACED, Font.BOLD, 11);
            FontMetrics timeMetrics = g2.getFontMetrics(timeFont);
            double y = GAP;
            for (Entry e : entries) {
                List<String> lines = lines(fm, e, getWidth());
                double h = boxHeight(fm, e, getWidth());
                Color[] tint = tintOf(e.tag());
                // The box of the line.
                RoundRectangle2D box = new RoundRectangle2D.Double(GAP, y, getWidth() - 2 * GAP, h, 12, 12);
                g2.setColor(tint[0]);
                g2.fill(box);
                g2.setColor(tint[1]);
                g2.setStroke(new BasicStroke(1.3f));
                g2.draw(box);
                double row = y + PAD;
                // The time chip.
                double timeX = Widgets.startX(this, GAP + PAD, TIME_WIDTH);
                RoundRectangle2D chip = new RoundRectangle2D.Double(timeX, row, TIME_WIDTH, 20, 8, 8);
                g2.setColor(tint[2]);
                g2.fill(chip);
                g2.setColor(tint[1]);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(chip);
                g2.setFont(timeFont);
                g2.setColor(tint[3]);
                g2.drawString(e.time(), (float) (timeX + (TIME_WIDTH - timeMetrics.stringWidth(e.time())) / 2.0),
                        (float) (row + (20 + timeMetrics.getAscent() - timeMetrics.getDescent()) / 2.0));
                // The comic tag.
                String tag = tagText(e.tag());
                Font tagFont = Theme.Fonts.comicFont(14f, tag);
                FontMetrics tf = g2.getFontMetrics(tagFont);
                double pw = tf.stringWidth(tag) + 14;
                double tagX = Widgets.startX(this, GAP + PAD + TIME_WIDTH + 6, pw);
                g2.setColor(e.color());
                g2.fill(new RoundRectangle2D.Double(tagX, row + 1, pw, 18, 6, 6));
                g2.setColor(Color.WHITE);
                g2.setFont(tagFont);
                g2.drawString(tag, (float) (tagX + 7), (float) (row + 1 + (18 + tf.getAscent() - tf.getDescent()) / 2.0));
                // The text.
                g2.setFont(Theme.Fonts.SMALL);
                g2.setColor(letters());
                double textStart = GAP + PAD + TIME_WIDTH + 6 + pw + 8;
                double lineY = row + Math.max(0, (20 - fm.getHeight()) / 2.0);
                for (String line : lines) {
                    String shown = Assets.Texts.directional(line);
                    g2.drawString(shown, (float) Widgets.startX(this, textStart, fm.stringWidth(shown)),
                            (float) (lineY + fm.getAscent()));
                    lineY += fm.getHeight();
                }
                y += h + GAP;
            }
            g2.dispose();
        }

        /**
         * @param tag the kind of a line
         * @return the fill of its box, its border, the fill of its time chip and the color of the time
         */
        private static Color[] tintOf(String tag) {
            Color[] light = lightTintOf(tag);
            if (!Keys.dark()) {
                return light;
            }
            // On the dark look: a dark box with an edge of the color, and the time in a light shade of it.
            Color edge = light[1];
            return new Color[]{Theme.mix(edge, Theme.surfaceHighlight(), 0.12), Theme.mix(edge, Theme.surfaceHighlight(),
                    0.7), Theme.mix(edge, Theme.surfaceHighlight(), 0.24), Theme.mix(edge, Color.WHITE, 0.6)};
        }

        /**
         * @param tag the kind of a line
         * @return the colors of {@link #tintOf} on the light look
         */
        private static Color[] lightTintOf(String tag) {
            return switch (tag) {
                case "SMART" -> new Color[]{new Color(0xECFDF3), new Color(0x86EFAC), new Color(0xDCFCE7),
                        new Color(0x166534)};
                case "OOPS", "NO" -> new Color[]{new Color(0xFFF1F2), new Color(0xFDA4AF), new Color(0xFFE4E6),
                        new Color(0x9F1239)};
                case "EAT" -> new Color[]{new Color(0xFFF7ED), new Color(0xFDBA74), new Color(0xFFEDD5),
                        new Color(0x9A3412)};
                default -> new Color[]{Color.WHITE, new Color(0xE5E7EB), new Color(0xF1F5F9), new Color(0x475569)};
            };
        }

        /**
         * The words of a tag in the current language.
         */
        private static String tagText(String tag) {
            String key = "log." + tag;
            String text = Assets.Texts.get(key);
            // A missing text comes back as its key (in Hebrew and Arabic with an invisible direction mark).
            boolean missing = text.replace("‏", "").replace("‎", "").strip().equals(key);
            return missing ? Assets.Texts.get("test.tag." + tag) : text;
        }

        /**
         * The text of an entry, wrapped to the width that is left after the time and the tag.
         */
        private List<String> lines(FontMetrics fm, Entry e, int width) {
            String tag = tagText(e.tag());
            FontMetrics tf = getFontMetrics(Theme.Fonts.comicFont(14f, tag));
            double available = Math.max(80, width - 2 * GAP - 2 * PAD - TIME_WIDTH - 6 - tf.stringWidth(tag) - 14 - 8);
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : e.text().split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                // With the room text needs when Windows enlarges the screen, so the end of a line is never cut.
                if (fm.stringWidth(next) + Theme.textSlack(fm, next) > available && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(next);
                }
            }
            lines.add(line.toString());
            return lines;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
