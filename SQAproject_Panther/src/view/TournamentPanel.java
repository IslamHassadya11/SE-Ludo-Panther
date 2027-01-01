package view;

import model.Tournament;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Online tournament screen: the room, its players in a two-sided bracket that meets in the final, the game that
 * is being played, and the keys to watch that game or to play one's own. Before the host starts, the same bracket
 * shows the players as they come in.
 */
public final class TournamentPanel extends Widgets.Background {

    /**
     * Receives what the player does on the screen.
     */
    public interface Listener {

        /** Back was pressed: the player leaves the tournament. */
        void tournamentClosed();

        /** Start tournament was pressed by the host. */
        void tournamentStartRequested();

        /** Play my game was pressed. */
        void tournamentPlayRequested();

        /** Watch the game was pressed. */
        void tournamentWatchRequested(int bout);

        /** Quit tournament was pressed, in a tournament at this computer. */
        default void tournamentQuitRequested() {
            tournamentClosed();
        }

        /**
         * A game that was played was pressed in the bracket of a tournament at this computer, to see its versus
         * card.
         *
         * @param bout the number of the game
         */
        default void tournamentBoutChosen(int bout) {
            // Nothing opens where the tournament has no versus cards.
        }
    }

    private static final Color INK = ReportParts.INK;
    private static final Color PINK = new Color(0xEC4899);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Decor.ComicTitle title = new Decor.ComicTitle(Assets.Texts.get("tournament.title")
            .toUpperCase(Locale.ROOT), 34f);
    private final JLabel line = new PlayerParts.FitLabel();
    private final ReportParts.Pill[] rounds = {
            new ReportParts.Pill(Assets.Texts.get("tournament.quarterFinals"), new Color(0xF9A8D4)),
            new ReportParts.Pill(Assets.Texts.get("tournament.semiFinals"), new Color(0xF9A8D4)),
            new ReportParts.Pill(Assets.Texts.get("tournament.final"), new Color(0xF9A8D4))};
    private final JLabel message = new PlayerParts.FitLabel();
    private final Widgets.Button watch = PlayerParts.key(Assets.Texts.get("tournament.watch"), new Color(0x5CC8FF),
            new Color(0x3B82F6), 15f);
    private final Widgets.Button play = PlayerParts.key(Assets.Texts.get("tournament.play"), new Color(0x4ADE80),
            new Color(0x16A34A), 15f);
    private final Widgets.Button start = PlayerParts.key(Assets.Texts.get("tournament.start"), new Color(0x4ADE80),
            new Color(0x16A34A), 15f);
    private final Bracket bracket = new Bracket();
    private final LogView log = new LogView();
    private final ReportParts.Pill logTab = new ReportParts.Pill(Assets.Texts.get("tournament.log"),
            new Color(0xF9A8D4));
    private final JPanel pages = new JPanel(new CardLayout());
    /** At this computer: the ribbon that says who plays the next game, at the end of the line of the keys. */
    private final JPanel nextHold = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
    /** At this computer: what the number next to a name means, the ribbon of the champion, and Quit tournament. */
    private final JPanel foot = new JPanel(new BorderLayout(12, 0));
    private final JPanel championHold = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
    private final Widgets.Button quit = PlayerParts.key(Assets.Texts.get("tournament.local.quit")
            .toUpperCase(Locale.ROOT), Theme.Brand.RED, Theme.Brand.PINK, 15f);
    /** The games the player at this computer can watch now, by their numbers. */
    private List<Integer> watchable = List.of();
    /** {@code true} while the player is asked to press the game to watch. */
    private boolean picking;
    private Listener listener;

