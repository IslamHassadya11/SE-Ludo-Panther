package view;

import model.*;
import model.Dice;
import model.Player;

import javax.swing.*;
import javax.swing.JComponent;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.awt.*;
import java.awt.event.*;
import java.awt.event.ActionEvent;
import java.awt.font.*;
import java.awt.geom.*;
import java.awt.geom.RoundRectangle2D;
import java.time.Duration;
import java.util.*;
import java.util.Arrays;
import java.util.List; // java.util.List, not java.awt.List
import java.util.function.Consumer;

/**
 * The game screen (FR-04, FR-05, FR-07, FR-42, FR-47). Layout:
 * <ul>
 *     <li>top bar: the level, game ID and round counter on the start side; Rules and Quit Game on the end side;</li>
 *     <li>center: the board, which never moves or zooms;</li>
 *     <li>right side: the current player (with the inactivity countdown when it runs), the 3D dice next to the Roll
 *         button (also Space or Enter), the instruction, the event log with colored tags, and the turn order as a
 *         scoreboard: panthers home and opponents eaten ("CHOMP").</li>
 * </ul>
 * Keyboard: Space/Enter roll, 1–4 choose a panther (1–9 an opponent panther after a surprise), Esc quit, F1 rules.
 * While the game is read aloud ({@link Speech}): F3 reads where every panther is, F4 repeats the last sentence.
 * The screen observes the model through {@link Game.Listener} and only displays what happened. Every user action
 * (roll, piece click, Rules, Quit Game) is passed to a handler set by the controller; the screen never decides whether a
 * move is legal.
 * <p>Animations: while dice or a piece are animating the screen is "busy"; tasks that must wait for the animation
 * are queued with {@link #runWhenIdle(Runnable)}.
 */
public final class GamePanel extends Widgets.Background implements Game.Listener {

    /**
     * Receives what the players do on the game screen.
     */
    public interface Listener {

        /**
         * Roll Dice (or Space) was pressed.
         */
        void rollRequested();

        /**
         * A piece was clicked.
         *
         * @param piece the clicked piece
         */
        void pieceClicked(Piece piece);

        /**
         * The notice in the middle of the board was clicked away.
         */
        void noticeClosed();

        /**
         * Rules was pressed.
         */
        void rulesRequested();

        /**
         * Quit Game (or Esc) was pressed.
         */
        void quitRequested();

    }

    /**
     * How long a "can't move" / "third six" / "lost turn" message stays in the middle of the board before play
     * continues; a click closes it earlier (FR-29, TD-10).
     */
    public static final int NOTICE_DISPLAY_MILLIS = 3500;
    /** How long the short "whose turn it is" message stays in the middle of the board. */
    public static final int TURN_BANNER_MILLIS = 1100;

    /** The widest the side panel gets: wide enough for most game actions on one line. */
    private static final int SIDE_WIDTH = 440;
    /** The narrowest the side panel gets, when the board needs the room. */
    private static final int SIDE_MIN_WIDTH = 350;
    private static final int TEXT_WIDTH = 300;