    /**
     * Builds the screen; {@link #show} fills it.
     */
    public TournamentPanel() {
        // The margins are small enough for the whole screen to fit a window 720 high without a scroll bar.
        super(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(18, 26, 10, 26));
        JPanel north = new JPanel(new BorderLayout(0, 6));
        north.setOpaque(false);
        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(Widgets.PageLayout.backRow(back), BorderLayout.LINE_START);
        north.add(topRow, BorderLayout.NORTH);
        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        card.add(toolsRow(), BorderLayout.CENTER);
        north.add(card, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        JPanel body = new Keys.StripedCard(new BorderLayout(), true, false, new Insets(10, 14, 10, 14));
        pages.setOpaque(false);
        pages.add(bracket, "bracket");
        pages.add(log, "log");
        body.add(pages, BorderLayout.CENTER);
        foot.setOpaque(false);
        championHold.setOpaque(false);
        JPanel legendHold = new JPanel(new GridBagLayout());
        legendHold.setOpaque(false);
        legendHold.add(new HomeLegend());
        JPanel quitHold = new JPanel(new GridBagLayout());
        quitHold.setOpaque(false);
        quitHold.add(quit);
        // The two ends are as wide as each other, so the ribbon stands in the middle of the bracket.
        Dimension end = new Dimension(Math.max(legendHold.getPreferredSize().width,
                quitHold.getPreferredSize().width), 10);
        legendHold.setPreferredSize(end);
        quitHold.setPreferredSize(end);
        foot.add(legendHold, BorderLayout.LINE_START);
        foot.add(championHold, BorderLayout.CENTER);
        foot.add(quitHold, BorderLayout.LINE_END);
        foot.setVisible(false);
        body.add(foot, BorderLayout.SOUTH);
        quit.setName("tournamentQuit");
        quit.addActionListener(e -> tell(Listener::tournamentQuitRequested));
        add(body, BorderLayout.CENTER);
        logTab.setName("tournamentLog");
        logTab.addActionListener(e -> showLog(!logTab.isChosen()));
        bracket.onPick(bout -> {
            if (watchable.contains(bout)) {
                picking = false;
                tell(listener -> listener.tournamentWatchRequested(bout));
            } else if (bracket.isPlayedHere(bout)) {
                tell(listener -> listener.tournamentBoutChosen(bout));
            }
        });

        watch.setName("tournamentWatch");
        play.setName("tournamentPlay");
        start.setName("tournamentStart");
        back.addActionListener(e -> tell(Listener::tournamentClosed));
        watch.addActionListener(e -> {
            if (watchable.size() == 1) {
                tell(listener -> listener.tournamentWatchRequested(watchable.get(0)));
            } else if (!watchable.isEmpty()) {
                // Several games are being played: the player presses the one to watch in the bracket.
                picking = true;
                showLog(false);
                message.setText(Assets.Texts.get("tournament.pick"));
                bracket.mark(watchable);
            }
        });
        play.addActionListener(e -> tell(Listener::tournamentPlayRequested));
        start.addActionListener(e -> tell(Listener::tournamentStartRequested));
        Assets.Texts.applyOrientation(this);
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(2, 8, 6, 8));
        row.add(new JLabel(Theme.iconOf("icon_ranking", 48)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float side = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        title.setAlignmentX(side);
        line.setFont(Theme.Fonts.baseFont(15, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 0));
        line.setAlignmentX(side);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        pills.setOpaque(false);
        for (ReportParts.Pill pill : rounds) {
            // The pills say which round is being played; they choose nothing.
            pill.setFocusable(false);
            pill.setCursor(Cursor.getDefaultCursor());
            pills.add(pill);
        }
        // The Log pill turns the bracket into the log of the tournament and back.
        pills.add(Box.createHorizontalStrut(10));
        pills.add(logTab);
        row.add(pills, BorderLayout.LINE_START);
        JPanel middle = new JPanel(new BorderLayout());
        middle.setOpaque(false);
        message.setName("tournamentMessage");
        message.setFont(Theme.Fonts.baseFont(13.5f, true));
        message.setForeground(PlayerParts.words());
        message.setHorizontalAlignment(SwingConstants.TRAILING);
        middle.add(message, BorderLayout.CENTER);
        nextHold.setOpaque(false);
        middle.add(nextHold, BorderLayout.LINE_END);
        row.add(middle, BorderLayout.CENTER);
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        keys.setOpaque(false);
        for (Widgets.Button key : new Widgets.Button[]{watch, play, start}) {
            key.setBorder(BorderFactory.createEmptyBorder(6, 20, 7, 20));
            keys.add(key);
        }
        row.add(keys, BorderLayout.LINE_END);
        return row;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the player does on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Turns the body to the log of the tournament, or back to the bracket.
     *
     * @param on {@code true} for the log
     */
    void showLog(boolean on) {
        logTab.setChosen(on);
        ((CardLayout) pages.getLayout()).show(pages, on ? "log" : "bracket");
    }

    /**
     * @return {@code true} while the log shows in place of the bracket
     */
    boolean showsLog() {
        return logTab.isChosen();
    }

    /**
     * Shows the tournament as it stands.
     *
     * @param code      the code of the room
     * @param now       the tournament
     * @param me        the number of the player at this computer
     * @param canStart  {@code true} for the host while the players come in: the Start tournament key shows, and can
     *                  be pressed once two players are in
     * @param canPlay   {@code true} if a game is ready for the player at this computer
     * @param canWatch  the numbers of the games being played that the player at this computer can watch
     * @param note      a line next to the keys, such as how long the player may take to enter; may be blank
     */
    public void show(String code, Tournament.Snapshot now, int me, boolean canStart, boolean canPlay,
                     List<Integer> canWatch, String note) {
        boolean gathering = now.stage() == Tournament.Stage.GATHERING;
        line.setText(gathering
                ? Assets.Texts.get("tournament.lineGathering", code, now.present(), Tournament.SIZE,
                Assets.Texts.level(now.level()))
                : Assets.Texts.get("tournament.line", code, now.present(), Assets.Texts.level(now.level())));
        for (int i = 0; i < rounds.length; i++) {
            rounds[i].setChosen(!gathering && now.round() == i);
        }
        watchable = List.copyOf(canWatch);
        picking = picking && watchable.size() > 1;
        start.setVisible(gathering && canStart);
        start.setEnabled(now.present() >= Tournament.MIN_PLAYERS);
        play.setVisible(!gathering);
        play.setEnabled(canPlay);
        watch.setVisible(!gathering);
        watch.setEnabled(!watchable.isEmpty());
        message.setText(picking ? Assets.Texts.get("tournament.pick") : note == null || note.isBlank() ? " " : note);
        title.setText(Assets.Texts.get("tournament.title").toUpperCase(Locale.ROOT));
        play.setText(Assets.Texts.get("tournament.play"));
        nextHold.removeAll();
        foot.setVisible(false);
        bracket.show(now, false, Tournament.NOBODY);
        bracket.mark(picking ? watchable : List.of());
        log.show(now, me);
        revalidate();
        repaint();
    }

    /**
     * Shows a tournament that is played at this computer, where the games are played one after another: the title
     * and the line under it say so, the next game has the tag Next game, the key reads Play next game, and nobody
     * watches or waits for a host.
     *
     * @param now  the tournament
     * @param next the number of the game that is played next, or -1 when no game is left
     * @param note a line next to the key; may be blank
     */
    public void showLocal(Tournament.Snapshot now, int next, String note) {
        title.setText(Assets.Texts.get("localCup.title").toUpperCase(Locale.ROOT));
        line.setText(Assets.Texts.get("tournament.local.line", now.entrants().size(),
                Assets.Texts.level(now.level())));
        for (int i = 0; i < rounds.length; i++) {
            rounds[i].setChosen(next >= 0 && Tournament.roundOf(next) == i);
        }
        watchable = List.of();
        picking = false;
        start.setVisible(false);
        watch.setVisible(false);
        play.setVisible(true);
        play.setText(Assets.Texts.get("tournament.local.play"));
        play.setEnabled(next >= 0);
        boolean plain = note != null && !note.isBlank();
        message.setText(plain ? note : " ");
        // Who plays next stands on a ribbon beside the key; a note about the last game takes its place.
        nextHold.removeAll();
        nextWords = "";
        if (!plain && next >= 0) {
            Tournament.Bout bout = now.bouts().get(next);
            nextWords = Assets.Texts.get("tournament.local.nextRibbon", now.entrants().get(bout.a()).name(),
                    now.entrants().get(bout.b()).name()).toUpperCase(Locale.ROOT);
            Decor.Ribbon ribbon = new Decor.Ribbon(nextWords, 14f);
            ribbon.setName("tournamentNext");
            nextHold.add(ribbon);
        } else if (!plain) {
            message.setText(now.champion().map(champion -> Assets.Texts.get("tournament.local.note.champion",
                    champion.name())).orElse(" "));
        }
        // Under the bracket: the champion on the big ribbon once the final is won, a small ribbon until then.
        championHold.removeAll();
        championHold.add(now.champion().<JComponent>map(champion -> new Decor.RibbonTitle(
                Assets.Texts.get("tournament.local.championName", champion.name()).toUpperCase(Locale.ROOT), 24f,
                null)).orElseGet(() -> new Decor.Ribbon(Assets.Texts.get("tournament.local.championRibbon")
                .toUpperCase(Locale.ROOT), 16f)));
        quit.setVisible(now.champion().isEmpty() && now.stage() != Tournament.Stage.DONE);
        foot.setVisible(true);
        Assets.Texts.applyOrientation(foot);
        bracket.show(now, true, next);
        bracket.mark(List.of());
        log.show(now, Tournament.NOBODY);
        revalidate();
        repaint();
    }

    /**
     * @param bout the number of a game of the tournament
     * @return its name: Quarter final 1 to 4, Semi final 1 or 2, or The final
     */
    public static String stageName(int bout) {
        return bout == Tournament.FINAL ? Assets.Texts.get("tournament.theFinal")
                : bout < 4 ? Assets.Texts.get("versus.quarter", bout + 1) : Assets.Texts.get("versus.semi", bout - 3);
    }

    /**
     * @param bout the number of a game of the tournament
     * @return the round it belongs to, for the chip of the game screen: Quarter final, Semi final or Final
     */
    public static String roundName(int bout) {
        return Assets.Texts.get(bout == Tournament.FINAL ? "tournament.final" : bout < 4 ? "tournament.quarterFinal"
                : "tournament.semiFinal");
    }

    /**
     * Opens the versus card of a game that was played over the bracket and waits until it is closed.
     *
     * @param now          the tournament
     * @param bout         the number of the game; it has two players and a winner
     * @param recapOffered {@code true} if the game can be looked at again with Game recap
     * @return {@code true} if Game recap was pressed
     */
    public boolean showVersus(Tournament.Snapshot now, int bout, boolean recapOffered) {
        Tournament.Bout game = now.bouts().get(bout);
        Tournament.Entrant first = now.entrants().get(game.a());
        Tournament.Entrant second = now.entrants().get(game.b());
        return VersusCard.show(this, stageName(bout),
                new VersusCard.Side(first.name(), new Color(first.color()), game.homeA(), game.winner() == game.a()),
                new VersusCard.Side(second.name(), new Color(second.color()), game.homeB(),
                        game.winner() == game.b()), recapOffered);
    }

    /**
     * @param bout the number of a game being played
     * @return the words under its card: whose turn it is, who is ahead, and its last big moment (empty if none)
     */
    public List<String> liveOf(int bout) {
        return bracket.liveOf(bout);
    }

    /**
     * @return the lines of the log on its page, each as round, what happened and its detail
     */
    public List<String> logLines() {
        return log.lines();
    }

    /**
     * @return the box Look how you did: its title and its five numbers, each as name and value
     */
    public List<String> summary() {
        return log.summary();
    }

    /**
     * @return the line under the title
     */
    public String headLine() {
        return line.getText();
    }

    /** The words of the ribbon that says who plays next; empty while the bracket shows none. */
    private String nextWords = "";

    /**
     * @return the words of the ribbon that says who plays next, or an empty text while there is no such ribbon
     */
    public String nextWords() {
        return nextWords;
    }

    /**
     * @return the line next to the keys, or an empty text
     */
    public String note() {
        return message.getText().isBlank() ? "" : message.getText();
    }

    /**
     * @return the round whose pill is marked: 0, 1 or 2; -1 while the players come in
     */
    public int markedRound() {
        for (int i = 0; i < rounds.length; i++) {
            if (rounds[i].isChosen()) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @param bout the number of a game
     * @return what its two rows say: a name with the panthers at home, or the words of an empty row
     */
    public List<String> rowsOf(int bout) {
        return bracket.rowsOf(bout);
    }

    /**
     * @return the words of the box under the bracket
     */
    public String championWords() {
        return bracket.championWords();
    }

    /**
     * The bracket, painted to the measures of the concept (1206 by 440) and scaled to the room it has.
     */
    private static final class Bracket extends JComponent {

        private static final double W = 1206;
        private static final double H = 440;
        /** The height at this computer, where the champion stands on a ribbon under the bracket and not in a box. */
        private static final double H_LOCAL = 352;
        private static final double ROW = 34;
        /** Where the card of each of the six games outside the final stands: x and y. */
        private static final double[][] CARD = {{0, 44}, {0, 250}, {1006, 44}, {1006, 250}, {240, 147}, {766, 147}};

        private Tournament.Snapshot now = new Tournament(model.Game.Level.MEDIUM).snapshot();

        /** {@code true} for a tournament played at this computer; then {@link #next} is the game played next. */
        private boolean local;
        private int next = Tournament.NOBODY;
        /** The games marked for picking one to watch, and who is told the pick. */
        private List<Integer> marked = List.of();
        private java.util.function.IntConsumer onPick = bout -> { };
        /** Moves the lines of the big moments while a game is being played. */
        private final Timer mover = new Timer(40, e -> repaint());

        Bracket() {
            // It is painted to its measures and scaled to the room it gets; this size fits a window 720 high.
            setPreferredSize(new Dimension(1000, 366));
            setMinimumSize(new Dimension(820, 300));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    double scale = scale();
                    double x = (e.getX() - (getWidth() - W * scale) / 2) / scale;
                    double y = (e.getY() - (getHeight() - height() * scale) / 2) / scale;
                    for (int bout = 0; bout < Tournament.BOUTS; bout++) {
                        if (placeOf(bout).contains(x, y)) {
                            onPick.accept(bout);
                        }
                    }
                }
            });
        }

        /**
         * A round whose games all have fewer than two players is not drawn: a tournament of four players has no
         * quarter finals, and one of two players has only its final. While the players come in every round shows.
         *
         * @param round 0 for the quarter finals, 1 for the semi finals
         * @return {@code true} if the round is drawn
         */
        private boolean roundShown(int round) {
            if (now.stage() == Tournament.Stage.GATHERING) {
                return true;
            }
            // The semi finals wait for their players while the quarter finals are played, so they show with them.
            for (int bout = 0; bout < Tournament.FINAL; bout++) {
                Tournament.Bout game = now.bouts().get(bout);
                if (Tournament.roundOf(bout) <= round && game.a() != Tournament.NOBODY
                        && game.b() != Tournament.NOBODY) {
                    return true;
                }
            }
            return false;
        }

        /** @return the height of the bracket in its own measures. */
        private double height() {
            return local ? H_LOCAL : H;
        }

        /** @return the room at both sides, in its own measures: at this computer the crowns reach over the cards. */
        private double side() {
            return local ? 14 : 0;
        }

        /** @return how many pixels one of its measures is in the room it has now. */
        private double scale() {
            return Math.min(getWidth() / (W + 2 * side()), getHeight() / height());
        }

        /**
         * @param bout the number of a game
         * @return {@code true} if the game was played at this computer and has a winner, so its versus card can open
         */
        boolean isPlayedHere(int bout) {
            Tournament.Bout game = now.bouts().get(bout);
            return local && game.state() == Tournament.BoutState.DONE && game.winner() != Tournament.NOBODY
                    && game.a() != Tournament.NOBODY && game.b() != Tournament.NOBODY;
        }

        /**
         * Paints the crown of a winner on the corner of its row where reading starts.
         */
        private static void paintCrown(Graphics2D g2, double x, double y, int size) {
            Graphics2D crown = (Graphics2D) g2.create();
            crown.rotate(Math.toRadians(-14), x + size / 2.0, y + size / 2.0);
            Theme.iconOf("icon_ranking", size).paintIcon(null, crown, (int) Math.round(x), (int) Math.round(y));
            crown.dispose();
        }

        /** @return where the card of a game stands in the measures of the bracket. */
        private java.awt.geom.Rectangle2D placeOf(int bout) {
            return bout == Tournament.FINAL ? new java.awt.geom.Rectangle2D.Double(478, 36, 250, 306)
                    : new java.awt.geom.Rectangle2D.Double(CARD[bout][0], CARD[bout][1], 200, 85 + 46);
        }

        void onPick(java.util.function.IntConsumer told) {
            onPick = told;
        }

        void mark(List<Integer> bouts) {
            marked = List.copyOf(bouts);
            setCursor(Cursor.getPredefinedCursor(marked.isEmpty() ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            repaint();
        }

        /**
         * @param shown   the tournament
         * @param atHere  {@code true} for a tournament played at this computer, one game after another
         * @param nextOne at this computer: the game that is played next, or -1
         */
        void show(Tournament.Snapshot shown, boolean atHere, int nextOne) {
            now = shown;
            local = atHere;
            next = nextOne;
            if (shown.playing().isEmpty() || atHere) {
                mover.stop();
            } else if (!mover.isRunning() && isShowing()) {
                mover.start();
            }
            repaint();
        }

        @Override
        public void addNotify() {
            super.addNotify();
            if (!now.playing().isEmpty() && !local) {
                mover.start();
            }
        }

        @Override
        public void removeNotify() {
            mover.stop();
            super.removeNotify();
        }

        /** @return the name of a player in capitals, or an empty text for nobody. */
        private String nameOf(int entrant) {
            return entrant == Tournament.NOBODY ? "" : now.entrants().get(entrant).name();
        }

        /** @return the words of a big moment of the log. */
        private String momentWords(Tournament.Entry entry) {
            return Assets.Texts.get("tournament.moment." + entry.kind().name(), nameOf(entry.who()),
                    nameOf(entry.other()));
        }

        List<String> liveOf(int bout) {
            Tournament.Bout game = now.bouts().get(bout);
            if (game.state() != Tournament.BoutState.PLAYING) {
                return List.of();
            }
            return List.of(game.turn() == Tournament.NOBODY ? "" : Assets.Texts.get("tournament.turn",
                            nameOf(game.turn())),
                    game.ahead() == Tournament.NOBODY ? Assets.Texts.get("tournament.even")
                            : Assets.Texts.get("tournament.ahead", nameOf(game.ahead())),
                    now.lastMoment(bout).map(this::momentWords).orElse(""));
        }

        /**
         * Under the card of a game being played: a chip in the color of the player on turn that says whose turn it
         * is, a chip that says who is ahead, and under them the small line of its last big moment, which moves
         * along when it is longer than its box.
         */
        private void paintLive(Graphics2D g2, int bout, double x, double y, double w, Color ink) {
            List<String> live = liveOf(bout);
            if (live.isEmpty()) {
                return;
            }
            Tournament.Bout game = now.bouts().get(bout);
            Color turnColor = game.turn() == Tournament.NOBODY ? Color.WHITE
                    : Theme.mix(new Color(now.entrants().get(game.turn()).color()), Color.WHITE, 0.3);
            g2.setFont(Theme.Fonts.baseFont(10.5f, true));
            FontMetrics fm = g2.getFontMetrics();
            String[] words = {live.get(0).toUpperCase(Locale.ROOT), live.get(1).toUpperCase(Locale.ROOT)};
            double gap = 5;
            double[] widths = {words[0].isEmpty() ? 0 : fm.stringWidth(words[0]) + 14, fm.stringWidth(words[1]) + 14};
            double total = widths[0] + (widths[0] > 0 ? gap : 0) + widths[1];
            double fit = Math.min(1, w / total);
            double at = x + (w - total * fit) / 2;
            for (int i = 0; i < 2; i++) {
                if (widths[i] == 0) {
                    continue;
                }
                RoundRectangle2D chip = new RoundRectangle2D.Double(at, y, widths[i] * fit, 19, 19, 19);
                g2.setColor(i == 0 ? turnColor : Color.WHITE);
                g2.fill(chip);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(chip);
                Shape clip = g2.getClip();
                g2.clip(chip);
                g2.drawString(words[i], (float) (at + 7 * fit), (float) (y + 9.5 + (fm.getAscent() - fm.getDescent())
                        / 2.0));
                g2.setClip(clip);
                at += widths[i] * fit + gap;
            }
            // The line of the last big moment; a game with no big moment yet has no such line.
            String moment = live.get(2);
            if (moment.isEmpty()) {
                return;
            }
            RoundRectangle2D box = new RoundRectangle2D.Double(x, y + 24, w, 20, 7, 7);
            g2.setColor(Keys.dark() ? new Color(0x3A2F12) : new Color(0xFFF7ED));
            g2.fill(box);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(box);
            String head = Assets.Texts.get("tournament.bigMoment").toUpperCase(Locale.ROOT);
            Font headFont = Theme.Fonts.comicFont(12f, head);
            FontMetrics hm = g2.getFontMetrics(headFont);
            double headWidth = hm.stringWidth(head) + 12;
            g2.setFont(headFont);
            g2.setColor(new Color(0xC2410C));
            g2.drawString(head, (float) (x + 6), (float) (y + 34 + (hm.getAscent() - hm.getDescent()) / 2.0));
            if (!moment.isEmpty()) {
                g2.setFont(Theme.Fonts.baseFont(10.5f, true));
                FontMetrics mm = g2.getFontMetrics();
                double room = w - headWidth - 6;
                double wide = mm.stringWidth(moment);
                double shift = 0;
                if (wide > room) {
                    // A line longer than its box moves along, from its start to its end and around again.
                    double way = wide + 30;
                    shift = (System.currentTimeMillis() / 28.0) % way;
                }
                Shape clip = g2.getClip();
                g2.clip(new java.awt.geom.Rectangle2D.Double(x + headWidth, y + 25, room, 18));
                g2.setColor(Keys.dark() ? Color.WHITE : INK);
                float baseline = (float) (y + 34 + (mm.getAscent() - mm.getDescent()) / 2.0);
                g2.drawString(moment, (float) (x + headWidth - shift), baseline);
                if (wide > room) {
                    g2.drawString(moment, (float) (x + headWidth - shift + wide + 30), baseline);
                }
                g2.setClip(clip);
            }
        }

        /** One row of a game as it is shown. */
        private record Row(String words, Color color, boolean faded, boolean winner, int home, boolean empty) {
        }

        private Row row(int bout, boolean first) {
            Tournament.Bout game = now.bouts().get(bout);
            int who = first ? game.a() : game.b();
            if (who == Tournament.NOBODY) {
                boolean gathering = now.stage() == Tournament.Stage.GATHERING;
                String key = bout < 4 ? (gathering ? "tournament.waitingPlayer" : "tournament.freePass")
                        : game.state() == Tournament.BoutState.DONE || feederDone(bout, first)
                        ? "tournament.freePass" : "tournament.waitingWinner";
                return new Row(Assets.Texts.get(key), Color.GRAY, false, false, 0, true);
            }
            Tournament.Entrant entrant = now.entrants().get(who);
            boolean done = game.state() == Tournament.BoutState.DONE;
            boolean won = done && game.winner() == who;
            return new Row(entrant.name().toUpperCase(Locale.ROOT), new Color(entrant.color()),
                    done && !won || !done && entrant.left(), won, first ? game.homeA() : game.homeB(), false);
        }

        /** @return {@code true} if the game that feeds this place of a later game is decided (with nobody left). */
        private boolean feederDone(int bout, boolean first) {
            int feeder = (bout - 4) * 2 + (first ? 0 : 1);
            return now.bouts().get(feeder).state() == Tournament.BoutState.DONE;
        }

        List<String> rowsOf(int bout) {
            List<String> rows = new ArrayList<>();
            for (boolean first : new boolean[]{true, false}) {
                Row row = row(bout, first);
                rows.add(row.empty() ? row.words() : row.words() + " " + row.home());
            }
            return rows;
        }

        String championWords() {
            if (local) {
                // A tournament at this computer is played for the honor: the server gives no prize.
                return now.champion().map(champion -> Assets.Texts.get("tournament.local.championIs",
                        champion.name())).orElse(Assets.Texts.get("tournament.local.championGets"));
            }
            return now.champion().map(champion -> Assets.Texts.get("tournament.championIs", champion.name(),
                    Tournament.CHAMPION_COINS)).orElse(Assets.Texts.get("tournament.championGets",
                    Tournament.CHAMPION_COINS));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            double scale = scale();
            g2.translate((getWidth() - W * scale) / 2, (getHeight() - height() * scale) / 2);
            g2.scale(scale, scale);
            boolean dark = Keys.dark();
            Color ink = dark ? new Color(0xE9E6FA) : INK;

            // The names of the rounds over the columns.
            String quarter = Assets.Texts.get("tournament.quarterFinals").toUpperCase(Locale.ROOT);
            String semi = Assets.Texts.get("tournament.semiFinal").toUpperCase(Locale.ROOT);
            g2.setColor(dark ? new Color(0xC4B5FD) : new Color(0x7C3AED));
            for (double[] head : new double[][]{{0, 0}, {240, 1}, {766, 1}, {1006, 0}}) {
                if (!roundShown((int) head[1])) {
                    continue;
                }
                String words = head[1] == 0 ? quarter : semi;
                g2.setFont(Theme.Fonts.comicFont(18f, words).deriveFont(Font.ITALIC));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(words, (float) (head[0] + (200 - fm.stringWidth(words)) / 2.0), 20f);
            }

            // The lines that lead the winners on.
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            // The first eight lines lead from the quarter finals to the semi finals, the last two to the final.
            double[][] lines = {{200, 87.5, 219.5, 87.5}, {200, 293.5, 219.5, 293.5},
                    {219.5, 87.5, 219.5, 293.5}, {219.5, 190.5, 240, 190.5}, {986.5, 87.5, 1006, 87.5},
                    {986.5, 293.5, 1006, 293.5}, {986.5, 87.5, 986.5, 293.5}, {966, 190.5, 986.5, 190.5},
                    {440, 190.5, 478, 190.5}, {728, 190.5, 766, 190.5}};
            for (int i = 0; i < lines.length; i++) {
                if (roundShown(i < 8 ? 0 : 1)) {
                    double[] l = lines[i];
                    g2.draw(new Line2D.Double(l[0], l[1], l[2], l[3]));
                }
            }

            for (int bout = 0; bout < CARD.length; bout++) {
                if (roundShown(Tournament.roundOf(bout))) {
                    paintCard(g2, bout, CARD[bout][0], CARD[bout][1], ink, dark);
                }
            }
            paintFinal(g2, ink, dark);
            if (!local) {
                paintChampionBox(g2, ink, dark);
            }
            g2.dispose();
        }

        private void paintCard(Graphics2D g2, int bout, double x, double y, Color ink, boolean dark) {
            boolean playing = isMarkedPlaying(bout);
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, 200, 85, 12, 12);
            g2.setColor(playing ? PINK : ink);
            g2.fill(new RoundRectangle2D.Double(x, y + 3, 200, 85, 12, 12));
            g2.setColor(dark ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(playing ? PINK : ink);
            g2.setStroke(new BasicStroke(playing ? 3f : 2f));
            g2.draw(face);
            paintRow(g2, row(bout, true), x + 6, y + 6, 188, ink, dark);
            paintRow(g2, row(bout, false), x + 6, y + 6 + ROW + 5, 188, ink, dark);
            if (local && now.bouts().get(bout).state() == Tournament.BoutState.DONE) {
                // At this computer the winner of every game that was played wears a crown.
                if (row(bout, true).winner()) {
                    paintCrown(g2, x - 8, y - 12, 30);
                } else if (row(bout, false).winner()) {
                    paintCrown(g2, x - 8, y + ROW - 7, 30);
                }
            }
            if (playing) {
                paintPlayingTag(g2, x + 10, y - 11);
                if (!local) {
                    paintLive(g2, bout, x, y + 91, 200, ink);
                }
            }
            if (marked.contains(bout)) {
                // A game that can be picked for watching: a pink ring around its card.
                g2.setColor(PINK);
                g2.setStroke(new BasicStroke(4f));
                g2.draw(new RoundRectangle2D.Double(x - 5, y - 5, 210, 95, 16, 16));
            }
        }

        /**
         * @return {@code true} if the card of the game is marked: a game being played online, or the game that is
         *         played next at this computer
         */
        private boolean isMarkedPlaying(int bout) {
            return local ? bout == next : now.bouts().get(bout).state() == Tournament.BoutState.PLAYING;
        }

        private void paintPlayingTag(Graphics2D g2, double x, double y) {
            String words = Assets.Texts.get(local ? "tournament.local.next" : "tournament.playingNow")
                    .toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(12f, words));
            FontMetrics fm = g2.getFontMetrics();
            double w = fm.stringWidth(words) + 20;
            RoundRectangle2D tag = new RoundRectangle2D.Double(x, y, w, 20, 20, 20);
            g2.setColor(PINK);
            g2.fill(tag);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(tag);
            g2.setColor(Color.WHITE);
            g2.drawString(words, (float) (x + 10), (float) (y + 10 + (fm.getAscent() - fm.getDescent()) / 2.0));
        }

        private void paintRow(Graphics2D g2, Row row, double x, double y, double w, Color ink, boolean dark) {
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, w, ROW, 8, 8);
            if (row.empty()) {
                g2.setColor(dark ? new Color(0x34314D) : new Color(0xFAF9FD));
                g2.fill(face);
                g2.setColor(new Color(0xA9A3C6));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                        new float[]{6f, 4f}, 0f));
                g2.draw(face);
                g2.setFont(Theme.Fonts.baseFont(11f, true));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(row.words(), (float) (x + (w - fm.stringWidth(row.words())) / 2),
                        (float) (y + ROW / 2 + (fm.getAscent() - fm.getDescent()) / 2.0));
                return;
            }
            Composite before = g2.getComposite();
            if (row.faded()) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
            }
            Color deep = Theme.mix(row.color(), Color.BLACK, 0.72);
            // Only the edge of the shadow under the row, so a faded row stays light.
            java.awt.geom.Area shadow = new java.awt.geom.Area(new RoundRectangle2D.Double(x, y + 2, w, ROW, 8, 8));
            shadow.subtract(new java.awt.geom.Area(face));
            g2.setColor(deep);
            g2.fill(shadow);
            g2.setColor(Theme.mix(row.color(), dark ? new Color(0x2A2740) : Color.WHITE, 0.2));
            g2.fill(face);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            Theme.Panther.paintAvatar(g2, x + 4 + 12, y + ROW / 2, 24, row.color(), 0);
            // The panthers at home, in a circle: in the color of the player for the winner.
            double cx = x + w - 6 - 11;
            Ellipse2D circle = new Ellipse2D.Double(cx - 11, y + ROW / 2 - 11, 22, 22);
            g2.setColor(row.winner() ? deep : Color.WHITE);
            g2.fill(circle);
            g2.setColor(INK);
            g2.draw(circle);
            String count = String.valueOf(row.home());
            g2.setFont(Theme.Fonts.comicFont(13f, count));
            FontMetrics cm = g2.getFontMetrics();
            g2.setColor(row.winner() ? Color.WHITE : INK);
            g2.drawString(count, (float) (cx - cm.stringWidth(count) / 2.0),
                    (float) (y + ROW / 2 + (cm.getAscent() - cm.getDescent()) / 2.0 + 0.5));
            g2.setColor(dark ? Color.WHITE : INK);
            g2.setFont(Theme.Fonts.comicFont(17f, row.words()).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            Shape clip = g2.getClip();
            g2.clip(new java.awt.geom.Rectangle2D.Double(x + 34, y, w - 34 - 32, ROW));
            g2.drawString(row.words(), (float) (x + 35), (float) (y + ROW / 2
                    + (fm.getAscent() - fm.getDescent()) / 2.0 + 1));
            g2.setClip(clip);
            g2.setComposite(before);
        }

        private void paintFinal(Graphics2D g2, Color ink, boolean dark) {
            double x = 478;
            double y = 36;
            boolean playing = isMarkedPlaying(Tournament.FINAL);
            g2.setColor(new Color(0xB45309));
            g2.fill(new RoundRectangle2D.Double(x, y + 5, 250, 306, 16, 16));
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, 250, 306, 16, 16);
            g2.setPaint(new GradientPaint(0, (float) y, new Color(0xFFFBEB), 0, (float) (y + 306),
                    new Color(0xFDE68A)));
            g2.fill(face);
            g2.setColor(playing ? PINK : INK);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(face);
            // THE FINAL in white comic letters with an ink edge.
            String words = Assets.Texts.get("tournament.theFinal").toUpperCase(Locale.ROOT);
            Font font = Theme.Fonts.comicFont(30f, words).deriveFont(Font.ITALIC);
            // Laid out as a line of text, so the letters of Hebrew and Arabic stand in their order and join.
            java.awt.font.TextLayout line = new java.awt.font.TextLayout(words, font, g2.getFontRenderContext());
            double width = line.getAdvance();
            Shape letters = line.getOutline(AffineTransform.getTranslateInstance(x + (250 - width) / 2, y + 44));
            g2.setColor(INK);
            g2.fill(AffineTransform.getTranslateInstance(3, 4).createTransformedShape(letters));
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(letters);
            g2.setColor(Color.WHITE);
            g2.fill(letters);
            // The golden panther the champion gets. Once the final is won at this computer it stands a little
            // smaller and wears the crown over its head, so the head stays whole.
            boolean crowned = local && now.champion().isPresent();
            double tall = crowned ? 84 : 104;
            Theme.Panther.paintStatue(g2, x + 125, y + 56 + 108, tall, new Color(0xFFD23F), 0, 0);
            if (crowned) {
                Theme.iconOf("icon_ranking", 34).paintIcon(null, g2, (int) Math.round(x + 125 - 17),
                        (int) Math.round(y + 56 + 108 - tall - 26));
            }
            double rows = y + 306 - 14 - 2 * ROW - 5 - 46;
            paintRow(g2, row(Tournament.FINAL, true), x + 14, rows, 222, ink, false);
            paintRow(g2, row(Tournament.FINAL, false), x + 14, rows + ROW + 5, 222, ink, false);
            if (crowned) {
                paintCrown(g2, x + 2, rows + (row(Tournament.FINAL, true).winner() ? -14 : ROW - 9), 30);
            }
            if (playing) {
                paintPlayingTag(g2, x + 18, rows - 24);
                if (!local) {
                    paintLive(g2, Tournament.FINAL, x + 14, rows + 2 * ROW + 9, 222, ink);
                }
            }
            if (marked.contains(Tournament.FINAL)) {
                g2.setColor(PINK);
                g2.setStroke(new BasicStroke(4f));
                g2.draw(new RoundRectangle2D.Double(x - 5, y - 5, 260, 316, 20, 20));
            }
        }