    private final BoardPanel board = new BoardPanel();
    private final DiceView dice = new DiceView();
    private final PlayerCard playerCard = new PlayerCard();
    /** The level of the match and its facts, at the start of the top bar. */
    private final LevelBadge levelBadge = new LevelBadge();
    /** The game number, the room, the round and the game time, in the middle of the top bar. */
    private final ScoreStrip scoreStrip = new ScoreStrip();
    /** The big moment that is shown over the whole screen now, or {@code null}. */
    private Moments.Moment moment;
    /** Redraws the screen while a big moment is shown, and takes the moment away when it is over. */
    private final Timer momentTimer = new Timer(16, e -> {
        if (moment == null || moment.progress(System.nanoTime()) >= 1) {
            moment = null;
            ((Timer) e.getSource()).stop();
        }
        repaint();
    });
    /** {@code true} while the comic effects are switched on; the big moments are part of them. */
    private boolean momentsOn = true;
    /** {@code true} once a panther was eaten in this match, so only the first one is FIRST BLOOD. */
    private boolean bloodDrawn;
    /** The keys under the board that choose how it is looked at: from above (2D) or in 3D. */
    private final Map<BoardPanel.ViewMode, JToggleButton> viewKeys = new EnumMap<>(BoardPanel.ViewMode.class);
    private java.util.function.Consumer<BoardPanel.ViewMode> onBoardView = mode -> { };
    /** In an elimination match it stands in the place of the score strip: who goes out next, and when. */
    private final NextOutCard nextOut = new NextOutCard();
    /** In a match of two teams it stands above the turn order: the two teams with their players. */
    private final TeamsCard teamsCard = new TeamsCard();
    /** What plays, with back, pause and next (F12). */
    private final MusicBar musicBar = new MusicBar();
    private final Widgets.Paragraph rollLabel = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.textMuted(),
            TEXT_WIDTH);
    private final RollFormula formula = new RollFormula();
    /** The column of the admin's test panel next to a test game, or {@code null}. */
    private JComponent testColumn;
    /** The red bar over a test game of the admin's test mode (NFR-30). */
    private final JLabel testBanner = new JLabel(Assets.Texts.get("test.banner"), SwingConstants.CENTER);
    /** The admin's test panel of a test game. */
    private TestPanel testControls;
    /** The column with the dice, the prompt and the turn order. */
    private JPanel sidePanel;
    /** The side panel in its scroll pane, which scrolls only when the window is too low for the whole panel. */
    private JScrollPane sideColumn;
    private final Widgets.Paragraph promptLabel = new Widgets.Paragraph(" ", Theme.Fonts.BOLD, Theme.text(),
            TEXT_WIDTH);
    private final EventLog eventLog = new EventLog();
    private final JPanel playersList = new JPanel();
    private final List<RankingRow> playerRows = new ArrayList<>();
    private final Widgets.Button rollButton = new Widgets.Button(Assets.Texts.get("game.roll"), Theme.neonPurple(), true) {

        @Override
        protected double extraGlow() {
            return isEnabled() ? 0.6 * Theme.Motion.pulse(1.1) : 0;
        }
    };
    /** Rules and Quit Game: raised comic keys, orange and pink. */
    private final Keys.Push rulesButton = new Keys.Push(Assets.Texts.get("game.rules").toUpperCase(Locale.ROOT),
            new Color(0xFF9F1C), Theme.Brand.GOLD, new Color(0xB45309), 19f);
    private final Keys.Push quitButton = new Keys.Push(Assets.Texts.get("game.quit").toUpperCase(Locale.ROOT),
            Theme.Brand.PINK, new Color(0xFF5A5F), new Color(0xB91C4B), 19f);
    /** The pieces that may be clicked now (also chosen with the keys 1–4). */
    private Set<Piece> selectable = Set.of();
    private Consumer<Piece> onPieceClicked = p -> { };
    /** Updates the game clock once per second (FR-04). */
    private final Timer clockTimer = new Timer(1000, e -> updateClock());
    /** Tasks waiting for the current animation to finish. */
    private final List<Runnable> idleTasks = new ArrayList<>();
    private Game.State game;
    /** Reads the match aloud for players who cannot see it, or {@code null} without a match. */
    private GameNarrator narrator;
    /** A notice that arrived while the dice were still tumbling; shown once they land. */
    private String pendingPrompt;
    /** {@code false} when the turn timer is switched off in Settings: no countdown is shown. */
    private boolean timerEnabled = true;
    /** {@code true} while the computer plays for the current player (TD-15); Roll Dice then says "Play Myself". */
    private boolean computerPlaying;
    /** {@code true} while a computer opponent must act: nobody can press Roll Dice or a panther for it. */
    private boolean opponentPlaying;
    /** Called when a notice in the middle of the board is clicked away. */
    private Runnable onNoticeClosed = () -> { };
    /** The last second for which the countdown tick was played. */
    private int lastTickSecond = -1;
    /** The red bar under the top bar while the connection of an online match is lost. */
    private final JLabel connectionBanner = new JLabel(Assets.Texts.get("online.connectionLost"),
            SwingConstants.CENTER);
    /**
     * In an online match: says whether the player who must act now plays at this computer. {@code null} in a match at
     * one computer, where everyone plays here.
     */
    private java.util.function.BooleanSupplier localTurn;
    /** In an online match: the text of the Roll Dice button while another player must act. */
    private java.util.function.Supplier<String> waitingText = () -> " ";


    /**
     * Lays out the top bar on one line: the level badge where reading starts, Rules and Quit Game at the other end,
     * and the bar with the game number, the round and the game time in the middle of the window.
     */
    private static final class TopBarLayout implements LayoutManager {

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int w = 0;
            int h = 0;
            for (Component c : parent.getComponents()) {
                Dimension d = c.getPreferredSize();
                w += d.width;
                h = Math.max(h, d.height);
            }
            return new Dimension(w + 16, h);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return preferredLayoutSize(parent);
        }

        @Override
        public void layoutContainer(Container parent) {
            int w = parent.getWidth();
            int h = parent.getHeight();
            boolean rtl = Assets.Texts.language().isRightToLeft();
            Component start = parent.getComponent(rtl ? 2 : 0);
            Component middle = parent.getComponent(1);
            Component end = parent.getComponent(rtl ? 0 : 2);
            Dimension ds = start.getPreferredSize();
            Dimension dm = middle.getPreferredSize();
            Dimension de = end.getPreferredSize();
            start.setBounds(0, (h - ds.height) / 2, ds.width, ds.height);
            end.setBounds(w - de.width, (h - de.height) / 2, de.width, de.height);
            // The middle of the whole window, not of this bar (the bar has margins), as long as there is room.
            int mid = parent.getParent().getWidth() / 2 - parent.getX();
            // A wide middle (the card of an elimination match) gets no more than the room between the two ends.
            int mw = Math.min(dm.width, Math.max(0, w - ds.width - de.width - 16));
            int x = Math.max(ds.width + 8, Math.min(mid - mw / 2, w - de.width - 8 - mw));
            middle.setBounds(x, (h - dm.height) / 2, mw, dm.height);
        }
    }

    /**
     * @return a color of the bar made light: the candy shade of the color mixed with white
     */
    private static Color pastel(Color accent) {
        return Theme.mix(Theme.Comic.candyColor(accent), Color.WHITE, 0.22);
    }

    /**
     * The level of the match on a round plate in its color, with comic dots, and under it two chips with the facts of
     * the level: the number of squares and the dice.
     */
    private static final class LevelBadge extends JComponent {
        /** Height of the plate and of a chip. */
        private static final double PLATE = 42;
        private static final double CHIP = 25;
        /** Room between the two chips. */
        private static final int CHIP_GAP = 5;

        private Game.Level level;
        private String title = " ";
        private String squares = " ";
        private String dice = " ";

        /**
         * @param level   the level of the match
         * @param title   the title, e.g. "EASY GAME"
         * @param squares the first fact, e.g. "116 squares"
         * @param dice    the second fact, e.g. "Step die + Boost die"
         */
        void show(Game.Level level, String title, String squares, String dice) {
            this.level = level;
            this.title = title;
            this.squares = squares;
            this.dice = dice;
            revalidate();
            repaint();
        }

        private Font titleFont() {
            return Theme.Fonts.comicFont(31f, title);
        }

        private static Font factFont(String fact) {
            return Theme.Fonts.comicFont(16f, fact);
        }

        private int chipWidth(String fact) {
            return getFontMetrics(factFont(fact)).stringWidth(fact) + 30;
        }

        private static Shape pill(double x, double y, double w, double h) {
            return new RoundRectangle2D.Double(x, y, w, h, h, h);
        }

        private double plateWidth() {
            int chips = chipWidth(squares) + chipWidth(dice) + CHIP_GAP;
            return Math.max(getFontMetrics(titleFont()).stringWidth(title) + 64, chips + 24);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension((int) plateWidth() + 12, 82);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (level == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean rtl = Assets.Texts.language().isRightToLeft();
            Color color = Theme.levelKey(level);
            Color ink = Theme.Comic.inkColor();
            double pw = plateWidth();
            // The two chips under the plate, in its middle.
            String[] facts = {squares, dice};
            double chips = chipWidth(squares) + chipWidth(dice) + CHIP_GAP;
            double x = 2 + (pw - chips) / 2;
            double y = 2 + PLATE + 7;
            for (int i = 0; i < facts.length; i++) {
                Font font = factFont(facts[i]);
                FontMetrics fm = g2.getFontMetrics(font);
                double w = chipWidth(facts[i]);
                double cx = rtl ? getWidth() - x - w : x;
                Shape chip = pill(cx, y, w, CHIP);
                g2.setColor(ink);
                g2.fill(pill(cx + 3, y + 4, w, CHIP));
                g2.setColor(i == 0 ? Color.WHITE : pastel(color));
                g2.fill(chip);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(chip);
                g2.setFont(font);
                g2.drawString(facts[i], (float) (cx + (w - fm.stringWidth(facts[i])) / 2),
                        (float) (y + 3 + (CHIP + fm.getAscent() - fm.getDescent()) / 2.0 - 1));
                x += w + CHIP_GAP;
            }
            // The plate with its hard shadow.
            double px = rtl ? getWidth() - 2 - pw - 6 : 2;
            Shape plate = pill(px, 2, pw, PLATE);
            g2.setColor(ink);
            g2.fill(pill(px + 4, 7, pw, PLATE));
            g2.setPaint(new GradientPaint((float) px, 0, color, (float) (px + pw), 0, Theme.levelKeySide(level)));
            g2.fill(plate);
            Shape clip = g2.getClip();
            g2.clip(plate);
            // Comic dots that fade toward the middle, and a light shine along the top.
            g2.setColor(new Color(255, 255, 255, 70));
            for (int r = 0; r < 6; r++) {
                for (int c = 0; c < 9; c++) {
                    double d = Math.max(0, 3.4 - c * 0.42);
                    double dx = c * 9 + (r % 2) * 4.5;
                    double cx = rtl ? px + 6 + dx : px + pw - 6 - dx;
                    double cy = 4 + r * 8;
                    g2.fill(new Ellipse2D.Double(cx - d, cy - d, 2 * d, 2 * d));
                }
            }
            g2.setColor(new Color(255, 255, 255, 60));
            g2.fill(new Rectangle2D.Double(px + 4, 2, pw - 8, 9));
            g2.setClip(clip);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.8f));
            g2.draw(plate);
            FontMetrics tm = g2.getFontMetrics(titleFont());
            Theme.Comic.outlinedText(g2, title, titleFont(), px + pw / 2, 2 + (PLATE + tm.getAscent() - tm.getDescent()) / 2.0,
                    Color.WHITE, 4f);
            g2.dispose();
        }
    }

    /**
     * One bar with the game number, the room of an online match, the round and the game time. Each part is light in
     * its color and starts with a round comic badge: a die, a door, an arrow going round, a clock.
     */
    private static final class ScoreStrip extends JComponent {
        /** Diameter of a badge and height of the bar. */
        private static final double BADGE = 42;
        private static final double BAR = 32;

        /** One part of the bar. */
        private record Part(String text, Color color, boolean time, int badge, String tip) {
        }

        private String gameId = " ";
        private String room;

        /**
         * Makes an empty bar; each part says what it is when the mouse rests on it.
         */
        ScoreStrip() {
            ToolTipManager.sharedInstance().registerComponent(this);
        }

        private String round = " ";
        private String time = "00:00:00";

        /**
         * @param text the game number, e.g. "GAME #12"
         */
        void setGameId(String text) {
            gameId = text;
            changed();
        }

        /**
         * @param text the room of an online match, or {@code null} for a match at one computer
         */
        void setRoom(String text) {
            room = text;
            changed();
        }

        /**
         * @param text the round, e.g. "ROUND 3"
         */
        void setRound(String text) {
            round = text;
            changed();
        }

        /**
         * @param text the game time as HH:MM:SS
         */
        void setTime(String text) {
            time = text;
            changed();
        }

        private void changed() {
            revalidate();
            repaint();
        }

        /**
         * @return the parts in reading order
         */
        private List<Part> parts() {
            List<Part> list = new ArrayList<>();
            list.add(new Part(gameId, Theme.pantherGold(), false, 0, Assets.Texts.get("game.idTip")));
            if (room != null) {
                list.add(new Part(room, Theme.Brand.PINK, false, 1, Assets.Texts.get("online.roomTip")));
            }
            list.add(new Part(round, Theme.neonPurple(), false, 2, Assets.Texts.get("game.roundTip")));
            list.add(new Part(time, Theme.neonCyan(), true, 3, Assets.Texts.get("game.timeTip")));
            if (Assets.Texts.language().isRightToLeft()) {
                Collections.reverse(list);
            }
            return list;
        }

        private static Font font(Part part) {
            return part.time() ? Theme.Fonts.CLOCK : Theme.Fonts.comicFont(19f, part.text());
        }

        private int width(Part part) {
            return getFontMetrics(font(part)).stringWidth(part.text()) + 66;
        }

        @Override
        public Dimension getPreferredSize() {
            int w = 0;
            for (Part part : parts()) {
                w += width(part);
            }
            return new Dimension(w + 10, 50);
        }

        @Override
        public String getToolTipText(MouseEvent e) {
            double x = 2;
            for (Part part : parts()) {
                int w = width(part);
                if (e.getX() >= x && e.getX() < x + w) {
                    return part.tip();
                }
                x += w;
            }
            return null;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            List<Part> parts = parts();
            int total = 0;
            for (Part part : parts) {
                total += width(part);
            }
            boolean rtl = Assets.Texts.language().isRightToLeft();
            double x = 2;
            double y0 = 2 + (BADGE - BAR) / 2;
            // One bar for all of them, each part in its light color.
            RoundRectangle2D bar = new RoundRectangle2D.Double(x, y0, total, BAR, BAR, BAR);
            g2.setColor(ink);
            g2.fill(new RoundRectangle2D.Double(x + 3, y0 + 4, total, BAR, BAR, BAR));
            Shape clip = g2.getClip();
            g2.clip(bar);
            double sx = x;
            for (Part part : parts) {
                int w = width(part);
                g2.setColor(pastel(part.color()));
                g2.fill(new Rectangle2D.Double(sx, y0, w + 1, BAR));
                sx += w;
            }
            g2.setColor(new Color(255, 255, 255, 110));
            g2.fill(new Rectangle2D.Double(x, y0, total, 7));
            g2.setClip(clip);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.6f));
            g2.draw(bar);
            for (Part part : parts) {
                int w = width(part);
                double bx = rtl ? x + w - BADGE + 2 : x - 2;
                paintBadge(g2, part, bx, 2);
                Font font = font(part);
                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics();
                double room = w - BADGE + 2;
                double tx = (rtl ? x : x + BADGE - 2) + (room - fm.stringWidth(part.text())) / 2 + (rtl ? 3 : -3);
                g2.setColor(ink);
                g2.drawString(part.text(), (float) tx, (float) (y0 + (BAR + fm.getAscent() - fm.getDescent()) / 2.0));
                x += w;
            }
            g2.dispose();
        }

        /**
         * Paints the round badge of a part, with its little picture.
         */
        private static void paintBadge(Graphics2D g2, Part part, double bx, double by) {
            Color ink = Theme.Comic.inkColor();
            Color accent = Theme.Comic.candyColor(part.color());
            Ellipse2D badge = new Ellipse2D.Double(bx, by, BADGE, BADGE);
            g2.setColor(ink);
            g2.fill(new Ellipse2D.Double(bx + 2.5, by + 3.5, BADGE, BADGE));
            g2.setPaint(new GradientPaint(0, (float) by, Theme.mix(accent, Color.WHITE, 0.35), 0,
                    (float) (by + BADGE), accent));
            g2.fill(badge);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.6f));
            g2.draw(badge);
            double cx = bx + BADGE / 2;
            double cy = by + BADGE / 2;
            switch (part.badge()) {
                case 0 -> {
                    // A die showing three.
                    RoundRectangle2D die = new RoundRectangle2D.Double(cx - 9, cy - 9, 18, 18, 6, 6);
                    g2.setColor(Color.WHITE);
                    g2.fill(die);
                    g2.setColor(ink);
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(die);
                    for (double[] pip : new double[][]{{-4.2, -4.2}, {4.2, 4.2}, {0, 0}}) {
                        g2.fill(new Ellipse2D.Double(cx + pip[0] - 1.8, cy + pip[1] - 1.8, 3.6, 3.6));
                    }
                }
                case 1 -> {
                    // A door.
                    java.awt.geom.Path2D door = new java.awt.geom.Path2D.Double();
                    door.moveTo(cx - 7, cy + 9);
                    door.lineTo(cx - 7, cy - 4);
                    door.curveTo(cx - 7, cy - 12, cx + 7, cy - 12, cx + 7, cy - 4);
                    door.lineTo(cx + 7, cy + 9);
                    door.closePath();
                    g2.setColor(Color.WHITE);
                    g2.fill(door);
                    g2.setColor(ink);
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(door);
                    g2.fill(new Ellipse2D.Double(cx + 1.5, cy + 0.5, 3.4, 3.4));
                }
                case 2 -> {
                    // An arrow going round.
                    g2.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.setColor(Color.WHITE);
                    g2.draw(new java.awt.geom.Arc2D.Double(cx - 9, cy - 9, 18, 18, 60, 280, java.awt.geom.Arc2D.OPEN));
                    java.awt.geom.Path2D head = new java.awt.geom.Path2D.Double();
                    head.moveTo(cx + 1, cy - 14);
                    head.lineTo(cx + 8, cy - 8.5);
                    head.lineTo(cx + 0.5, cy - 4.5);
                    head.closePath();
                    g2.fill(head);
                }
                default -> {
                    // A clock.
                    Ellipse2D face = new Ellipse2D.Double(cx - 10, cy - 10, 20, 20);
                    g2.setColor(Color.WHITE);
                    g2.fill(face);
                    g2.setColor(ink);
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(face);
                    g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(new java.awt.geom.Line2D.Double(cx, cy, cx, cy - 6));
                    g2.draw(new java.awt.geom.Line2D.Double(cx, cy, cx + 4.5, cy + 2.5));
                }
            }
        }
    }

    /**
     * Builds the screen. It stays empty until {@link #bind(Game.State, int)} gives it a match to show.
     */
    public GamePanel() {
        // The same animated night background as the menu screens.
        super(new BorderLayout());
        topBarPanel = topBar();
        stage.setOpaque(false);
        viewBarRow = viewBar();
        Theme.Motion.subscribe(rollButton);
        buildForComputer();
        bindKeys();
        board.setOnPieceClicked(piece -> onPieceClicked.accept(piece));
        // The Settings gear of the window sits next to Quit Game, so it hears when that key moves.
        quitButton.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent e) {
                firePropertyChange(KEYS_ROW_MOVED, false, true);
            }

            @Override
            public void componentResized(ComponentEvent e) {
                firePropertyChange(KEYS_ROW_MOVED, false, true);
            }

            @Override
            public void componentShown(ComponentEvent e) {
                firePropertyChange(KEYS_ROW_MOVED, false, true);
            }
        });
    }

    /** The bar along the top of the computer screen. */
    private final JPanel topBarPanel;
    /** The board with the bar under it, on a computer. */
    private final JPanel stage = new JPanel(new BorderLayout());
    /** The bar under the board on a computer, in the middle of its row. */
    private final JPanel viewBarRow;
    /** The white bar under the board on a computer, with the keys of the view and the zoom keys. */
    private JPanel viewBarPanel;
    /** The two zoom keys of the bar under the board. */
    private final List<Keys.BarKey> zoomKeys = new ArrayList<>();

    /**
     * The screen on a computer: the bar along the top, the board with its bar under it, and the side panel beside
     * the board (and the test panel on the other side in a test game).
     */
    private void buildForComputer() {
        eventLog.setPreferredSize(new Dimension(SIDE_MIN_WIDTH - 22, 150));
        eventLog.setMinimumSize(new Dimension(SIDE_MIN_WIDTH - 22, 40));
        rollButton.setVisible(true);
        testBanner.setOpaque(true);
        testBanner.setFont(Theme.Fonts.BOLD);
        removeAll();
        testBanner.setPreferredSize(null);
        connectionBanner.setPreferredSize(null);
        board.setPreferredSize(new Dimension(680, 680));
        playerCard.setVisible(true);
        topBarPanel.add(testBanner, BorderLayout.NORTH);
        topBarPanel.add(connectionBanner, BorderLayout.SOUTH);
        add(topBarPanel, BorderLayout.NORTH);
        fillViewBar();
        stage.removeAll();
        stage.add(board, BorderLayout.CENTER);
        stage.add(viewBarRow, BorderLayout.SOUTH);
        add(stage, BorderLayout.CENTER);
        // The side panel is on the right of the board, or on the left in Hebrew and Arabic (see placeColumns).
        sidePanel = sideContent();
        JScrollPane sideScroll = new JScrollPane(sidePanel, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sideScroll.setBorder(BorderFactory.createEmptyBorder());
        sideScroll.setOpaque(false);
        sideScroll.getViewport().setOpaque(false);
        sideScroll.getVerticalScrollBar().setUnitIncrement(32);
        sideColumn = sideScroll;
        add(sideColumn, BorderLayout.EAST);
        placeColumns();
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    /**
     * @return the bar along the top: the level and its facts, the game number, the round and the game time where
     *         reading starts, Rules and Quit Game at the other end, and above them the red line of a test game
     */
    private JPanel topBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(10, 14, 0, 18));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        right.setOpaque(false);
        rulesButton.setFocusable(false);
        rulesButton.setToolTipText(Assets.Texts.get("game.rulesTip"));
        quitButton.setFocusable(false);
        quitButton.setToolTipText(Assets.Texts.get("game.quitTip"));
        right.add(rulesButton);
        right.add(quitButton);
        // Room for the Settings gear, which sits in this row right after Quit Game.
        right.add(Box.createHorizontalStrut(Widgets.CORNER_ROOM - 30));
        JPanel line = new JPanel(new TopBarLayout());
        line.setOpaque(false);
        line.add(levelBadge);
        // The score strip, or in an elimination match the card of who goes out next, shares the middle of the bar.
        JPanel middle = new JPanel(new GridBagLayout());
        middle.setOpaque(false);
        GridBagConstraints whole = new GridBagConstraints();
        whole.fill = GridBagConstraints.HORIZONTAL;
        whole.weightx = 1;
        middle.add(scoreStrip, whole);
        middle.add(nextOut, whole);
        nextOut.setVisible(false);
        line.add(middle);
        line.add(right);
        top.add(line, BorderLayout.CENTER);
        testBanner.setOpaque(true);
        testBanner.setBackground(Theme.error());
        testBanner.setForeground(Color.WHITE);
        testBanner.setFont(Theme.Fonts.BOLD);
        testBanner.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        testBanner.setVisible(false);
        connectionBanner.setOpaque(true);
        connectionBanner.setBackground(Theme.error());
        connectionBanner.setForeground(Color.WHITE);
        connectionBanner.setFont(Theme.Fonts.BOLD);
        connectionBanner.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        connectionBanner.setVisible(false);
        return top;
    }

    /**
     * The side panel takes only the width the board does not need, between its narrowest and widest. In a window
     * too low for all of it (a small screen or display scaling), it scrolls instead of cutting off its bottom.
     */
    private final class SidePanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(sideWidth(), contentHeight());
        }

        /**
         * @return the height all parts of the side panel need
         */
        int contentHeight() {
            return getLayout().preferredLayoutSize(this).height;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 32;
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
            return getParent() instanceof JViewport viewport && viewport.getHeight() >= contentHeight();
        }
    }

    /**
     * @return the side panel with everything of the turn: the current player, the dice and the Roll button, the roll
     *         in words, what to do now, the game actions and the turn order
     */
    private JPanel sideContent() {
        JPanel side = new SidePanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setOpaque(false);
        side.setBorder(BorderFactory.createEmptyBorder(12, 4, 16, 18));

        rollButton.setPreferredSize(new Dimension(SIDE_MIN_WIDTH - 22, 58));
        rollButton.setMaximumSize(new Dimension(SIDE_WIDTH - 22, 58));
        rollButton.setFont(Theme.Fonts.baseFont(19, true));
        rollButton.setFocusable(false);
        rollButton.setToolTipText(Assets.Texts.get("game.rollTip"));
        playersList.setLayout(new BoxLayout(playersList, BoxLayout.Y_AXIS));
        playersList.setOpaque(false);

        // The dice in the middle and the Roll button under them, the full width of the side panel, so neither is cut
        // off on any level or in any language.
        JPanel diceRow = new JPanel(new BorderLayout(0, 4));
        diceRow.setOpaque(false);
        diceRow.add(dice, BorderLayout.CENTER);
        diceRow.add(rollButton, BorderLayout.SOUTH);
        diceRow.setMaximumSize(new Dimension(SIDE_WIDTH - 22, DiceView.HEIGHT + 62));
        diceRow.setMinimumSize(new Dimension(SIDE_MIN_WIDTH - 22, DiceView.HEIGHT + 62));

        addToSidePanel(side, playerCard);
        addToSidePanel(side, Box.createVerticalStrut(4));
        addToSidePanel(side, diceRow);
        addToSidePanel(side, Box.createVerticalStrut(4));
        addToSidePanel(side, formula);
        addToSidePanel(side, rollLabel);
        addToSidePanel(side, Box.createVerticalStrut(6));
        addToSidePanel(side, promptLabel);
        addToSidePanel(side, Box.createVerticalStrut(8));
        addToSidePanel(side, eventLog);
        addToSidePanel(side, Box.createVerticalStrut(8));
        teamsCard.setVisible(false);
        teamsCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        addToSidePanel(side, teamsCard);
        addToSidePanel(side, Box.createVerticalStrut(10));
        JLabel heading = createLabel(Theme.Fonts.SMALL, Theme.textMuted());
        heading.setText(Assets.Texts.get("game.turnOrder"));
        heading.setIcon(Theme.iconOf("icon_players", 20));
        heading.setToolTipText(Assets.Texts.get("game.scoreTip"));
        addToSidePanel(side, heading);
        addToSidePanel(side, Box.createVerticalStrut(4));
        addToSidePanel(side, playersList);
        // The music bar under the turn order, with a little more space above it (F12).
        addToSidePanel(side, Box.createVerticalStrut(34));
        addToSidePanel(side, musicBar);
        side.add(Box.createVerticalGlue());
        return side;
    }

    /** {@code true} while the match on this screen is the tutorial, which has no test banner. */
    private boolean tutorial;
    /** {@code true} once the tutorial showed whose turn it is. */
    private boolean tutorialTurnShown;

    /**
     * @param on {@code true} while the match on this screen is the tutorial: its game is never saved, but it is not
     *           the admin's test mode, so the test banner stays hidden
     */
    public void setTutorial(boolean on) {
        tutorial = on;
        tutorialTurnShown = false;
        if (game != null) {
            testBanner.setVisible(game.isTestGame() && !on);
        }
    }

    /**
     * @return the board of this screen
     */
    public BoardPanel boardPanel() {
        return board;
    }

    /**
     * @return the dice and the Roll Dice key, in this screen's coordinates (for the tutorial's spotlight)
     */
    public Rectangle spotOfDice() {
        Rectangle dicePlace = SwingUtilities.convertRectangle(dice.getParent(), dice.getBounds(), this);
        Rectangle rollPlace = SwingUtilities.convertRectangle(rollButton.getParent(), rollButton.getBounds(), this);
        return dicePlace.union(rollPlace);
    }

    /**
     * @return the card of the player on turn, with the turn timer, in this screen's coordinates
     */
    public Rectangle spotOfPlayerCard() {
        return SwingUtilities.convertRectangle(playerCard.getParent(), playerCard.getBounds(), this);
    }

    /**
     * @param inBoard an area of the board panel
     * @return the same area in this screen's coordinates
     */
    public Rectangle spotOnBoard(Rectangle inBoard) {
        return SwingUtilities.convertRectangle(board, inBoard, this);
    }

    /**
     * @param listener receives the keys of the music bar
     */
    public void setMusicListener(MusicBar.Listener listener) {
        musicBar.setListener(listener);
    }

    /**
     * Connects the keyboard: Space or Enter rolls, Escape quits, F1 opens the rules, and the numbers 1 to 4 choose a
     * panther.
     */
    private void bindKeys() {
        Runnable roll = () -> {
            if (rollButton.isEnabled()) {
                rollButton.doClick();
            }
        };
        bindKey("SPACE", "roll", roll);
        bindKey("ENTER", "rollEnter", roll);
        bindKey("ESCAPE", "quit", quitButton::doClick);
        bindKey("F1", "rules", rulesButton::doClick);
        bindKey("F3", "readPositions", () -> {
            if (narrator != null) {
                narrator.readPositions();
            }
        });
        bindKey("F4", "readAgain", Speech::repeat);
        for (int n = 1; n <= 9; n++) {
            int number = n;
            Runnable choose = () -> choosePiece(number);
            bindKey(String.valueOf(n), "piece" + n, choose);
            bindKey("NUMPAD" + n, "numpad" + n, choose);
        }
    }

    /**
     * Switches the comic effects on or off, as chosen in Settings (or last time).
     *
     * @param effects comic effects on
     */
    public void applyAppearance(boolean effects) {
        board.setEffectsOn(effects);
        momentsOn = effects;
    }

    /**
     * Shows a big moment over the whole game screen for about a second and a half, if the comic effects are on.
     *
     * @param kind   which moment
     * @param title  its big comic words
     * @param line   the sentence under them
     * @param player the player it belongs to
     */
    void showMoment(Moments.Kind kind, String title, String line, Player player) {
        if (!momentsOn) {
            return;
        }
        moment = new Moments.Moment(kind, title, line, Theme.colorOf(player.color()), System.nanoTime());
        momentTimer.start();
        repaint();
    }

    /**
     * @return the big moment that is on the screen now, or {@code null}
     */
    Moments.Moment moment() {
        return moment;
    }

    /**
     * The big moment is drawn over everything else of the game screen.
     */
    @Override
    public void paint(Graphics g) {
        super.paint(g);
        if (moment != null) {
            Moments.paint((Graphics2D) g, moment, System.nanoTime(), getWidth(), getHeight());
        }
        if (intro != null) {
            Intro.paint((Graphics2D) g, intro, System.nanoTime(), getWidth(), getHeight());
        }
    }

    /**
     * @return the bar under the board, as in the agreed picture of the 3D board: one white bar with an ink line,
     *         standing on its ink shadow, with the keys of the view (2D, 3D), then Follow turn with its
     *         switch, then the zoom keys
     */
    private JPanel viewBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double w = getWidth() - 3;
                double h = getHeight() - 5 - 3;
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3f));
                RoundRectangle2D shadow = new RoundRectangle2D.Double(1.5, 1.5 + 5, w, h, h, h);
                g2.fill(shadow);
                g2.draw(shadow);
                RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
                g2.setColor(Keys.dark() ? Theme.surface() : new Color(255, 255, 255, 230));
                g2.fill(face);
                g2.setColor(Theme.Comic.inkColor());
                g2.draw(face);
                g2.dispose();
            }
        };
        bar.setOpaque(false);
        viewBarPanel = bar;
        // 8 above and under the keys and 14 beside them, inside the 3 px line; the shadow is 5 under it. The flow
        // layout already leaves 10 at each end.
        bar.setBorder(BorderFactory.createEmptyBorder(3 + 8, 3 + 4, 3 + 8 + 5, 3 + 4));
        ButtonGroup group = new ButtonGroup();
        for (BoardPanel.ViewMode mode : BoardPanel.ViewMode.values()) {
            Keys.BarKey key = new Keys.BarKey(Assets.Texts.get("game.view." + mode.name()), 20f, 18, 6);
            key.setToolTipText(Assets.Texts.get("game.viewTip"));
            key.setFocusable(false);
            key.setSelected(mode == BoardPanel.ViewMode.FLAT);
            group.add(key);
            viewKeys.put(mode, key);
            key.addActionListener(e -> {
                board.setViewMode(mode);
                onBoardView.accept(mode);
            });
        }
        for (boolean nearer : new boolean[]{false, true}) {
            Keys.BarKey key = new Keys.BarKey(nearer ? "+" : "-", 22f, 14, 4);
            key.setFocusable(false);
            key.setModel(new DefaultButtonModel());
            key.getAccessibleContext().setAccessibleName(Assets.Texts.get(nearer ? "game.zoomIn" : "game.zoomOut"));
            key.setToolTipText(Assets.Texts.get(nearer ? "game.zoomIn" : "game.zoomOut"));
            key.addActionListener(e -> board.zoom(nearer));
            zoomKeys.add(key);
        }
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        row.setOpaque(false);
        row.add(bar);
        return row;
    }

    /**
     * Puts the keys into the bar under the board of the computer screen, in their order: the keys of the view, a
     * line, and the zoom keys.
     */
    private void fillViewBar() {
        viewBarPanel.removeAll();
        viewKeys.values().forEach(viewBarPanel::add);
        viewBarPanel.add(barLine());
        zoomKeys.forEach(viewBarPanel::add);
    }

    /**
     * @return the upright ink line between the parts of the bar under the board: 3 wide and 34 high
     */
    private static JComponent barLine() {
        JComponent line = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(0, (getHeight() - 34) / 2.0, 3, 34, 2, 2));
                g2.dispose();
            }
        };
        line.setPreferredSize(new Dimension(3, 34));
        return line;
    }

    /**
     * Shows the board in a view and presses that view's key, without telling the listener.
     *
     * @param mode how the board is looked at
     */
    public void setBoardView(BoardPanel.ViewMode mode) {
        BoardPanel.ViewMode shown = mode == null ? BoardPanel.ViewMode.FLAT : mode;
        viewKeys.get(shown).setSelected(true);
        board.setViewMode(shown);
    }

    /**
     * @param handler called with the view after the user chose one with the keys under the board
     */
    public void setOnBoardView(java.util.function.Consumer<BoardPanel.ViewMode> handler) {
        onBoardView = handler;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        setOnRoll(listener::rollRequested);
        setOnPieceClicked(listener::pieceClicked);
        setOnNoticeClosed(listener::noticeClosed);
        setOnRules(listener::rulesRequested);
        setOnQuit(listener::quitRequested);
    }

    /**
     * @param handler called when Quit Game or Esc is pressed
     */
    private void setOnQuit(Runnable handler) {
        quitButton.addActionListener(e -> handler.run());
    }

    /**
     * Keys 1–4: plays the current player's panther with that number, if it may move now. When an opponent panther must be
     * chosen, the keys 1–9 choose it by the number shown above it.
     */
    private void choosePiece(int number) {
        if (game == null || isBusy()) {
            return;
        }
        for (Piece piece : selectable) {
            if (BoardPanel.keyOf(piece, selectable, game.currentPlayer()) == number) {
                onPieceClicked.accept(piece);
                return;
            }
        }
    }

    /**
     * Shows a match and starts observing it.
     *
     * @param game   the match
     * @param gameId the ID the match will have in the game history (shown as "GAME #n")
     */
    public void bind(Game.State game, int gameId) {
        unbind();
        this.game = game;
        // A match at one computer, until setOnline says otherwise.
        localTurn = null;
        scoreStrip.setRoom(null);
        connectionBanner.setVisible(false);
        placeColumns();
        testBanner.setVisible(game.isTestGame() && !tutorial);
        scoreStrip.setGameId(Assets.Texts.get("game.id",
                GameHistory.label(gameId, GameHistory.Mode.of(game) != GameHistory.Mode.CLASSIC)));
        board.setGame(game);
        game.addListener(this);
        narrator = new GameNarrator(game, () -> localTurn == null || localTurn.getAsBoolean());
        game.addListener(narrator);
        narrator.begin();
        eventLog.clear();
        dice.showStatic(game.lastRoll().orElse(null), diceCaption(), colorOfCurrent());
        String title = Assets.Texts.get("hud.title", Assets.Texts.level(game.level())).toUpperCase(Locale.ROOT);
        String dice = game.level().multiplierDieName().isEmpty() ? Assets.Texts.get("hud.stepDie")
                : Assets.Texts.get("hud.stepAnd", game.level().multiplierDieName());
        levelBadge.show(game.level(), title, Assets.Texts.get("hud.squares", game.board().sharedTrack().size()), dice);
        playerRows.clear();
        playersList.removeAll();
        for (Player player : game.players()) {
            RankingRow row = new RankingRow(player);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.setMinimumSize(row.getPreferredSize());
            playerRows.add(row);
            playersList.add(row);
        }
        Assets.Texts.applyOrientation(playersList);
        playersList.revalidate();
        // Two teams show their cards; an elimination match shows who goes out next in place of the score strip.
        bloodDrawn = game.players().stream().anyMatch(p -> game.stats().captures(p) > 0);
        teamsCard.show(game);
        teamsCard.setVisible(game.mode() == Game.Mode.TEAMS);
        boolean elimination = game.mode() == Game.Mode.ELIMINATION;
        scoreStrip.setVisible(!elimination);
        nextOut.setVisible(elimination);
        nextOut.show(game);
        rollLabel.setText(" ");
        formula.show(null, "", colorOfCurrent());
        // A match that continues on a rebuilt screen (new theme) says whose turn it is, not who was picked to start.
        setPrompt(game.lastRoll().isEmpty() ? Assets.Texts.firstPlayer(game.currentPlayer())
                : Assets.Texts.turnStarted(game.currentPlayer(), false, game.nextRollIsBonus()));
        clockTimer.start();
        refreshControls();
        if (game.round() == 1 && game.lastRoll().isEmpty()) {
            Player first = game.currentPlayer();
            // LET'S GO! comes once the opening of the match is over, so it is not hidden under it.
            SwingUtilities.invokeLater(() -> runWhenIdle(() -> board.comicBurst(Assets.Texts.get("board.burst.go"),
                    Assets.Texts.get("board.burst.starts", first.name()), Theme.neonOf(first.color()))));
        }
    }

    /**
     * Stops observing the current match.
     */
    public void unbind() {
        clockTimer.stop();
        computerPlaying = false;
        opponentPlaying = false;
        idleTasks.clear();
        pendingPrompt = null;
        if (game != null) {
            game.removeListener(this);
            game.removeListener(narrator);
        }
        narrator = null;
        game = null;
        board.setGame(null);
    }

    /**
     * @param handler called when Roll Dice is pressed
     */
    private void setOnRoll(Runnable handler) {
        rollButton.addActionListener(e -> handler.run());
    }

    /**
     * @param handler called when Rules or F1 is pressed; it should pause the timer and call {@link #showRules()}
     */
    private void setOnRules(Runnable handler) {
        rulesButton.addActionListener(e -> handler.run());
    }

    /**
     * Opens the Rules window (FR-07) and returns once the player has closed it.
     */
    public void showRules() {
        // Only the rules of this match's level: no question or surprise squares on Easy.
        Popups.Rules.show(this, game == null ? null : game.level());
    }

    /**
     * @param handler called when a highlighted piece is clicked
     */
    private void setOnPieceClicked(Consumer<Piece> handler) {
        this.onPieceClicked = handler;
    }

    /** The name of the change sent when the row of Rules and Quit Game moves, so the gear can follow it. */
    public static final String KEYS_ROW_MOVED = "keysRowMoved";

    /**
     * @return where the Quit Game key is on this screen, or {@code null} while it is not shown; the Settings gear sits
     *         next to it in the same row
     */
    public Rectangle keysRow() {
        if (!quitButton.isShowing()) {
            return null;
        }
        return SwingUtilities.convertRectangle(quitButton.getParent(), quitButton.getBounds(), this);
    }

    /**
     * @return {@code true} while dice or a piece are animating
     */
    public boolean isBusy() {
        return board.isAnimating() || dice.isAnimating() || intro != null;
    }

    /** The opening of a new match on the screen now, or {@code null}. */
    private Intro.Show intro;
    /** Redraws the opening and takes it away when it is over. */
    private final Timer introTimer = new Timer(16, e -> {
        if (intro == null || intro.isOver(System.nanoTime())) {
            endIntro();
        }
        repaint();
    });
    /** Skips the opening on a click or a key. */
    private final java.awt.event.AWTEventListener introSkip = event -> {
        // On letting go, so the same click or key does not also press a key of the game under the opening.
        if (event.getID() == java.awt.event.MouseEvent.MOUSE_RELEASED
                || event.getID() == java.awt.event.KeyEvent.KEY_RELEASED) {
            SwingUtilities.invokeLater(this::endIntro);
        }
    };

    /**
     * Plays the opening of a new match: the four claw scratches, then a card for every player. The match waits
     * until it is over; a click or a key skips it.
     */
    public void playIntro() {
        if (game == null) {
            return;
        }
        intro = new Intro.Show(game.players(), System.nanoTime());
        Toolkit.getDefaultToolkit().addAWTEventListener(introSkip,
                java.awt.AWTEvent.MOUSE_EVENT_MASK | java.awt.AWTEvent.KEY_EVENT_MASK);
        introTimer.start();
        repaint();
    }

    private void endIntro() {
        if (intro == null) {
            introTimer.stop();
            return;
        }
        intro = null;
        introTimer.stop();
        Toolkit.getDefaultToolkit().removeAWTEventListener(introSkip);
        repaint();
        runIdleTasks();
    }

    /**
     * Runs a task now, or once the current dice/move animation has finished.
     *
     * @param task task to run on the event thread
     */
    public void runWhenIdle(Runnable task) {
        if (isBusy()) {
            idleTasks.add(task);
        } else {
            task.run();
        }
    }

    /**
     * Updates the turn countdown in the player card; it is shown for the whole turn (FR-30).
     *
     * @param timer the turn timer
     */
    public void showTurnTimer(Game.TurnTimer timer) {
        boolean running = timerEnabled && game != null && !game.isOver();
        playerCard.setTimer(timer, running, computerPlaying);
        // A tick for each of the last 10 seconds.
        int seconds = timer.remainingSeconds();
        if (running && !computerPlaying && timer.isUrgent() && seconds > 0 && seconds != lastTickSecond) {
            Assets.Sound.play(Assets.Sound.Effect.TICK);
        }
        lastTickSecond = seconds;
    }

    /**
     * Removes the message in the middle of the board (e.g. when the game is ended early).
     */
    public void hideNotice() {
        board.hideBanner();
    }

    /**
     * @param handler called when the players click a notice away, so the game can continue at once
     */
    private void setOnNoticeClosed(Runnable handler) {
        this.onNoticeClosed = handler;
    }

    /**
     * Marks whether the computer plays for the current player (TD-15). Roll Dice then becomes "Play Myself", which
     * gives the control back to the player.
     *
     * @param playing {@code true} while the computer plays
     */
    public void setComputerPlaying(boolean playing) {
        setComputerPlaying(playing, false);
    }

    /**
     * Marks whether the computer plays now, and whether it plays as a computer opponent of its own. For an opponent the
     * Roll Dice button only says that it is the computer's turn, and no panther can be clicked.
     *
     * @param playing  {@code true} while the computer plays
     * @param opponent {@code true} if the player who must act is a computer opponent
     */
    public void setComputerPlaying(boolean playing, boolean opponent) {
        this.computerPlaying = playing;
        this.opponentPlaying = playing && opponent;
        refreshControls();
    }

    /**
     * Tells everyone that the player took back control from the computer.
     *
     * @param player the player who is back
     */
    public void showBackInControl(Player player) {
        setPrompt(Assets.Texts.turnStarted(player, false, false));
    }

    /**
     * @param enabled {@code false} if the turn timer is switched off in Settings (no countdown is shown)
     */
    public void setTimerEnabled(boolean enabled) {
        this.timerEnabled = enabled;
    }

    /**
     * Tells the players that the computer plays this turn for the absent player (TD-15).
     *
     * @param player the player whose time ran out
     */
    public void showAutoPlay(Player player) {
        Assets.Sound.play(Assets.Sound.Effect.NOTICE);
        setPrompt(Assets.Texts.autoPlay(player));
        Speech.say(() -> Assets.Texts.autoPlay(player));
        showBanner(Assets.Texts.get("banner.beep"), Assets.Texts.get("banner.computer.title", player.name()) + ". "
                    + Assets.Texts.get("banner.computer.text", player.name()),
                    player, GamePanel.NOTICE_DISPLAY_MILLIS, null, "feature_game_bot");
    }

    /**
     * Shows a question window and waits until it is answered and closed (FR-42–44).
     *
     * @param player     the player who answers
     * @param question   the question
     * @param autoChoice the computer's answer for an absent player, or -1
     * @param listener   gets the chosen answer and is told when the window has closed
     */
    public void showQuestion(Player player, Question question, int autoChoice, Popups.Question.Listener listener) {
        Popups.Question.show(this, player, question, autoChoice, listener);
    }

    /**
     * Shows a surprise window and waits until OK (FR-47).
     *
     * @param event    the drawn event
     * @param auto     {@code true} if the computer plays for an absent player
     * @param listener is told when the window has closed
     */
    public void showSurprise(Game.SurpriseEvent event, boolean auto, Popups.Surprise.Listener listener) {
        Popups.Surprise.show(this, event, auto, listener);
    }

    // ------------------------------------------------------------------ an online match

    /**
     * Marks the match on screen as an online match: the room code is shown in the top bar, and the Roll Dice button
     * and the panthers can only be used while the player who must act plays at this computer.
     *
     * @param roomCode    the code of the room
     * @param localTurn   says whether the player who must act now plays at this computer
     * @param waitingText gives the text of the Roll Dice button while another player must act
     */
    public void setOnline(String roomCode, java.util.function.BooleanSupplier localTurn,
                          java.util.function.Supplier<String> waitingText) {
        this.localTurn = localTurn;
        this.waitingText = waitingText;
        scoreStrip.setRoom(Assets.Texts.get("online.roomPill", roomCode));
        refreshControls();
    }

    /**
     * Something changed in the room (a player left or came back): the controls are brought up to date.
     */
    public void onlineChanged() {
        refreshControls();
    }

    /**
     * Shows or hides the red bar that says the connection to the room is lost.
     *
     * @param lost {@code true} while the room server cannot be reached
     */
    public void setConnectionLost(boolean lost) {
        if (connectionBanner.isVisible() != lost) {
            connectionBanner.setVisible(lost);
            revalidate();
            repaint();
        }
    }

    /**
     * Tells everyone at this computer what happened to a player of an online match (left, lost the connection, is
     * back): a short message in the middle of the board and a line in the event log.
     *
     * @param player   the player it is about
     * @param title    the headline
     * @param text     the message
     * @param computer {@code true} if the computer plays for that player from now on
     */
    public void showPresence(Player player, String title, String text, boolean computer) {
        if (game == null) {
            return;
        }
        Assets.Sound.play(Assets.Sound.Effect.NOTICE);
        eventLog.addEntry("ONLINE", Theme.neonOf(player.color()), title + ". " + text);
        runWhenIdle(() -> showBanner(title, text, player, GamePanel.NOTICE_DISPLAY_MILLIS, null,
                computer ? "feature_game_bot" : null));
        refreshControls();
    }

    /**
     * Shows a question window of an online match; it is driven by the room (see {@link Popups.Remote}).
     *
     * @param player   the player who answers
     * @param question the question
     * @param listener is told when the window has closed
     * @param remote   passes the presses to the room and changes the window when the room says so
     */
    public void showQuestion(Player player, Question question, Popups.Question.Listener listener,
                             Popups.Remote remote) {
        Popups.Question.show(this, player, question, listener, remote);
    }

    /**
     * Shows a surprise window of an online match; it is driven by the room (see {@link Popups.Remote}).
     *
     * @param event    the drawn event
     * @param listener is told when the window has closed
     * @param remote   passes the press on OK to the room and closes the window when the room says so
     */
    public void showSurprise(Game.SurpriseEvent event, Popups.Surprise.Listener listener, Popups.Remote remote) {
        Popups.Surprise.show(this, event, listener, remote);
    }

    /**
     * Shows the inactivity warning after 30 idle seconds (FR-30).
     *
     * @param player the player who must act
     */
    public void showTimeWarning(Player player) {
        Assets.Sound.play(Assets.Sound.Effect.WARNING);
        setPrompt(Assets.Texts.timeWarning(player));
        Speech.say(() -> Assets.Texts.timeWarning(player));
    }

    // ------------------------------------------------------------------ model events

    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        rollLabel.setText(" ");
        formula.show(null, "", colorOfCurrent());
        Assets.Sound.play(Assets.Sound.Effect.DICE);
        setPrompt(Assets.Texts.rolling());
        dice.animateRoll(roll, diceCaption(), Theme.neonOf(player.color()),
                () -> diceSettled(roll));
        refreshControls();
    }

    /**
     * Called when the dice stop tumbling: shows the result and what to do next, then runs the tasks that were waiting
     * for the animation.
     */
    private void diceSettled(Dice.Roll roll) {
        if (game == null) {
            return;
        }
        // Medium and Hard: the calculation as a big, spaced-out formula; Easy: one short line.
        formula.show(roll, diceCaption(), Theme.neonOf(game.currentPlayer().color()));
        rollLabel.setText(roll.hasMultiplier() ? " " : Assets.Texts.roll(roll, diceCaption()));
        // A comic pop says what was rolled: "RAMI GOT 4!"; on Medium and Hard the caption shows the calculation. When
        // the roll ends the turn (no move, third six), the notice's pop says it instead.
        Player roller = game.currentPlayer();
        if (game.notice().isEmpty()) {
            String caption = roll.hasMultiplier() ? Assets.Texts.get("pop.gotSteps", roll.step(), roll.multiplier(),
                    roll.trackSteps()) : roll.isSix() ? Assets.Texts.get("pop.sixCaption") : null;
            board.comicBurst(Assets.Texts.get("pop.got", roller.name(), roll.step()), caption, roller);
        }
        if (pendingPrompt != null) {
            setPrompt(pendingPrompt);
            pendingPrompt = null;
        } else if (game.phase() == Game.Phase.AWAITING_MOVE) {
            setPrompt(roller.isComputer() && game.legalMoves().size() > 1
                    ? Assets.Texts.get("game.computerMoves", roller.name()) : Assets.Texts.choices(game.legalMoves()));
        }
        refreshControls();
        runIdleTasks();
    }

    @Override
    public void pieceMoved(Move.Result result) {
        String tag = !result.captured().isEmpty() ? "EAT" : result.pieceFinished() ? "HOME" : "MOVE";
        Move.Kind moved = result.move().kind();
        boolean answerMove = moved == Move.Kind.QUESTION_FORWARD || moved == Move.Kind.QUESTION_BACK;
        // The answer already has its line in the log ("Right answer, Rami! …"); its move gets one only when it
        // captured or brought the panther home.
        if (!answerMove || !result.captured().isEmpty() || result.pieceFinished()) {
            eventLog.addEntry(tag, Theme.neonOf(result.move().piece().owner().color()),
                    Assets.Texts.move(result, game.ranking()));
        }
        Move.Kind kind = result.move().kind();
        if (kind == Move.Kind.RELEASE) {
            Assets.Sound.play(Assets.Sound.Effect.RELEASE);
        } else if (kind == Move.Kind.TO_CASTLE) {
            Assets.Sound.play(Assets.Sound.Effect.CAPTURE);
        } else if (result.move().changesPosition()) {
            Assets.Sound.play(Assets.Sound.Effect.MOVE);
        }
        board.animateMove(result.move(), result.captured(), () -> {
            // Sounds of the landing: a capture, a panther home.
            if (!result.captured().isEmpty()) {
                Assets.Sound.play(Assets.Sound.Effect.CAPTURE);
            }
            if (result.pieceFinished()) {
                Assets.Sound.play(Assets.Sound.Effect.HOME);
            }
            showMoveMoment(result);
            animationFinished();
        });
        refreshControls();
    }

    /**
     * The big moment of a move, if it has one: the first panther eaten in the match is FIRST BLOOD!, every later one
     * EATEN! with the round panther of the player who lost it, and a panther that reaches its home is PANTHER HOME!.
     *
     * @param result the move that was just shown on the board
     */
    private void showMoveMoment(Move.Result result) {
        Player mover = result.move().piece().owner();
        if (!result.captured().isEmpty()) {
            Player victim = result.captured().get(0).owner();
            if (!bloodDrawn) {
                bloodDrawn = true;
                afterBoardEffect(() -> showMoment(Moments.Kind.FIRST_BLOOD, Assets.Texts.get("moment.firstBlood"),
                        Assets.Texts.get("moment.firstBloodLine", mover.name()), mover));
            } else {
                afterBoardEffect(() -> showMoment(Moments.Kind.EATEN, Assets.Texts.get("moment.eaten"),
                        Assets.Texts.get("moment.eatenLine", mover.name(), victim.name()), victim));
            }
        } else if (result.pieceFinished()) {
            afterBoardEffect(() -> showMoment(Moments.Kind.HOME, Assets.Texts.get("moment.home"),
                    Assets.Texts.get("moment.homeLine", mover.name()), mover));
        }
    }

    /** How long the comic word on the board (POW!, CHOMP!…) is seen before the big moment comes over the screen. */
    static final int BOARD_EFFECT_MILLIS = 800;

    /**
     * Runs a big moment once the comic word of the board had its time, so POW! comes first and the big moment after
     * it.
     *
     * @param moment shows the big moment
     */
    private void afterBoardEffect(Runnable moment) {
        Timer wait = new Timer(BOARD_EFFECT_MILLIS, e -> moment.run());
        wait.setRepeats(false);
        wait.start();
    }

    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        if (notice.kind() == Game.TurnNotice.Kind.THIRD_SIX) {
            afterBoardEffect(() -> showMoment(Moments.Kind.THREE_SIXES, Assets.Texts.get("moment.threeSixes"),
                    Assets.Texts.get("moment.threeSixesLine", notice.player().name()), notice.player()));
        }
        String text = Assets.Texts.notice(notice);
        // The prompt changes when the next turn starts; the event log keeps the explanation readable (FR-29).
        eventLog.addEntry(Assets.Texts.noticeTag(notice), Theme.neonOf(notice.player().color()),
                Assets.Texts.noticeLog(notice, game.lastRoll().map(Dice.Roll::step).orElse(0)));
        String word = switch (notice.kind()) {
            case NO_LEGAL_MOVE -> "nope";
            case THIRD_SIX -> "busted";
            case LOST_TURN -> "skip";
        };
        // After a roll, the caption says what was rolled ("RAMI GOT 3!"), so it is not lost under the notice.
        Optional<Dice.Roll> rolled = notice.kind() == Game.TurnNotice.Kind.LOST_TURN ? Optional.empty()
                : game.lastRoll();
        String caption = rolled.map(r -> Assets.Texts.get("pop.got", notice.player().name(), r.step()))
                .orElse(Assets.Texts.get("pop." + word + "Caption", notice.player().name()));
        runWhenIdle(() -> board.comicBurst(Assets.Texts.get("pop." + word), caption, notice.player()));
        if (dice.isAnimating()) {
            pendingPrompt = text;
        } else {
            setPrompt(text);
        }
        // A pop-up in the middle of the board says why the turn ends; a click closes it and the game goes on.
        runWhenIdle(() -> Assets.Sound.play(Assets.Sound.Effect.NOTICE));
        runWhenIdle(() -> showBanner(Assets.Texts.noticeTitle(notice),
                Assets.Texts.noticeBody(notice), notice.player(),
                GamePanel.NOTICE_DISPLAY_MILLIS, () -> onNoticeClosed.run(), switch (notice.kind()) {
                    case NO_LEGAL_MOVE -> "tile_dice";
                    case THIRD_SIX -> "tile_double";
                    case LOST_TURN -> "tile_block";
                }));
        refreshControls();
    }

    @Override
    public void turnStarted(Player player, boolean extraRoll) {
        setPrompt(Assets.Texts.turnStarted(player, extraRoll, game.nextRollIsBonus()));
        // The dice turn back to their resting pose until the next roll.
        runWhenIdle(() -> dice.showIdle(colorOfCurrent()));
        if (extraRoll) {
            // Rolling again is shown in the side panel only; a pop-up would interrupt the game too often.
            refreshControls();
            return;
        }
        if (tutorial && tutorialTurnShown) {
            // In the tutorial whose turn it is pops up only once; the tutorial card says what to do.
            refreshControls();
            return;
        }
        tutorialTurnShown = tutorial;
        // Only a new turn pops up, briefly: whose turn it is (or that the computer plays it).
        runWhenIdle(() -> SwingUtilities.invokeLater(() -> {
            if (game == null || game.currentPlayer() != player) {
                return;
            }
            Assets.Sound.play(Assets.Sound.Effect.TURN);
            String title = computerPlaying && !player.isComputer()
                    ? Assets.Texts.get("banner.computer.title", player.name())
                    : Assets.Texts.get("banner.turn.title", player.name());
            showBanner(title, "", player, GamePanel.TURN_BANNER_MILLIS, null,
                        computerPlaying && !player.isComputer() ? "feature_game_bot" : null);
        }));
        refreshControls();
    }

    @Override
    public void questionAsked(Player player, Question question) {
        setPrompt(Assets.Texts.questionAsked(player, question));
        refreshControls();
    }

    @Override
    public void questionAnswered(Game.Answer answer) {
        Assets.Sound.play(answer.wasCorrect() ? Assets.Sound.Effect.RIGHT : Assets.Sound.Effect.WRONG);
        eventLog.addEntry(answer.wasCorrect() ? "SMART" : "OOPS", answer.wasCorrect() ? Theme.success() : Theme.error(),
                Assets.Texts.answeredForLog(answer));
        int steps = answer.question().steps();
        board.comicBurst(Assets.Texts.get((answer.wasCorrect() ? "pop.right" : "pop.wrong") + (1 + new Random().nextInt(3))),
                Assets.Texts.get(answer.wasCorrect() ? "pop.forward" : "pop.back", steps), answer.player());
        refreshControls();
    }

    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        runWhenIdle(() -> Assets.Sound.play(Assets.Sound.Effect.SURPRISE));
        setPrompt(Assets.Texts.surpriseTitle(event.surprise()) + ": " + Assets.Texts.surprise(event));
        eventLog.addEntry("SURPRISE", Theme.neonPurple(), Assets.Texts.surpriseTitle(event.surprise()) + ": "
                + Assets.Texts.surprise(event));
        runWhenIdle(() -> board.comicBurst(Assets.Texts.get("pop." + event.surprise().name()),
                Assets.Texts.get("pop." + event.surprise().name() + ".caption"), event.player()));
        refreshControls();
    }

    @Override
    public void victimRequested(Game.SurpriseEvent event) {
        setPrompt(Assets.Texts.chooseVictim(event.player()));
        refreshControls();
    }

    @Override
    public void victimRolled(Piece victim, int stepRoll, int steps) {
        setPrompt(Assets.Texts.victimRolled(victim, stepRoll, steps));
        refreshControls();
    }

    /**
     * Shows the admin's test panel in a column next to the board of a test game (on the left, or on the right in Hebrew
     * and Arabic), or removes it. The board becomes smaller to
     * make room for it.
     *
     * @param controls the test panel, or {@code null} to remove it
     */
    public void setTestControls(JComponent controls) {
        testControls = controls instanceof TestPanel panel ? panel : null;
        board.setTestEdits(testControls);
        if (testColumn != null) {
            remove(testColumn);
            testColumn = null;
        }
        if (controls != null) {
            JScrollPane scroll = new JScrollPane(controls, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            // The scroll bar in the look of the game.
            Decor.RibbonScrollBar.on(scroll);
            scroll.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 0));
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            // Fast, smooth wheel scrolling: a big step per notch, and a whole page per click on the track.
            scroll.getVerticalScrollBar().setUnitIncrement(TestPanel.SCROLL_STEP);
            scroll.getVerticalScrollBar().setBlockIncrement(TestPanel.SCROLL_STEP * 6);
            testColumn = scroll;
        }
        placeColumns();
        revalidate();
        repaint();
    }

    /**
     * Puts the side panel and the test panel on their sides of the board in the reading direction of the language: in
     * English and Russian the test panel is on the left and the side panel on the right; in Hebrew and Arabic they swap.
     */
    private void placeColumns() {
        boolean rtl = Assets.Texts.language().isRightToLeft();
        if (sidePanel != null) {
            remove(sideColumn);
            // The wider margin is on the outer edge of the window.
            sidePanel.setBorder(BorderFactory.createEmptyBorder(12, rtl ? 18 : 4, 16, rtl ? 4 : 18));
            add(sideColumn, rtl ? BorderLayout.WEST : BorderLayout.EAST);
        }
        if (testColumn != null) {
            remove(testColumn);
            testColumn.setBorder(BorderFactory.createEmptyBorder(8, rtl ? 0 : 10, 10, rtl ? 10 : 0));
            add(testColumn, rtl ? BorderLayout.EAST : BorderLayout.WEST);
        }
    }

    /**
     * The admin moved a panther of a test game by hand: the board and the side panel are drawn again.
     */
    @Override
    public void testChanged() {
        board.repaint();
        playersList.repaint();
        refreshControls();
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        clockTimer.stop();
        runWhenIdle(() -> {
            Assets.Sound.playMusic(null);
            Assets.Sound.play(Assets.Sound.Effect.WIN);
        });
        updateClock();
        setPrompt(Assets.Texts.gameOver());
        refreshControls();
    }

    /**
     * Called when a piece has finished moving on the board.
     */
    private void animationFinished() {
        refreshControls();
        runIdleTasks();
    }

    /**
     * Runs the queued tasks once nothing is animating any more.
     */
    private void runIdleTasks() {
        if (isBusy()) {
            return;
        }
        List<Runnable> tasks = new ArrayList<>(idleTasks);
        idleTasks.clear();
        tasks.forEach(Runnable::run);
    }

    // ------------------------------------------------------------------ display helpers

    /**
     * Brings every part of the side panel and the board highlights up to date with the model.
     */
    private void refreshControls() {
        if (game == null) {
            return;
        }
        Player current = game.currentPlayer();
        boolean idle = !isBusy();
        // In an online match the controls work only while the player who must act plays at this computer.
        boolean here = game.isOver() || localTurn == null || localTurn.getAsBoolean();
        if (!here) {
            rollButton.setText(waitingText.get());
            rollButton.setEnabled(false);
        } else if (opponentPlaying && !game.isOver()) {
            rollButton.setText(Assets.Texts.get("game.computerButton"));
            rollButton.setEnabled(false);
        } else if (computerPlaying && !game.isOver()) {
            rollButton.setText(Assets.Texts.get("game.takeBack"));
            rollButton.setEnabled(true);
        } else {
            rollButton.setText(Assets.Texts.get("game.roll"));
            rollButton.setEnabled(idle && game.phase() == Game.Phase.AWAITING_ROLL);
        }
        rollButton.setAccent(Theme.neonOf(current.color()));
        Set<Piece> selectable = Set.of();
        if (opponentPlaying) {
            selectable = Set.of();
        } else if (here && idle && game.phase() == Game.Phase.AWAITING_MOVE && game.legalMoves().size() > 1) {
            selectable = game.movablePieces();
        } else if (here && idle && game.phase() == Game.Phase.CHOOSING_VICTIM) {
            selectable = game.victimChoices();
        }
        board.setSelectablePieces(selectable);
        this.selectable = selectable;
        playerCard.setPlayer(current, opponentPlaying && !game.isOver() ? Assets.Texts.get("status.computer")
                : Assets.Texts.statusLine(game, idle));
        playerCard.setStats(game.stats().squaresWalked(current), game.stats().captures(current));
        quitButton.setEnabled(!game.isOver());
        scoreStrip.setRound(Assets.Texts.get("game.round", game.round()));
        updateClock();
        List<Player> ranking = game.ranking();
        for (int i = 0; i < playerRows.size(); i++) {
            Player player = game.players().get(i);
            int place = player.hasFinishedAll() || game.isOver() ? ranking.indexOf(player) + 1 : 0;
            playerRows.get(i).update(player == current && !game.isOver(), place, game.stats().captures(player));
            playerRows.get(i).setOut(game.eliminated().contains(player));
        }
        nextOut.show(game);
    }

    /**
     * A player went out of an elimination match: the grey OUT cut-out with the player's panther says so (the plain
     * banner when the comic effects are off), the action log keeps it, and the turn order marks the player as out.
     */
    @Override
    public void playerEliminated(Player player) {
        Assets.Sound.play(Assets.Sound.Effect.NOTICE);
        String title = Assets.Texts.get("elimination.out", player.name()).toUpperCase(Locale.ROOT);
        String text = Assets.Texts.get("elimination.outText", player.name());
        eventLog.addEntry("OUT", Theme.neonOf(player.color()), title + " " + text);
        Speech.say(() -> title + ". " + text);
        if (momentsOn) {
            // The grey cut-out with the player's panther; without comic effects, the plain banner.
            runWhenIdle(() -> showMoment(Moments.Kind.OUT, title, text, player));
        } else {
            runWhenIdle(() -> showBanner(title, text, player, GamePanel.NOTICE_DISPLAY_MILLIS, null, null));
        }
        refreshControls();
    }

    /**
     * Shows the game time as HH:MM:SS (FR-04).
     */
    private void updateClock() {
        if (game != null) {
            scoreStrip.setTime(Assets.Texts.formatDuration(game.elapsed()));
            nextOut.show(game);
        }
    }

    /**
     * Name of the multiplier die of the last roll: the level's die, or UltraBoost for a surprise extra roll (FR-53).
     */
    private String diceCaption() {
        return game.lastRollWasBonus() || game.nextRollIsBonus()
                ? Dice.ULTRA_BOOST_NAME : game.level().multiplierDieName();
    }

    /**
     * Accent color of the player whose turn it is.
     */
    private java.awt.Color colorOfCurrent() {
        return Theme.neonOf(game.currentPlayer().color());
    }

    /**
     * Shows a message in the middle of the board, spoken by a player's panther.
     *
     * @param title   headline
     * @param text    message
     * @param player  the player it is about
     * @param millis  how long it stays
     * @param onClose run when it closes, or {@code null}
     * @param icon    picture next to it, or {@code null}
     */
    private void showBanner(String title, String text, Player player, int millis, Runnable onClose, String icon) {
        // The player's panther speaks the message; when the computer plays, the game bot speaks instead.
        Color speaker = "feature_game_bot".equals(icon) ? null : Theme.colorOf(player.color());
        board.showBanner(title, text, Theme.neonOf(player.color()), millis, onClose, icon, speaker);
    }

    /**
     * Shows the main instruction text under the Roll button.
     */
    private void setPrompt(String text) {
        promptLabel.setText(text);
    }

    /**
     * Makes a key work anywhere in the window while the game screen is shown.
     */
    private void bindKey(String key, String name, Runnable action) {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isShowing() && game != null) {
                    action.run();
                }
            }
        });
    }

    /**
     * A side-panel label with the given font and color.
     */
    private static JLabel createLabel(Font font, java.awt.Color color) {
        JLabel label = new JLabel(" ");
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    /**
     * @return the width of the side panel: what is left next to the square board and the test panel, at least
     *         {@link #SIDE_MIN_WIDTH} and at most {@link #SIDE_WIDTH}
     */
    private int sideWidth() {
        if (getWidth() == 0) {
            return SIDE_MIN_WIDTH;
        }
        Component top = ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.NORTH);
        int boardSide = getHeight() - (top == null ? 0 : top.getPreferredSize().height) - getInsets().top
                - getInsets().bottom;
        int test = testColumn == null ? 0 : testColumn.getPreferredSize().width;
        int left = getWidth() - getInsets().left - getInsets().right - test - boardSide - 24;
        return Math.max(SIDE_MIN_WIDTH, Math.min(SIDE_WIDTH, left));
    }

    /**
     * Adds a component to the side panel, left-aligned.
     */
    private static void addToSidePanel(JPanel panel, Component component) {
        if (component instanceof JComponent jc) {
            jc.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        panel.add(component);
    }

    /**
     * The last few events of the match (moves, captures, panthers home, questions, surprises, notices), newest on
     * top, each with a colored comic tag such as GO, CHOMP, SMART or OOPS.
     */
    private static final class EventLog extends JComponent {

        private static final int SHOWN = 4;
        /** One event: tag key, tag color, text. */
        private record Entry(String tag, Color color, String text) {
        }

        private final List<Entry> entries = new ArrayList<>();

        /**
         * Creates an empty log.
         */
        EventLog() {
            setOpaque(false);
            setPreferredSize(new Dimension(SIDE_MIN_WIDTH - 22, 150));
            setMaximumSize(new Dimension(SIDE_WIDTH, 150));
            // On a short window the log gives up its height first, so the player card and the dice stay whole.
            setMinimumSize(new Dimension(SIDE_MIN_WIDTH - 22, 40));
        }

        /**
         * @param tag   kind of event (a key of {@code log.*})
         * @param color tag color
         * @param text  what happened
         */
        void addEntry(String tag, Color color, String text) {
            entries.add(0, new Entry(tag, color, text.replace("\n", " ")));
            while (entries.size() > SHOWN) {
                entries.remove(entries.size() - 1);
            }
            repaint();
        }

        /**
         * Removes all entries.
         */
        void clear() {
            entries.clear();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(Theme.Fonts.SMALL);
            g2.setColor(Theme.textMuted());
            FontMetrics small = g2.getFontMetrics();
            String heading = Assets.Texts.get("game.log");
            g2.drawString(heading, (float) Widgets.startX(this, 0, small.stringWidth(heading)), small.getAscent());
            double y = small.getHeight() + 4;
            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                String tag = Assets.Texts.get("log." + e.tag());
                Font tagFont = Theme.Fonts.comicFont(14f, tag);
                FontMetrics tf = g2.getFontMetrics(tagFont);
                double pw = tf.stringWidth(tag) + 12;
                double ph = 17;
                // Only whole entries: an entry that does not fit any more is left out, so nothing is drawn over the
                // turn order below the log.
                int lineCount = Math.min(2, wrap(small, e.text(), getWidth() - pw - 12).size());
                if (y + Math.max(ph, lineCount * small.getHeight()) > getHeight()) {
                    break;
                }
                java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(Widgets.startX(this, 0, pw), y, pw,
                        ph, 6, 6);
                g2.setColor(e.color());
                g2.fill(pill);
                g2.setColor(Color.BLACK);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(pill);
                g2.setFont(tagFont);
                g2.drawString(tag, (float) Widgets.startX(this, 6, tf.stringWidth(tag)),
                        (float) (y + (ph + tf.getAscent() - tf.getDescent()) / 2.0));
                g2.setFont(Theme.Fonts.SMALL);
                g2.setColor(i == 0 ? Theme.text() : Theme.textMuted());
                double tx = pw + 8;
                List<String> lines = wrap(small, e.text(), getWidth() - tx - 4);
                for (int l = 0; l < Math.min(2, lines.size()); l++) {
                    String line = lines.get(l);
                    if (l == 1 && lines.size() > 2) {
                        line += "…";
                    }
                    line = Assets.Texts.directional(line);
                    g2.drawString(line, (float) Widgets.startX(this, tx, small.stringWidth(line)),
                            (float) (y + 13 + l * small.getHeight()));
                }
                y += Math.max(ph, Math.min(2, lines.size()) * small.getHeight()) + 6;
            }
            g2.dispose();
        }

        /**
         * @return the text broken into lines that fit the width
         */
        private static List<String> wrap(FontMetrics fm, String text, double width) {
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(candidate) > width && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(candidate);
                }
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
            }
            return lines;
        }
    }

    /**
     * One line of the turn-order list and scoreboard (FR-05): mini panther, name and color, how many opponents the player
     * has eaten ("CHOMP ×n"), a small home icon with how many of the player's panthers are home ("1/4"), and the final
     * place once the player has finished.
     */
    public static final class RankingRow extends JComponent {

        /** Size of the home icon next to the number of panthers home. */
        private static final int HOME_ICON = 16;

        private final Player player;
        private boolean current;
        private int place;
        private int captures;
        /** {@code true} once the player went out of an elimination match. */
        private boolean out;

        /**
         * @param isOut {@code true} if the player went out of an elimination match; the row is then shown paler with
         *              the word OUT after the name
         */
        public void setOut(boolean isOut) {
            if (out != isOut) {
                out = isOut;
                repaint();
            }
        }

        /**
         * @return {@code true} if the row shows its player as out of an elimination match
         */
        public boolean isOut() {
            return out;
        }

        /**
         * @param player the player shown in this row
         */
        public RankingRow(Player player) {
            this.player = player;
            setOpaque(false);
            setPreferredSize(new Dimension(320, 38));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
            setToolTipText(Assets.Texts.get("game.scoreTip"));
        }

        /**
         * @param current {@code true} if it is this player's turn
         * @param place    final place (1-based), or 0 if not finished
         * @param captures opponents this player has eaten
         */
        public void update(boolean current, int place, int captures) {
            this.current = current;
            this.place = place;
            this.captures = captures;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color color = Theme.neonOf(player.color());
            RoundRectangle2D bg = new RoundRectangle2D.Double(2, 2, getWidth() - 4, getHeight() - 4, 14, 14);
            if (current) {
                g2.setColor(Theme.mix(color, Theme.surface(), 0.16));
                g2.fill(bg);
                Theme.Glow.paintGlowStroke(g2, bg, color, 1.2f, 0.5);
            }
            double cy = getHeight() / 2.0;
            Theme.Panther.paintAvatar(g2, Widgets.startX(this, 7, 30) + 15, cy, 30, Theme.colorOf(player.color()),
                    current ? 0.4 : 0);
            Theme.paintSeatSymbol(g2, player.seat(), Widgets.startX(this, 7, 30) + 4, cy - 8, 12);

            // How many panthers are home, as a small home icon and "1/4".
            String homeText = Assets.Texts.directional(player.finishedCount() + "/" + player.pieces().size());
            g2.setFont(Theme.Fonts.SMALL);
            int ledsWidth = HOME_ICON + 4 + g2.getFontMetrics().stringWidth(homeText) + 10;
            String placeText = place > 0 ? Assets.Texts.ordinal(place) : "";
            g2.setFont(Theme.Fonts.SMALL);
            int placeWidth = place > 0 ? g2.getFontMetrics().stringWidth(placeText) + 12 : 0;
            String chomp = Assets.Texts.get("game.chomps", captures);
            Font chompFont = Theme.Fonts.comicFont(15f, chomp);
            g2.setFont(chompFont);
            int chompWidth = g2.getFontMetrics().stringWidth(chomp) + 12;

            g2.setFont(current ? Theme.Fonts.BOLD : Theme.Fonts.BASE);
            FontMetrics fm = g2.getFontMetrics();
            String label = Assets.Texts.nameAndColor(player);
            if (out) {
                label += "  " + Assets.Texts.get("elimination.outWord").replace("\u200f", "");
            }
            if (player.isComputer()) {
                // A small bot on the panther of a computer opponent.
                Theme.drawIcon(g2, "feature_game_bot", Widgets.startX(this, 7, 30) + 25, cy + 8, 20);
            }
            double maxWidth = getWidth() - 44 - ledsWidth - placeWidth - chompWidth - 8;
            label = Theme.Fonts.shortened(fm, label, maxWidth);
            g2.setColor(out ? Theme.textMuted() : Theme.text());
            g2.drawString(label, (float) Widgets.startX(this, 44, fm.stringWidth(label)),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));

            double x = getWidth() - ledsWidth - placeWidth;
            g2.setFont(chompFont);
            g2.setColor(captures > 0 ? Theme.pantherGold() : Theme.alpha(Theme.textMuted(), 0.6));
            g2.drawString(chomp, (float) Widgets.startX(this, x - chompWidth + 6, chompWidth - 12),
                    (float) (cy + g2.getFontMetrics().getAscent() / 2.0 - 1));
            Icon homeIcon = Theme.iconOf("square_home", HOME_ICON);
            homeIcon.paintIcon(this, g2, (int) Widgets.startX(this, x + 6, HOME_ICON), (int) (cy - HOME_ICON / 2.0));
            g2.setFont(Theme.Fonts.SMALL);
            g2.setColor(player.finishedCount() > 0 ? Theme.text() : Theme.textMuted());
            FontMetrics hm = g2.getFontMetrics();
            g2.drawString(homeText, (float) Widgets.startX(this, x + 6 + HOME_ICON + 4, hm.stringWidth(homeText)),
                    (float) (cy + (hm.getAscent() - hm.getDescent()) / 2.0));
            if (place > 0) {
                g2.setFont(Theme.Fonts.SMALL);
                g2.setColor(place == 1 ? Theme.pantherGold() : Theme.textMuted());
                g2.drawString(placeText, (float) Widgets.startX(this, getWidth() - placeWidth + 4, placeWidth - 12),
                        (float) (cy + 5));
            }
            g2.dispose();
        }

    }

    /**
     * The step calculation of a Medium or Hard roll, spaced out so it reads at a glance:
     * <pre>  [4]  ×  ( [4] − 1 )  =  [12]
     *  STEP     ULTRABOOST       STEPS        home lane: 4</pre>
     * Each number sits in its own colored pill: the step die in the player's color, the multiplier die in gold and the
     * result in pink.
     */
    static final class RollFormula extends JComponent {

        private Dice.Roll roll;
        private String multiplierName = "";
        private Color accent = Theme.neonCyan();

        /**
         * Creates the formula, hidden until the first roll.
         */
        RollFormula() {
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setVisible(false);
        }

        /**
         * @param roll           the roll, or {@code null} to hide
         * @param multiplierName name of the multiplier die (e.g. "UltraBoost")
         * @param accent         the player's color
         */
        void show(Dice.Roll roll, String multiplierName, Color accent) {
            this.roll = roll;
            this.multiplierName = multiplierName;
            this.accent = accent;
            setVisible(roll != null && roll.hasMultiplier());
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(320, 94);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(200, 94);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 94);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (roll == null || !roll.hasMultiplier()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            // Tokens left to right: number pills and operators.
            Object[][] tokens = {
                    {String.valueOf(roll.step()), accent, Assets.Texts.get("dice.step")},
                    {"×"}, {"("},
                    {String.valueOf(roll.multiplier()), Theme.pantherGold(), multiplierName},
                    {"−"}, {"1"}, {")"}, {"="},
                    {String.valueOf(roll.trackSteps()), Theme.Brand.PINK, Assets.Texts.get("formula.steps")}};
            Font number = Theme.Fonts.comicFont(30f);
            Font operator = Theme.Fonts.baseFont(22, true);
            Font caption = Theme.Fonts.comicFont(12f);
            FontMetrics nm = g2.getFontMetrics(number);
            FontMetrics om = g2.getFontMetrics(operator);
            double[] widths = new double[tokens.length];
            double total = 0;
            for (int i = 0; i < tokens.length; i++) {
                String t = (String) tokens[i][0];
                widths[i] = tokens[i].length > 1 ? Math.max(46, nm.stringWidth(t) + 26) : om.stringWidth(t) + 12;
                total += widths[i];
            }
            double scale = Math.min(1, (getWidth() - 4) / total);
            g2.scale(scale, scale);
            double x = rtl ? (getWidth() / scale - total) : 2;
            double cy = 26;
            for (int i = 0; i < tokens.length; i++) {
                String t = (String) tokens[i][0];
                double w = widths[i];
                if (tokens[i].length > 1) {
                    Color c = (Color) tokens[i][1];
                    RoundRectangle2D pill = new RoundRectangle2D.Double(x + 2, cy - 22, w - 4, 44, 18, 18);
                    g2.setColor(Theme.alpha(c, 0.18));
                    g2.fill(pill);
                    Theme.Glow.paintGlowStroke(g2, pill, c, 1.6f, 0.7);
                    g2.setFont(number);
                    g2.setColor(Theme.mix(c, Theme.text(), 0.55));
                    g2.drawString(t, (float) (x + (w - nm.stringWidth(t)) / 2), (float) (cy + (nm.getAscent()
                            - nm.getDescent()) / 2.0));
                    String label = ((String) tokens[i][2]).toUpperCase(java.util.Locale.ROOT);
                    // The comic font has no Hebrew or Arabic letters; those captions use the bold font.
                    g2.setFont(Theme.Fonts.comicFont(caption.getSize2D(), label));
                    FontMetrics cm = g2.getFontMetrics();
                    g2.setColor(Theme.textMuted());
                    g2.drawString(label, (float) (x + (w - cm.stringWidth(label)) / 2), (float) (cy + 38));
                } else {
                    g2.setFont(operator);
                    g2.setColor(Theme.textMuted());
                    g2.drawString(t, (float) (x + (w - om.stringWidth(t)) / 2), (float) (cy + (om.getAscent()
                            - om.getDescent()) / 2.0));
                }
                x += w;
            }
            g2.setFont(Theme.Fonts.baseFont(13, false));
            g2.setColor(Theme.textMuted());
            String lane = Assets.Texts.get("formula.homeLane", roll.homeLaneSteps());
            FontMetrics lm = g2.getFontMetrics();
            g2.drawString(lane, (float) (rtl ? getWidth() / scale - lm.stringWidth(lane) - 2 : 2), 86f);
            g2.dispose();
        }
    }

    /**
     * The card at the top of the side panel that shows whose turn it is (FR-04): the player's panther, their name in at
     * least 16 pt (NFR-03), their color name (NFR-05) and a short status line.
     * <p>Turn countdown (FR-30): a ring around the panther empties over the 60 seconds the player has, with the seconds
     * left under it. It is in the player's color, turns amber after 30 idle seconds and red, pulsing, in the last 10.
     * When the computer plays for an absent player (TD-15) the card says so instead.
     */
    public static final class PlayerCard extends JComponent {

        private static final int AVATAR = 76;

        private Player player;
        private String status = " ";
        private double fraction = 1;
        private int seconds;
        private boolean countdown;
        private boolean warning;
        private boolean urgent;
        /** {@code true} while the computer plays for this player (TD-15). */
        private boolean computer;
        private int walked;
        private int eaten;

        /**
         * Creates an empty card; {@link #setPlayer} fills it.
         */
        public PlayerCard() {
            setOpaque(false);
            setPreferredSize(new Dimension(320, 118));
            setMinimumSize(new Dimension(320, 118));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 118));
            Theme.Motion.subscribe(this);
        }

        /**
         * @param player the player whose turn it is
         * @param status short status text, e.g. "Your turn - roll the dice"
         */
        public void setPlayer(Player player, String status) {
            this.player = player;
            this.status = status;
            repaint();
        }

        /**
         * Shows how far the player has walked and how many opponents they have eaten.
         *
         * @param walked squares this player has walked
         * @param eaten  opponents this player has eaten
         */
        public void setStats(int walked, int eaten) {
            this.walked = walked;
            this.eaten = eaten;
            repaint();
        }

        /**
         * Copies the state of the turn timer for painting.
         *
         * @param timer    the turn timer
         * @param running  {@code false} when the timer is switched off or the game is over: no countdown is shown
         * @param computer {@code true} while the computer plays for this player
         */
        public void setTimer(Game.TurnTimer timer, boolean running, boolean computer) {
            this.fraction = timer.fractionLeft();
            this.seconds = timer.remainingSeconds();
            this.countdown = running && !computer;
            this.warning = timer.isWarning();
            this.urgent = timer.isUrgent();
            this.computer = computer;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (player == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color color = Theme.neonOf(player.color());
            RoundRectangle2D card = new RoundRectangle2D.Double(3, 3, getWidth() - 6, getHeight() - 6, 22, 22);
            g2.setColor(Theme.mix(color, Theme.surface(), 0.1));
            g2.fill(card);
            Theme.Glow.paintGlowStroke(g2, card, color, 1.6f, 0.45 + 0.4 * Theme.Motion.pulse(0.7));

            // In Hebrew and Arabic the card is mirrored: the panther on the right, the game time on the left.
            double cx = Widgets.startX(this, 16, AVATAR) + AVATAR / 2.0;
            double cy = getHeight() / 2.0 - 6;
            Color ringColor = urgent ? Theme.error() : warning ? Theme.warning() : color;
            if (countdown) {
                // Faint full circle as the track, then the remaining part of the countdown on top of it.
                double r = AVATAR / 2.0;
                g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Theme.alpha(ringColor, 0.18));
                g2.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                Arc2D arc = new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 90, 360 * fraction, Arc2D.OPEN);
                Theme.Glow.paintGlowStroke(g2, arc, ringColor, 5f, urgent ? 0.5 + 0.5 * Theme.Motion.pulse(2) : 0.6);
            } else if (computer) {
                double r = AVATAR / 2.0;
                Theme.Glow.paintGlowStroke(g2, new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), Theme.neonCyan(), 3f,
                        0.4 + 0.5 * Theme.Motion.pulse(1.2));
            }
            Theme.Panther.paintAvatar(g2, cx, cy, AVATAR * 0.84, Theme.colorOf(player.color()), 0.3);
            Theme.paintSeatSymbol(g2, player.seat(), cx - AVATAR * 0.34, cy - AVATAR * 0.34, 20);
            if (computer) {
                Theme.drawIcon(g2, "feature_game_bot", cx + AVATAR * 0.32, cy + AVATAR * 0.3, AVATAR * 0.42);
            }
            if (countdown || computer) {
                String time = computer ? Assets.Texts.get("card.computer") : Assets.Texts.minutesSeconds(seconds);
                if (computer) {
                    ringColor = Theme.neonCyan();
                }
                g2.setFont(Theme.Fonts.SMALL);
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(ringColor);
                g2.drawString(time, (float) (cx - fm.stringWidth(time) / 2.0), (float) (cy + AVATAR / 2.0 + 17));
            }

            double textX = 16 + AVATAR + 16;
            // The game time is in the top bar, next to the game number and the round; the card is only the player's.
            double maxWidth = getWidth() - textX - 16;
            double top = getHeight() / 2.0 - 30;
            g2.setFont(Theme.Fonts.SMALL);
            g2.setColor(Theme.textMuted());
            String nowPlaying = Assets.Texts.get("card.nowPlaying");
            g2.drawString(nowPlaying, (float) Widgets.startX(this, textX, g2.getFontMetrics().stringWidth(nowPlaying)), (float) top);
            String name = player.name().toUpperCase(java.util.Locale.ROOT);
            String colorName = Assets.Texts.color(player.color()).toUpperCase(java.util.Locale.ROOT);
            int colorWidth = g2.getFontMetrics(Theme.Fonts.comicFont(17f, colorName)).stringWidth(colorName) + 8;
            Font nameFont = Theme.Fonts.fit(g2, name, Theme.Fonts.comicFont(30f, name), maxWidth - colorWidth, 16);
            g2.setFont(nameFont);
            FontMetrics nf = g2.getFontMetrics();
            // A name that is still too long is cut with "…".
            name = Theme.Fonts.shortened(nf, name, maxWidth - colorWidth);
            g2.setColor(Theme.text());
            int nameWidth = nf.stringWidth(name);
            g2.drawString(Assets.Texts.directional(name), (float) Widgets.startX(this, textX, nameWidth), (float) (top + 28));
            Font colorFont = Theme.Fonts.comicFont(17f, colorName);
            g2.setFont(colorFont);
            g2.setColor(color);
            g2.drawString(colorName, (float) Widgets.startX(this, textX + nameWidth + 8,
                    g2.getFontMetrics().stringWidth(colorName)), (float) (top + 28));
            g2.setFont(Theme.Fonts.SMALL);
            FontMetrics sm = g2.getFontMetrics();
            g2.setColor(Theme.textMuted());
            String stats = Assets.Texts.get("card.stats", walked, eaten);
            g2.drawString(stats, (float) Widgets.startX(this, textX, sm.stringWidth(stats)), (float) (top + 46));
            g2.setColor(countdown && warning || computer ? ringColor : Theme.text());
            g2.drawString(status, (float) Widgets.startX(this, textX, sm.stringWidth(status)), (float) (top + 64));
            g2.dispose();
        }
    }

    /**
     * 3D neon dice. A roll spins and bounces the cube for {@link #DICE_ANIMATION_MILLIS} and lands with the
     * model's result on the front face, with a glow pop, well within the 1 s limit of NFR-12. The spin is cosmetic only.
     */
    public static final class DiceView extends JPanel {

        /** Length of the dice-roll animation; the result stays visible within 1 s (NFR-12). */
        public static final int DICE_ANIMATION_MILLIS = 450;

        private static final int DIE = 66;
        /** The size of a die now: {@link #DIE}. */
        private int die = DIE;

        /** Height of the dice display. */
        public static final int HEIGHT = DIE + 50;
        /** How long the dice take to turn toward the player after a roll, or back to rest. */
        private static final int TURN_MILLIS = 320;
        private static final int[][] PIPS = {
                {}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}
        };

        private Dice.Roll roll;
        private String multiplierName = "";
        private Color accent = Theme.neonPurple();
        private long rollStart;
        private boolean rolling;
        private Timer settle;
        /** 1 while the result faces the player, 0 in the resting pose; animated between the two. */
        private double facing;
        private double facingFrom;
        private double facingTo;
        private long facingStart;

        /**
         * Creates an empty dice display.
         */
        public DiceView() {
            setOpaque(false);
            setPreferredSize(new Dimension(2 * DIE + 64, HEIGHT));
        }

        /**
         * Turns the dice back to their resting pose (three faces seen from above), e.g. when the next turn starts.
         *
         * @param accent glow color (the player whose turn it is)
         */
        public void showIdle(Color accent) {
            if (rolling) {
                return;
            }
            this.accent = accent;
            turnTo(0);
        }

        /**
         * Starts turning the dice toward the player (1) or back to rest (0).
         */
        private void turnTo(double target) {
            facingFrom = currentFacing();
            facingTo = target;
            facingStart = System.nanoTime();
            Theme.Motion.subscribe(this);
            repaint();
        }

        /**
         * @return how far the dice face the player right now (0 resting, 1 facing)
         */
        private double currentFacing() {
            double t = Math.min(1, (System.nanoTime() - facingStart) / 1e6 / TURN_MILLIS);
            facing = facingFrom + (facingTo - facingFrom) * Theme.Motion.ease(t);
            return facing;
        }

        /**
         * Shows a roll without animation.
         *
         * @param roll           roll, or {@code null} for blank dice
         * @param multiplierName name of the multiplier die (empty on Easy)
         * @param accent         glow color
         */
        public void showStatic(Dice.Roll roll, String multiplierName, Color accent) {
            stop();
            facingFrom = 0;
            facingTo = 0;
            this.roll = roll;
            this.multiplierName = multiplierName;
            this.accent = accent;
            repaint();
        }

        /**
         * Plays the tumbling animation and lands on the given roll.
         *
         * @param roll           the rolled result
         * @param multiplierName name of the multiplier die (empty on Easy)
         * @param accent         glow color
         * @param onDone         called when the dice have settled
         */
        public void animateRoll(Dice.Roll roll, String multiplierName, Color accent, Runnable onDone) {
            stop();
            this.roll = roll;
            this.multiplierName = multiplierName;
            this.accent = accent;
            rolling = true;
            rollStart = System.nanoTime();
            // The tumble ends with the result facing the player, so the number is easy to read.
            facingFrom = 1;
            facingTo = 1;
            Theme.Motion.subscribe(this);
            settle = new Timer(DiceView.DICE_ANIMATION_MILLIS, e -> {
                rolling = false;
                settle = null;
                rollStart = System.nanoTime();
                onDone.run();
            });
            settle.setRepeats(false);
            settle.start();
        }

        /**
         * @return {@code true} while the dice are tumbling
         */
        public boolean isAnimating() {
            return rolling;
        }

        /**
         * Cancels a running roll animation.
         */
        private void stop() {
            if (settle != null) {
                settle.stop();
                settle = null;
            }
            rolling = false;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double sinceStart = (System.nanoTime() - rollStart) / 1e6;
            double pop = rolling ? 0 : Math.max(0, 1 - sinceStart / 350.0);
            double face = currentFacing();
            if (!rolling && pop == 0 && face == facingTo) {
                Theme.Motion.unsubscribe(this);
            }
            // While rolling the cube spins and bounces; the spin ends with the result facing the player. At rest the
            // cube is tilted to show three faces.
            double p = rolling ? Math.min(1, sinceStart / DiceView.DICE_ANIMATION_MILLIS) : 1;
            double spin = 1 - Theme.Motion.ease(p);
            double bounce = rolling ? Math.abs(Math.sin(p * Math.PI * 2.5)) * (1 - p) * 10 : 0;
            int step = roll == null ? 0 : roll.step();
            boolean two = !multiplierName.isEmpty();
            double mid = getWidth() / 2.0;
            // The step die comes first in the reading direction, like in the formula under the dice.
            double side = getComponentOrientation().isLeftToRight() ? 1 : -1;
            double gap = 16;
            double stepX = two ? mid - side * (die / 2.0 + gap) : mid;
            // The dice and their names fit the height: the names sit under the dice.
            double cy = Math.max(die * 0.55, (getHeight() - 18) / 2.0);
            boolean landed = !rolling && roll != null;
            paintFloor(g2, stepX, cy, bounce, accent, landed);
            drawCube(g2, stepX, cy - bounce, step, null, accent, spin * 4.4, spin * 3.1, pop, face);
            label(g2, Assets.Texts.get("dice.step"), stepX);
            if (two) {
                int multiplier = roll == null || !roll.hasMultiplier() ? 0 : roll.multiplier();
                double multiplierX = mid + side * (die / 2.0 + gap);
                paintFloor(g2, multiplierX, cy, bounce * 0.8, Theme.pantherGold(), landed);
                drawCube(g2, multiplierX, cy - bounce * 0.8, multiplier, "x", Theme.pantherGold(),
                        -spin * 3.7, spin * 4.0, pop, face);
                label(g2, multiplierName, multiplierX);
            }
            g2.dispose();
        }

        /**
         * The floor under a die: a soft shadow that shrinks while the thrown die is in the air, and, once the die has
         * landed, a ring in the die's color (the player's color, or gold for the Boost dice).
         *
         * @param cx     the middle of the die
         * @param cy     the middle of the resting die
         * @param height how high the die is above the floor now, in pixels
         * @param color  the color of the ring
         * @param landed {@code true} once the die lies still with its result
         */
        private void paintFloor(Graphics2D g2, double cx, double cy, double height, Color color, boolean landed) {
            double floor = cy + die * 0.4;
            double spread = die * (0.52 - Math.min(0.2, height / 60.0));
            g2.setColor(new Color(20, 12, 50, (int) Math.max(14, 44 - height * 3)));
            g2.fill(new Ellipse2D.Double(cx - spread, floor - spread * 0.3, spread * 2, spread * 0.6));
            if (landed) {
                Ellipse2D ring = new Ellipse2D.Double(cx - die * 0.6, floor - die * 0.2, die * 1.2, die * 0.4);
                g2.setStroke(new BasicStroke(5.5f));
                g2.setColor(color);
                g2.draw(ring);
                g2.setStroke(new BasicStroke(1.2f));
                g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.5));
                g2.draw(new Ellipse2D.Double(cx - die * 0.6 - 2.5, floor - die * 0.2 - 2.5, die * 1.2 + 5,
                        die * 0.4 + 5));
            }
        }

        /**
         * The comic name under a die, e.g. STEP or BOOST.
         */
        private void label(Graphics2D g2, String text, double cx) {
            String shown = text.toUpperCase(java.util.Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(14f, shown));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Theme.textMuted());
            // Under the die even when it turns toward the player and grows a little.
            double baseline = Math.min(getHeight() - 3,
                    Math.max(die * 0.55, (getHeight() - 18) / 2.0) + die * 0.6 + fm.getAscent());
            g2.drawString(shown, (float) (cx - fm.stringWidth(shown) / 2.0), (float) baseline);
        }

        // ------------------------------------------------------------------ the 3D cube

        /** Face normals of the cube: front, back, top, bottom, right, left (x right, y down, z toward the viewer). */
        private static final double[][] NORMALS = {{0, 0, 1}, {0, 0, -1}, {0, -1, 0}, {0, 1, 0}, {1, 0, 0}, {-1, 0, 0}};
        /** For each face, the directions of its local x and y axes. */
        private static final double[][][] AXES = {
                {{1, 0, 0}, {0, 1, 0}}, {{-1, 0, 0}, {0, 1, 0}}, {{1, 0, 0}, {0, 0, 1}},
                {{1, 0, 0}, {0, 0, -1}}, {{0, 0, -1}, {0, 1, 0}}, {{0, 0, 1}, {0, 1, 0}}};
        /** Direction the light comes from (upper left, in front). */
        private static final double[] LIGHT = normalize(-0.45, -0.65, 0.62);

        /**
         * Draws one die as a lit 3D cube. The front face shows {@code value}; the other faces get the remaining numbers
         * as on a real die (opposite faces add up to 7).
         *
         * @param prefix {@code null} for pips, or a text prefix such as "x" for the multiplier die
         * @param spinX  extra turn around the x axis (0 at rest)
         * @param spinY  extra turn around the y axis (0 at rest)
         * @param pop    0–1 swell right after landing
         * @param facing 0 for the resting pose, 1 for the result facing the player
         */
        private void drawCube(Graphics2D g2, double cx, double cy, int value, String prefix, Color edge, double spinX,
                              double spinY, double pop, double facing) {
            int[] faces = faceValues(value);
            double half = die * 0.43 * (1 + 0.1 * pop + 0.12 * facing);
            // Resting pose: tilted so the front, the top and the right side are visible. Facing: only a slight tilt,
            // so the front face with the result fills the view and its pips are easy to count.
            double[][] m = multiply(rotY(-0.5 + 0.42 * facing + spinY), rotX(-0.45 + 0.37 * facing + spinX));
            Theme.Glow.paintHalo(g2, cx, cy + half * 0.2, half * 2.1, edge, 0.35 + 0.4 * pop);
            double[][] centers = new double[6][];
            Integer[] order = {0, 1, 2, 3, 4, 5};
            for (int f = 0; f < 6; f++) {
                centers[f] = apply(m, NORMALS[f]);
            }
            java.util.Arrays.sort(order, (a, b) -> Double.compare(centers[a][2], centers[b][2]));
            for (int f : order) {
                double[] n = centers[f];
                if (n[2] <= 0.01) {
                    continue;
                }
                double[] ax = apply(m, AXES[f][0]);
                double[] ay = apply(m, AXES[f][1]);
                // The face as an affine map of the square [-1, 1]² (orthographic view).
                AffineTransform face = new AffineTransform(ax[0] * half, ax[1] * half, ay[0] * half, ay[1] * half,
                        cx + n[0] * half, cy + n[1] * half);
                double light = Math.max(0, n[0] * LIGHT[0] + n[1] * LIGHT[1] + n[2] * LIGHT[2]);
                Color base = Theme.surfaceHighlight();
                Color lit = Theme.mix(Theme.mix(Color.WHITE, base, 0.25), Theme.mix(base, Theme.deepBackground(), 0.6),
                        0.2 + 0.8 * light);
                Shape outline = face.createTransformedShape(new RoundRectangle2D.Double(-1, -1, 2, 2, 0.5, 0.5));
                g2.setColor(lit);
                g2.fill(outline);
                Graphics2D g = (Graphics2D) g2.create();
                g.transform(face);
                int shown = faces[f];
                if (prefix == null) {
                    paintPips(g, shown, n[2]);
                } else if (shown > 0 && f == 0) {
                    paintLabel(g, prefix + shown, edge, n[2]);
                }
                g.dispose();
                Theme.Glow.paintGlowStroke(g2, outline, Theme.mix(edge, lit, 0.4 + 0.6 * n[2]), 1.4f, (0.35 + 0.5 * pop) * n[2]);
            }
        }

        /**
         * Pips of one face, in the face's own [-1, 1]² square.
         */
        private void paintPips(Graphics2D g, int value, double facing) {
            if (value <= 0) {
                return;
            }
            double pip = 0.36;
            for (int cell : PIPS[value]) {
                double x = -0.62 + (cell % 3) * 0.62;
                double y = -0.62 + (cell / 3) * 0.62;
                g.setColor(Theme.alpha(accent, 0.35 * facing));
                g.fill(new Ellipse2D.Double(x - pip * 0.75, y - pip * 0.75, pip * 1.5, pip * 1.5));
                g.setPaint(new RadialGradientPaint(new Point2D.Double(x - pip * 0.15, y - pip * 0.15), (float) (pip * 0.6),
                        new float[]{0f, 1f}, new Color[]{Theme.mix(Color.WHITE, accent, 0.7), Theme.mix(accent,
                        Theme.deepBackground(), 0.55)}));
                g.fill(new Ellipse2D.Double(x - pip / 2, y - pip / 2, pip, pip));
            }
        }

        /**
         * A text label such as "x3" on one face of the multiplier die.
         */
        private static void paintLabel(Graphics2D g, String text, Color color, double facing) {
            Font font = Theme.Fonts.comicFont(30f);
            java.awt.font.TextLayout layout = new java.awt.font.TextLayout(text, font, g.getFontRenderContext());
            Shape outline = layout.getOutline(null);
            Rectangle2D b = outline.getBounds2D();
            double scale = 1.25 / Math.max(b.getWidth(), b.getHeight());
            AffineTransform t = AffineTransform.getScaleInstance(scale, scale);
            t.translate(-b.getCenterX(), -b.getCenterY());
            Shape letters = t.createTransformedShape(outline);
            g.setColor(Theme.alpha(Theme.deepBackground(), 0.6 * facing));
            g.fill(AffineTransform.getTranslateInstance(0.05, 0.07).createTransformedShape(letters));
            g.setColor(color);
            g.fill(letters);
        }

        /**
         * @param front value on the front face (0 for a blank die)
         * @return values of the faces in the order of {@link #NORMALS}
         */
        private static int[] faceValues(int front) {
            if (front <= 0) {
                return new int[6];
            }
            int top = front == 1 || front == 6 ? 2 : 1;
            int right = 1;
            while (right == front || right == 7 - front || right == top || right == 7 - top) {
                right++;
            }
            return new int[]{front, 7 - front, top, 7 - top, right, 7 - right};
        }

        /**
         * @return the rotation matrix for a turn around the x axis
         */
        private static double[][] rotX(double a) {
            double c = Math.cos(a);
            double s = Math.sin(a);
            return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}};
        }

        /**
         * @return the rotation matrix for a turn around the y axis
         */
        private static double[][] rotY(double a) {
            double c = Math.cos(a);
            double s = Math.sin(a);
            return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}};
        }

        /**
         * @return the product of two 3×3 matrices
         */
        private static double[][] multiply(double[][] a, double[][] b) {
            double[][] r = new double[3][3];
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    for (int k = 0; k < 3; k++) {
                        r[i][j] += a[i][k] * b[k][j];
                    }
                }
            }
            return r;
        }

        /**
         * @return the vector turned by the matrix
         */
        private static double[] apply(double[][] m, double[] v) {
            return new double[]{m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2],
                    m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
                    m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2]};
        }

        /**
         * @return the vector scaled to length 1
         */
        private static double[] normalize(double x, double y, double z) {
            double l = Math.sqrt(x * x + y * y + z * z);
            return new double[]{x / l, y / l, z / l};
        }
    }

    /**
     * The card of an elimination match that stands in the middle of the top bar in place of the score strip. Where
     * reading starts it says "NEXT OUT IN" with the time left and a bar that empties as the time runs out. Then every
     * player still playing has a chip with a thick frame in their color: the round panther, the name, the squares
     * walked in comic numbers and a thin bar of that number in the player's color. The player who goes out next is
     * the last chip; its number is deep red and it carries the red tag LAST on its corner, above the number. In a narrow window the card and its chips become narrower, and a chip without
     * room for the name shows the panther and the number alone.
     */
    static final class NextOutCard extends JComponent {

        /** The card, the chips inside it and the room for the shadow under the card. */
        private static final int CARD = 88;
        private static final int CHIP = 58;
        private static final int CHIP_TOP = 15;
        private static final int HEIGHT = CARD + 9;
        /** The widths of the heading and of one chip when there is room for all of the card. */
        private static final int HEAD = 236;
        private static final int CELL = 181;
        /** The room of the frame and the shadow beside the heading and the chips. */
        private static final int EDGE = 16;
        /** The deep red of the heading, and of the frame, the number and the tag of the player who goes out next. */
        private static final Color DEEP_RED = new Color(0xE11D48);
        /** The card is never drawn narrower than this share of its full width. */
        private static final double NARROWEST = 0.66;

        private List<Player> order = List.of();
        private List<Integer> walked = List.of();
        private String time = "";
        /** The share of the time between two players going out that is still left, from 1 down to 0. */
        private double timeLeft = 1;

        /**
         * Shows the state of an elimination match; nothing changes for any other match.
         *
         * @param game the match
         */
        void show(Game.State game) {
            if (game == null || game.mode() != Game.Mode.ELIMINATION) {
                return;
            }
            order = game.eliminationOrder();
            walked = order.stream().map(p -> game.stats().squaresWalked(p)).toList();
            time = game.timeToNextElimination().map(NextOutCard::clock).orElse("");
            timeLeft = game.timeToNextElimination().map(NextOutCard::share).orElse(0.0);
            getAccessibleContext().setAccessibleName(spoken());
            revalidate();
            repaint();
        }

        /**
         * @param left the time left
         * @return the time as minutes and seconds, for example "3:07"
         */
        static String clock(java.time.Duration left) {
            long seconds = Math.max(0, left.toSeconds() + (left.toNanosPart() > 0 ? 1 : 0));
            return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
        }

        /**
         * @param left the time left until the next player goes out
         * @return the share of the whole time between two players going out that is left, between 0 and 1
         */
        static double share(java.time.Duration left) {
            double whole = Game.ELIMINATION_INTERVAL.toMillis();
            return Math.max(0, Math.min(1, left.toMillis() / whole));
        }

        /**
         * @return the share of the time that the bar under the countdown shows as left
         */
        double timeLeft() {
            return timeLeft;
        }

        /**
         * @return the card in words: the time, then every player with the squares they walked, safest first; the
         *         last one is named as the last
         */
        String spoken() {
            StringBuilder text = new StringBuilder(Assets.Texts.get("elimination.nextOut"));
            if (!time.isEmpty()) {
                text.append(" ").append(time);
            }
            for (int i = 0; i < order.size(); i++) {
                text.append(". ").append(order.get(i).name()).append(": ").append(walked.get(i));
                if (i == order.size() - 1 && order.size() > 1) {
                    text.append(", ").append(Assets.Texts.get("elimination.last"));
                }
            }
            return text.toString();
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                };
            }
            return accessibleContext;
        }

        /**
         * @return the width of the heading and all chips at full size
         */
        private int fullWidth() {
            return HEAD + CELL * Math.max(2, order.size());
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(fullWidth() + EDGE, HEIGHT);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension((int) (fullWidth() * NARROWEST) + EDGE, HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            int width = getWidth();
            // In a narrow bar everything is drawn narrower by the same share, the letters a little less.
            double fit = Math.max(NARROWEST, Math.min(1, (width - EDGE) / (double) fullWidth()));
            float letters = (float) Math.max(0.78, fit);
            double head = HEAD * fit;
            double cell = order.isEmpty() ? CELL * fit : (width - EDGE - head) / order.size();
            double cardEnd = width - 7;

            // A white card with a thick dark frame and a red shadow under it.
            RoundRectangle2D card = new RoundRectangle2D.Double(2, 2, cardEnd - 2, CARD, 26, 26);
            g2.setColor(Theme.Brand.RED);
            g2.fill(new RoundRectangle2D.Double(6, 7, cardEnd - 2, CARD, 26, 26));
            g2.setColor(Keys.face());
            g2.fill(card);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(card);

            // "NEXT OUT IN" and the time on one line where reading starts, and under them the bar of the time left.
            String title = Assets.Texts.get("elimination.nextOut");
            Font titleFont = Theme.Fonts.comicFont(21f * letters, title);
            Font timeFont = Theme.Fonts.comicFont(38f * letters, time);
            FontMetrics tm = g2.getFontMetrics(titleFont);
            FontMetrics cm = g2.getFontMetrics(timeFont);
            double headWidth = head - 30;
            double headX = leftToRight ? 20 : cardEnd - 18 - headWidth;
            double wordsWidth = tm.stringWidth(title) + 8 + cm.stringWidth(time);
            if (wordsWidth > headWidth) {
                // A long heading of another language is made smaller until it fits beside the time.
                titleFont = titleFont.deriveFont((float) (titleFont.getSize2D() * Math.max(0.6, (headWidth
                        - 8 - cm.stringWidth(time)) / tm.stringWidth(title))));
                tm = g2.getFontMetrics(titleFont);
            }
            float baseline = 48f;
            double titleX = leftToRight ? headX : headX + headWidth - tm.stringWidth(title);
            double timeX = leftToRight ? headX + tm.stringWidth(title) + 8 : titleX - 8 - cm.stringWidth(time);
            g2.setFont(titleFont);
            g2.setColor(DEEP_RED);
            g2.drawString(title, (float) titleX, baseline);
            g2.setFont(timeFont);
            g2.setColor(Keys.text());
            g2.drawString(time, (float) timeX, baseline);
            RoundRectangle2D timeTrack = new RoundRectangle2D.Double(headX, 62, headWidth, 10, 10, 10);
            g2.setColor(Keys.face());
            g2.fill(timeTrack);
            double leftWidth = headWidth * timeLeft;
            if (leftWidth > 1) {
                double from = leftToRight ? headX : headX + headWidth - leftWidth;
                g2.setPaint(new GradientPaint((float) headX, 0, leftToRight ? Theme.Brand.RED : Theme.Brand.GOLD,
                        (float) (headX + headWidth), 0, leftToRight ? Theme.Brand.GOLD : Theme.Brand.RED));
                Shape clip = g2.getClip();
                g2.clip(timeTrack);
                g2.fill(new Rectangle2D.Double(from, 62, leftWidth, 10));
                g2.setClip(clip);
            }
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(timeTrack);

            int most = Math.max(1, walked.stream().mapToInt(Integer::intValue).max().orElse(1));
            double top = 2 + CHIP_TOP;
            for (int i = 0; i < order.size(); i++) {
                Player player = order.get(i);
                boolean last = i == order.size() - 1 && order.size() > 1;
                double x = leftToRight ? 2 + head + i * cell + 4 : cardEnd - head - (i + 1) * cell + 12;
                Color own = Theme.colorOf(player.color());
                // Every chip keeps the player's color; the player who goes out next has a red number and the tag.
                Color color = own;
                // The player's chip: a thick frame in the player's color on a light wash of it.
                RoundRectangle2D chip = new RoundRectangle2D.Double(x, top, cell - 16, CHIP, 14, 14);
                g2.setColor(Theme.mix(color, Keys.face(), last ? 0.16 : 0.12));
                g2.fill(chip);
                g2.setColor(color);
                g2.setStroke(new BasicStroke(2.6f));
                g2.draw(chip);
                double chipStart = chip.getX();
                double chipEnd = chip.getX() + chip.getWidth();
                // The round panther, with a rim in the player's color.
                double avatar = 24 * letters;
                double rim = avatar + 4;
                double avatarX = leftToRight ? chipStart + 10 + rim / 2 : chipEnd - 10 - rim / 2;
                double avatarY = top + 22;
                g2.setColor(own);
                g2.fill(new java.awt.geom.Ellipse2D.Double(avatarX - rim / 2, avatarY - rim / 2, rim, rim));
                Theme.Panther.paintAvatar(g2, avatarX, avatarY, avatar, own, 0);
                // The squares walked in comic numbers at the far end, the name between the panther and the number.
                String number = String.valueOf(walked.get(i));
                Font numbers = Theme.Fonts.comicFont(23f * letters, number);
                FontMetrics nm = g2.getFontMetrics(numbers);
                double numberRoom = chip.getWidth() - 26 - rim;
                if (nm.stringWidth(number) > numberRoom) {
                    // In a very narrow chip the number is made smaller, so it stays clear of the panther.
                    numbers = numbers.deriveFont((float) Math.max(11, numbers.getSize2D() * numberRoom
                            / nm.stringWidth(number)));
                    nm = g2.getFontMetrics(numbers);
                }
                g2.setFont(numbers);
                double numberX = leftToRight ? chipEnd - 12 - nm.stringWidth(number) : chipStart + 12;
                g2.setColor(last ? DEEP_RED : Keys.text());
                g2.drawString(number, (float) numberX, (float) (top + 29));
                g2.setFont(Theme.Fonts.baseFont(Math.round(16 * letters), true));
                FontMetrics fm = g2.getFontMetrics();
                double room = chip.getWidth() - 36 - rim - nm.stringWidth(number);
                // A chip too narrow for a name shows the panther in the player's color and the number alone.
                if (room >= fm.stringWidth("MMM")) {
                    String name = fitted(player.name(), fm, room);
                    g2.setColor(Keys.text());
                    g2.drawString(name, (float) (leftToRight ? avatarX + rim / 2 + 7
                            : avatarX - rim / 2 - 7 - fm.stringWidth(name)), (float) (top + 27));
                }
                // The thin bar of the squares walked, in the player's color.
                double full = chip.getWidth() - 24;
                RoundRectangle2D track = new RoundRectangle2D.Double(chipStart + 12, top + 42, full, 7, 7, 7);
                g2.setColor(Keys.face());
                g2.fill(track);
                double part = full * walked.get(i) / most;
                if (part > 1) {
                    Shape clip = g2.getClip();
                    g2.clip(track);
                    g2.setColor(color);
                    g2.fill(new Rectangle2D.Double(leftToRight ? chipStart + 12 : chipStart + 12 + full - part,
                            top + 42, part, 7));
                    g2.setClip(clip);
                }
                g2.setColor(Theme.mix(Keys.text(), Keys.face(), 0.22));
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(track);
                if (last) {
                    // The tag LAST sits on the corner of the chip of the player who goes out next, above the number.
                    String tag = Assets.Texts.get("elimination.last");
                    g2.setFont(Theme.Fonts.comicFont(13f, tag));
                    FontMetrics lm = g2.getFontMetrics();
                    double tagWidth = lm.stringWidth(tag) + 18;
                    double tagX = leftToRight ? chipEnd - tagWidth + 5 : chipStart - 5;
                    RoundRectangle2D pill = new RoundRectangle2D.Double(tagX, top - 9, tagWidth, 18, 18, 18);
                    g2.setColor(DEEP_RED);
                    g2.fill(pill);
                    g2.setColor(ink);
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(pill);
                    g2.setColor(Color.WHITE);
                    g2.drawString(tag, (float) (tagX + 9), (float) (top - 9 + 13.5));
                }
            }
            g2.dispose();
        }
    }

    /**
     * @param text  a name
     * @param fm    the letters it is drawn in
     * @param room  the width it may take
     * @return the name, cut and ended with three dots if it is wider than its room
     */
    private static String fitted(String text, FontMetrics fm, double room) {
        if (fm.stringWidth(text) <= room) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && fm.stringWidth(cut + "\u2026") > room) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "\u2026";
    }

    /**
     * The two teams of a 2 vs 2 match, side by side above the turn order, with a little room above and below: the team
     * of the first and third player and the team of the second and fourth. Each team has a card on a light wash of
     * its color with a side in that color: the team's name in comic letters of the color, and under it the two
     * players next to each other, each with the round panther in a rim of the team's color and the name. The team
     * that won gets a gold frame.
     */
    static final class TeamsCard extends JComponent {

        /** The card itself, the side under it, and the room above and below the two cards. */
        private static final int CARD = 75;
        private static final int SIDE = 5;
        private static final int ABOVE = 10;
        private static final int BELOW = 10;
        private static final int HEIGHT = ABOVE + CARD + SIDE + BELOW;

        private final List<List<Player>> teams = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<Color> colors = new ArrayList<>();
        private int winner = -1;

        /**
         * Shows the teams of a match; nothing is shown for a match without teams.
         *
         * @param game the match
         */
        void show(Game.State game) {
            teams.clear();
            names.clear();
            colors.clear();
            winner = -1;
            if (game != null && game.mode() == Game.Mode.TEAMS) {
                for (int team = 0; team < 2; team++) {
                    int wanted = team;
                    teams.add(game.players().stream().filter(p -> game.team(p) == wanted).toList());
                    names.add(name(game, team));
                    colors.add(Theme.colorOf(game.teamColor(team)));
                }
                winner = game.winningTeam().orElse(-1);
            }
            getAccessibleContext().setAccessibleName(spoken());
            repaint();
        }

        /**
         * @param game a match of two teams
         * @param team 0 or 1
         * @return the name of the team, after the color it plays in: Team Pink, Team Blue
         */
        static String name(Game.State game, int team) {
            return Assets.Texts.team(game.teamColor(team), team);
        }

        /**
         * @return the card in words: each team with its players
         */
        String spoken() {
            StringBuilder text = new StringBuilder();
            for (int team = 0; team < teams.size(); team++) {
                text.append(names.get(team)).append(": ");
                text.append(String.join(", ", teams.get(team).stream().map(Player::name).toList())).append(". ");
            }
            return text.toString().strip();
        }

        /**
         * @param team 0 or 1
         * @return the color the team's card is drawn in
         */
        Color color(int team) {
            return colors.get(team);
        }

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
            return new Dimension(SIDE_MIN_WIDTH - 22, HEIGHT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(SIDE_WIDTH - 22, HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            double gap = 12;
            double w = (getWidth() - gap - 4) / 2.0;
            for (int team = 0; team < teams.size(); team++) {
                Color color = colors.get(team);
                int place = leftToRight ? team : 1 - team;
                double x = 2 + place * (w + gap);
                // The card on a light wash of the team's color, standing on a side in that color.
                RoundRectangle2D card = new RoundRectangle2D.Double(x, ABOVE, w, CARD, 22, 22);
                g2.setColor(color);
                g2.fill(new RoundRectangle2D.Double(x, ABOVE + SIDE, w, CARD, 22, 22));
                g2.setColor(Theme.mix(color, Keys.face(), 0.28));
                g2.fill(card);
                // The team that won has a gold frame.
                g2.setColor(team == winner ? Theme.pantherGold() : ink);
                g2.setStroke(new BasicStroke(team == winner ? 4f : 3f));
                g2.draw(card);
                // The team's name in comic letters of its color; a very light color is made deeper to be read.
                String title = names.get(team).toUpperCase(Locale.ROOT);
                // A little room between the letters, as on the titles of the game.
                Font titleFont = Theme.Fonts.comicFont(25f, title)
                        .deriveFont(Map.of(java.awt.font.TextAttribute.TRACKING, 0.05f));
                FontMetrics tm = g2.getFontMetrics(titleFont);
                if (tm.stringWidth(title) > w - 16) {
                    titleFont = titleFont.deriveFont((float) (25f * (w - 16) / tm.stringWidth(title)));
                    tm = g2.getFontMetrics(titleFont);
                }
                g2.setFont(titleFont);
                float titleX = (float) (x + (w - tm.stringWidth(title)) / 2.0);
                g2.setColor(Theme.alpha(ink, 0.16));
                g2.drawString(title, titleX + 1.2f, ABOVE + 30.2f);
                g2.setColor(Theme.luminance(color) > 0.6 ? Theme.mix(color, ink, 0.4) : color);
                g2.drawString(title, titleX, ABOVE + 29f);
                // The two players next to each other, each with the round panther in a rim of the team's color and
                // the name.
                List<Player> players = teams.get(team);
                double avatar = 27;
                double between = 14;
                int size = 17;
                g2.setFont(Theme.Fonts.baseFont(size, true));
                FontMetrics fm = g2.getFontMetrics();
                double room = w - 18;
                while (size > 12 && lineWidth(players, fm, avatar, between) > room) {
                    size--;
                    g2.setFont(Theme.Fonts.baseFont(size, true));
                    fm = g2.getFontMetrics();
                }
                double nameRoom = (room - between * (players.size() - 1)) / Math.max(1, players.size()) - avatar - 5;
                List<String> shown = new ArrayList<>();
                for (Player player : players) {
                    shown.add(lineWidth(players, fm, avatar, between) > room ? fitted(player.name(), fm, nameRoom)
                            : player.name());
                }
                double total = between * (players.size() - 1);
                for (String name : shown) {
                    total += avatar + 5 + fm.stringWidth(name);
                }
                double at = leftToRight ? x + (w - total) / 2.0 : x + (w + total) / 2.0;
                double cy = ABOVE + 51;
                for (int i = 0; i < players.size(); i++) {
                    String name = shown.get(i);
                    double part = avatar + 5 + fm.stringWidth(name);
                    double from = leftToRight ? at : at - part;
                    double avatarX = leftToRight ? from + avatar / 2 : from + part - avatar / 2;
                    g2.setColor(color);
                    g2.fill(new java.awt.geom.Ellipse2D.Double(avatarX - avatar / 2, cy - avatar / 2, avatar, avatar));
                    Theme.Panther.paintAvatar(g2, avatarX, cy, avatar - 5, Theme.colorOf(players.get(i).color()), 0);
                    g2.setColor(Keys.text());
                    g2.drawString(name, (float) (leftToRight ? from + avatar + 5 : from),
                            (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
                    at += leftToRight ? part + between : -(part + between);
                }
            }
            g2.dispose();
        }

        /**
         * @return the width the players of a team take next to each other, with their panthers
         */
        private static double lineWidth(List<Player> players, FontMetrics fm, double avatar, double between) {
            double total = between * (players.size() - 1);
            for (Player player : players) {
                total += avatar + 5 + fm.stringWidth(player.name());
            }
            return total;
        }
    }
}