        private void paintChampionBox(Graphics2D g2, Color ink, boolean dark) {
            double x = 240;
            double y = 360;
            g2.setColor(new Color(0xB45309));
            g2.fill(new RoundRectangle2D.Double(x, y + 4, 726, 72, 12, 12));
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, 726, 72, 12, 12);
            g2.setColor(dark ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            String head = Assets.Texts.get("tournament.theChampion").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(22f, head).deriveFont(Font.ITALIC));
            FontMetrics hm = g2.getFontMetrics();
            g2.setColor(dark ? new Color(0xFBBF24) : new Color(0xB45309));
            g2.drawString(head, (float) (x + 18), (float) (y + 36 + (hm.getAscent() - hm.getDescent()) / 2.0));
            double left = x + 18 + hm.stringWidth(head) + 14;
            g2.setFont(Theme.Fonts.baseFont(13f, true));
            g2.setColor(ink);
            FontMetrics fm = g2.getFontMetrics();
            // The words wrap in the room right of the head, on up to three lines.
            List<String> lines = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (String word : championWords().split(" ")) {
                String tried = current.isEmpty() ? word : current + " " + word;
                if (fm.stringWidth(tried) > x + 726 - 18 - left && !current.isEmpty()) {
                    lines.add(current.toString());
                    current = new StringBuilder(word);
                } else {
                    current = new StringBuilder(tried);
                }
            }
            lines.add(current.toString());
            double top = y + 36 - lines.size() * fm.getHeight() / 2.0 + fm.getAscent();
            for (int i = 0; i < lines.size(); i++) {
                g2.drawString(lines.get(i), (float) left, (float) (top + i * fm.getHeight()));
            }
        }
    }

    /**
     * What the number next to a name means, at this computer: a sample of the circle with a number, then the words.
     */
    private static final class HomeLegend extends JLabel {

        private final String words = Assets.Texts.get("tournament.local.legend");

        HomeLegend() {
            // The label carries the words for a screen reader; the sample and the words are painted here.
            super(Assets.Texts.get("tournament.local.legend"));
            setFont(Theme.Fonts.baseFont(13f, true));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(words) + 30 + 26, 30);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double cx = ltr ? 15 : getWidth() - 15;
            Ellipse2D circle = new Ellipse2D.Double(cx - 11, 4, 22, 22);
            g2.setColor(new Color(0xC2410C));
            g2.fill(circle);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(circle);
            String sample = "4";
            g2.setFont(Theme.Fonts.comicFont(13f, sample));
            FontMetrics cm = g2.getFontMetrics();
            g2.setColor(Color.WHITE);
            g2.drawString(sample, (float) (cx - cm.stringWidth(sample) / 2.0),
                    (float) (15 + (cm.getAscent() - cm.getDescent()) / 2.0 + 0.5));
            g2.setFont(getFont());
            g2.setColor(PlayerParts.words());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(words, ltr ? 34 : getWidth() - 34 - fm.stringWidth(words),
                    15 + (fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    /**
     * The log of the tournament: on one side What happened so far, seven lines a page (who beat whom, who moved on
     * without a game, the big moments of the games, the champion), each with the round it happened in; on the other
     * side the box Look how you did, with the numbers of the player at this computer.
     */
    private static final class LogView extends JPanel {

        /** How many lines of the log one page shows. */
        static final int LINES_A_PAGE = 7;

        private final JPanel rows = new JPanel(new GridLayout(LINES_A_PAGE, 1, 0, 0));
        private final PlayerParts.Pager pager = new PlayerParts.Pager();
        private final JLabel title = new JLabel(" ");
        private final JLabel[] values = new JLabel[5];
        /** The side of the box Look how you did. */
        private final JPanel right = new JPanel(new BorderLayout());
        private final List<String[]> lines = new ArrayList<>();
        private int shownLines = -1;

        LogView() {
            super(new BorderLayout(24, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 10, 0, 10));
            JPanel left = new JPanel(new BorderLayout(0, 4));
            left.setOpaque(false);
            left.add(PlayerParts.comic(Assets.Texts.get("tournament.log.title"), 22f, PlayerParts.PURPLE),
                    BorderLayout.NORTH);
            rows.setOpaque(false);
            left.add(rows, BorderLayout.CENTER);
            JPanel foot = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            foot.setOpaque(false);
            foot.add(pager);
            left.add(foot, BorderLayout.SOUTH);
            add(left, BorderLayout.CENTER);

            JPanel box = new JPanel(new GridBagLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(INK);
                    g2.fill(new RoundRectangle2D.Double(4.5, 4.5, getWidth() - 6, getHeight() - 6, 14, 14));
                    RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 6, getHeight() - 6, 14,
                            14);
                    g2.setColor(Keys.dark() ? new Color(0x2A2740) : new Color(0xFAF5FF));
                    g2.fill(face);
                    g2.setColor(INK);
                    g2.setStroke(new BasicStroke(2.5f));
                    g2.draw(face);
                    g2.dispose();
                }
            };
            box.setOpaque(false);
            box.setBorder(BorderFactory.createEmptyBorder(12, 16, 18, 20));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = 2;
            c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(0, 0, 6, 0);
            title.setForeground(Theme.text());
            box.add(title, c);
            String[] names = {"won", "home", "captures", "right", "now"};
            c.gridwidth = 1;
            for (int i = 0; i < names.length; i++) {
                c.gridy++;
                c.gridx = 0;
                c.weightx = 1;
                c.insets = new Insets(5, 0, 5, 30);
                box.add(PlayerParts.label(Assets.Texts.get("tournament.you." + names[i]), 14.5f, true,
                        Theme.text()), c);
                values[i] = new JLabel(" ");
                values[i].setForeground(PlayerParts.PURPLE);
                c.gridx = 1;
                c.weightx = 0;
                c.anchor = GridBagConstraints.LINE_END;
                c.insets = new Insets(5, 0, 5, 0);
                box.add(values[i], c);
                c.anchor = GridBagConstraints.LINE_START;
            }
            right.setOpaque(false);
            right.add(box, BorderLayout.NORTH);
            add(right, BorderLayout.LINE_END);
            pager.setOnTurn(this::fill);
        }

        void show(Tournament.Snapshot now, int me) {
            lines.clear();
            for (Tournament.Entry entry : now.log()) {
                String who = name(now, entry.who());
                String other = name(now, entry.other());
                String round = Assets.Texts.get(switch (Tournament.roundOf(entry.bout())) {
                    case 0 -> "tournament.quarterFinal";
                    case 1 -> "tournament.semiFinal";
                    default -> "tournament.final";
                });
                String what = entry.kind().isMoment()
                        ? Assets.Texts.get("tournament.moment." + entry.kind().name(), who, other)
                        : Assets.Texts.get("tournament.log." + entry.kind().name(), who, other);
                String detail = entry.kind().isMoment() ? Assets.Texts.get("tournament.log.round", entry.number())
                        : entry.kind() == Tournament.Happening.BEAT ? Assets.Texts.get("tournament.log.homes",
                        entry.number() / 10, entry.number() % 10) : "";
                lines.add(new String[]{round, what, detail, String.valueOf(Tournament.roundOf(entry.bout()))});
            }
            if (lines.size() != shownLines) {
                // New lines: the page with the newest of them shows.
                shownLines = lines.size();
                pager.setPages((lines.size() + LINES_A_PAGE - 1) / LINES_A_PAGE);
                while (pager.page() < (lines.size() - 1) / LINES_A_PAGE) {
                    pager.next().doClick();
                }
            }
            fill();
            // The box is about the player at this computer; a tournament of several players at one computer has none.
            right.setVisible(me != Tournament.NOBODY);
            String player = name(now, me);
            String heading = Assets.Texts.get("tournament.you.title", player).toUpperCase(Locale.ROOT);
            title.setText(heading);
            title.setFont(Theme.Fonts.comicFont(22f, heading));
            Tournament.Answers answers = now.answersOf(me);
            values[0].setText(String.valueOf(now.gamesWon(me)));
            values[1].setText(String.valueOf(now.pantherHomes(me)));
            values[2].setText(String.valueOf(now.captures(me)));
            values[3].setText(Assets.Texts.get("tournament.you.rightOf", answers.right(), answers.asked()));
            values[4].setText(nowOf(now, me));
            for (JLabel value : values) {
                value.setFont(Theme.Fonts.comicFont(19f, value.getText()));
            }
        }

        /** @return where the player stands in the tournament now. */
        private static String nowOf(Tournament.Snapshot now, int me) {
            if (now.stage() == Tournament.Stage.GATHERING) {
                return Assets.Texts.get("tournament.you.gathering");
            }
            if (now.stage() == Tournament.Stage.DONE && now.bouts().get(Tournament.FINAL).winner() == me) {
                return Assets.Texts.get("tournament.you.champion");
            }
            int playing = now.boutOf(me);
            if (playing >= 0) {
                return Assets.Texts.get("tournament.you.in." + Tournament.roundOf(playing));
            }
            boolean lost = now.bouts().stream().anyMatch(bout -> bout.state() == Tournament.BoutState.DONE
                    && bout.has(me) && bout.winner() != me);
            boolean left = me >= 0 && me < now.entrants().size() && now.entrants().get(me).left();
            return Assets.Texts.get(lost || left || now.stage() == Tournament.Stage.DONE ? "tournament.you.out"
                    : "tournament.you.waiting");
        }

        private static String name(Tournament.Snapshot now, int entrant) {
            return entrant < 0 || entrant >= now.entrants().size() ? "" : now.entrants().get(entrant).name();
        }

        private void fill() {
            rows.removeAll();
            int from = pager.page() * LINES_A_PAGE;
            for (int i = from; i < Math.min(lines.size(), from + LINES_A_PAGE); i++) {
                rows.add(new Line(lines.get(i)));
            }
            if (lines.isEmpty()) {
                rows.add(PlayerParts.label(Assets.Texts.get("tournament.log.none"), 14f, true, Theme.textMuted()));
            }
            for (int i = rows.getComponentCount(); i < LINES_A_PAGE; i++) {
                rows.add(Box.createGlue());
            }
            rows.applyComponentOrientation(Assets.Texts.orientation());
            rows.revalidate();
            rows.repaint();
        }

        List<String> lines() {
            List<String> shown = new ArrayList<>();
            int from = pager.page() * LINES_A_PAGE;
            for (int i = from; i < Math.min(lines.size(), from + LINES_A_PAGE); i++) {
                String[] line = lines.get(i);
                shown.add(line[0] + " | " + line[1] + (line[2].isEmpty() ? "" : " | " + line[2]));
            }
            return shown;
        }

        List<String> summary() {
            List<String> all = new ArrayList<>(List.of(title.getText()));
            for (JLabel value : values) {
                all.add(value.getText());
            }
            return all;
        }

        /**
         * One line of the log: the chip of its round, what happened, and its detail at the far end, on a thin line.
         */
        private static final class Line extends JComponent {

            private static final Color[] ROUND_COLORS = {new Color(0xE9D5FF), new Color(0xFBCFE8),
                    new Color(0xFDE68A)};
            private final String[] line;

            Line(String[] line) {
                this.line = line;
                setPreferredSize(new Dimension(520, 36));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean ltr = getComponentOrientation().isLeftToRight();
                int w = getWidth();
                int h = getHeight();
                double cy = (h - 2) / 2.0;
                // The chip of the round where reading starts.
                String round = line[0].toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.baseFont(11.5f, true));
                FontMetrics rm = g2.getFontMetrics();
                double chipWidth = Math.max(124, rm.stringWidth(round) + 20);
                double chipX = ltr ? 0 : w - chipWidth;
                RoundRectangle2D chip = new RoundRectangle2D.Double(chipX + 1, cy - 12, chipWidth - 2, 24, 24, 24);
                g2.setColor(ROUND_COLORS[Integer.parseInt(line[3])]);
                g2.fill(chip);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(chip);
                g2.drawString(round, (float) (chipX + (chipWidth - rm.stringWidth(round)) / 2),
                        (float) (cy + (rm.getAscent() - rm.getDescent()) / 2.0));
                // The detail at the far end, then what happened in the room between them.
                g2.setFont(Theme.Fonts.baseFont(12.5f, false));
                FontMetrics dm = g2.getFontMetrics();
                double detailWidth = line[2].isEmpty() ? 0 : dm.stringWidth(line[2]) + 12;
                g2.setColor(Theme.textMuted());
                if (!line[2].isEmpty()) {
                    g2.drawString(line[2], (float) (ltr ? w - detailWidth + 12 : 0),
                            (float) (cy + (dm.getAscent() - dm.getDescent()) / 2.0));
                }
                g2.setFont(Theme.Fonts.baseFont(14.5f, true));
                g2.setColor(Theme.text());
                double room = w - chipWidth - 12 - detailWidth;
                ReportParts.text(g2, line[1], ltr ? chipWidth + 12 : detailWidth, cy + (g2.getFontMetrics().getAscent()
                        - g2.getFontMetrics().getDescent()) / 2.0, room, ltr);
                g2.setColor(Keys.dark() ? new Color(0x3F3A5C) : new Color(0xE5E0F5));
                g2.fillRect(0, h - 2, w, 2);
                g2.dispose();
            }
        }
    }
}
