package view;

import model.Game;
import model.Player;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Game recap screen, opened from the victory screen: only the big moments of the match, one after the other. On
 * the left each moment plays over a picture of the game screen, with previous, pause and next under it; on the right
 * the moments stand as a list, and a press on one of them plays it. Nothing is dragged: a long list turns its page
 * with the moment that plays.
 */
public final class RecapPanel extends Widgets.Background {

    /**
     * Receives what the player does on the recap screen.
     */
    public interface Listener {

        /**
         * Back, or Back to the results, was pressed.
         */
        void recapClosed();
    }

    /** How many moments stand in the list at once. */
    static final int PER_PAGE = 5;
    /** How long the screen rests on a moment after it played, before the next one starts. */
    private static final int REST_MILLIS = 900;

    private static final Color INK = new Color(0x1B1838);
    /** The color of the moment that plays: its frame, its shadow, its tag and its dot. */
    static Color nowPink = new Color(0xF9A8D4);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.Button results = new Widgets.Button(Assets.Texts.get("recap.results"), Theme.Brand.BLUE, true);
    private final JLabel line = new JLabel(" ");
    private final Chip count = new Chip(true);
    private final Chip rounds = new Chip(false);
    private final Stage stage = new Stage();
    private final RoundKey previous = new RoundKey(RoundKey.PREVIOUS);
    private final RoundKey pause = new RoundKey(RoundKey.PAUSE);
    private final RoundKey next = new RoundKey(RoundKey.NEXT);
    private final JLabel place = new JLabel(" ");
    private final Dots dots = new Dots();
    private final JPanel list = new JPanel(new GridLayout(PER_PAGE, 1, 0, 6));
    private final List<Game.BigMoment> moments = new ArrayList<>();
    private Game.Level level = Game.Level.EASY;
    private BufferedImage backdrop;
    private int current;
    private boolean playing = true;
    private long startedNanos;
    private Listener listener;
    /** Plays the moments: redraws the stage, and goes on to the next moment when one is over. */
    private final Timer clock = new Timer(16, e -> tick());

    /**
     * Builds the screen; {@link #showRecap} fills it.
     */
    public RecapPanel() {
        // The margins are small enough for the whole screen to fit a window 720 high without a scroll bar.
        super(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(18, 26, 10, 26));

        JPanel north = new JPanel(new BorderLayout(0, 6));
        north.setOpaque(false);
        north.add(Widgets.PageLayout.backRow(back), BorderLayout.NORTH);
        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        card.add(toolsRow(), BorderLayout.CENTER);
        JPanel room = new JPanel(new BorderLayout());
        room.setOpaque(false);
        room.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, Widgets.CORNER_ROOM));
        room.add(card);
        north.add(room, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        JPanel body = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(10, 16, 10, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0.58;
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(0, 0, 0, 22);
        JPanel left = new JPanel(new BorderLayout(0, 10));
        left.setOpaque(false);
        left.add(stage, BorderLayout.CENTER);
        left.add(controls(), BorderLayout.SOUTH);
        body.add(left, c);
        c.gridx = 1;
        c.weightx = 0.42;
        c.insets = new Insets(0, 0, 0, 0);
        list.setOpaque(false);
        JPanel listTop = new JPanel(new BorderLayout());
        listTop.setOpaque(false);
        listTop.add(list, BorderLayout.NORTH);
        body.add(listTop, c);
        add(body, BorderLayout.CENTER);

        back.addActionListener(e -> close());
        results.addActionListener(e -> close());
        previous.addActionListener(e -> play(current - 1));
        next.addActionListener(e -> play(current + 1));
        pause.addActionListener(e -> setPlaying(!playing));
        Assets.Texts.applyOrientation(this);
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(2, 8, 6, 8));
        row.add(new JLabel(Theme.iconOf("icon_history", 50)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("recap.title").toUpperCase(Locale.ROOT), 36f);
        title.setAlignmentX(start);
        line.setFont(Theme.Fonts.baseFont(16, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(4, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 12, 0));
        chips.setOpaque(false);
        chips.add(count);
        chips.add(rounds);
        row.add(chips, BorderLayout.LINE_START);
        results.setGradient(Theme.Brand.BLUE, Theme.Brand.CYAN);
        results.setFont(Theme.Fonts.baseFont(18, true));
        results.setBorder(BorderFactory.createEmptyBorder(7, 22, 7, 22));
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.setOpaque(false);
        end.add(results);
        row.add(end, BorderLayout.LINE_END);
        return row;
    }

    private JPanel controls() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        row.setOpaque(false);
        place.setFont(Theme.Fonts.baseFont(15, true));
        place.setForeground(Theme.text());
        place.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 6));
        row.add(previous);
        row.add(pause);
        row.add(next);
        row.add(place);
        row.add(dots);
        return row;
    }

    /**
     * @param listener receives what the player does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void close() {
        stop();
        if (listener != null) {
            listener.recapClosed();
        }
    }

    /**
     * Shows the recap of a match and starts to play its first moment.
     *
     * @param game     the match
     * @param label    the number of the game as it is shown, or {@code null} for a game without a number
     * @param backdrop a picture of the game screen for the moments to play over, or {@code null} for a plain dark one
     */
    public void showRecap(Game.State game, String label, BufferedImage backdrop) {
        showRecap(game, game.bigMoments(), label, backdrop);
    }

    /**
     * Shows some of the big moments of a match, such as those of a recording, and starts to play the first.
     *
     * @param game     the match
     * @param chosen   the big moments to play, in their order
     * @param label    the number of the game as it is shown, or {@code null} for a game without a number
     * @param backdrop a picture of the game screen for the moments to play over, or {@code null} for a plain dark one
     */
    public void showRecap(Game.State game, List<Game.BigMoment> chosen, String label, BufferedImage backdrop) {
        moments.clear();
        moments.addAll(chosen);
        level = game.level();
        this.backdrop = backdrop;
        String levelName = Assets.Texts.level(level);
        line.setText(label == null ? Assets.Texts.get("recap.lineNoNumber", levelName, game.players().size())
                : Assets.Texts.get("recap.line", label, levelName, game.players().size()));
        count.setText(Assets.Texts.get(moments.size() == 1 ? "recap.countOne" : "recap.count", moments.size()));
        rounds.setText(Assets.Texts.get("recap.round", moments.isEmpty() ? game.round() : moments.get(0).round(),
                game.round()));
        dots.setCount(moments.size());
        playing = true;
        play(0);
        clock.start();
    }

    /**
     * @param words what the key at the end of the top card says: Back to the results after a match, or where else
     *              Back leads
     */
    public void setBackWords(String words) {
        results.setText(words);
    }

    /**
     * Stops playing; the screen is left.
     */
    public void stop() {
        clock.stop();
    }

    /**
     * Plays the moment with the given number from its start; a number outside the list is brought back into it.
     */
    void play(int index) {
        if (moments.isEmpty()) {
            current = 0;
            refresh();
            return;
        }
        current = Math.max(0, Math.min(moments.size() - 1, index));
        startedNanos = System.nanoTime();
        refresh();
    }

    private void setPlaying(boolean on) {
        playing = on;
        if (on) {
            // Going on plays the moment on screen once more from its start.
            startedNanos = System.nanoTime();
        }
        pause.setKind(on ? RoundKey.PAUSE : RoundKey.PLAY);
        pause.setToolTipText(Assets.Texts.get(on ? "recap.pause" : "recap.play"));
        pause.getAccessibleContext().setAccessibleName(pause.getToolTipText());
        stage.repaint();
    }

    private void tick() {
        if (moments.isEmpty()) {
            return;
        }
        if (playing) {
            double elapsed = (System.nanoTime() - startedNanos) / 1e6;
            if (elapsed >= kindOf(moments.get(current)).millis() + REST_MILLIS) {
                if (current < moments.size() - 1) {
                    play(current + 1);
                } else {
                    // The last moment was played: the recap rests on it.
                    setPlaying(false);
                }
            }
        }
        stage.repaint();
    }

    private void refresh() {
        Game.BigMoment moment = moments.isEmpty() ? null : moments.get(current);
        place.setText(moments.isEmpty() ? Assets.Texts.get("recap.none")
                : Assets.Texts.get("recap.place", current + 1, moments.size()));
        if (moment != null) {
            rounds.setText(Assets.Texts.get("recap.round", moment.round(),
                    moments.get(moments.size() - 1).round()));
        }
        dots.setCurrent(current);
        previous.setEnabled(current > 0);
        next.setEnabled(current < moments.size() - 1);
        pause.setEnabled(!moments.isEmpty());
        setPlaying(playing);
        // The page of the list that holds the moment on screen.
        list.removeAll();
        int first = current / PER_PAGE * PER_PAGE;
        for (int i = first; i < Math.min(moments.size(), first + PER_PAGE); i++) {
            int index = i;
            MomentCard card = new MomentCard(moments.get(i), i == current);
            card.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    playing = true;
                    play(index);
                }
            });
            list.add(card);
        }
        for (int i = list.getComponentCount(); i < PER_PAGE; i++) {
            list.add(Box.createGlue());
        }
        list.revalidate();
        list.repaint();
        stage.repaint();
        Game.BigMoment said = moment;
        if (said != null) {
            Speech.say(() -> title(said) + ". " + lineOf(said));
        }
    }

    // ------------------------------------------------------------------ what a moment says

    /**
     * @param moment a big moment
     * @return its big comic words
     */
    static String title(Game.BigMoment moment) {
        return switch (moment.kind()) {
            case FIRST_BLOOD -> Assets.Texts.get("moment.firstBlood");
            case EATEN -> Assets.Texts.get("moment.eaten");
            case HOME -> Assets.Texts.get("moment.home");
            case THREE_SIXES -> Assets.Texts.get("moment.threeSixes");
            case OUT -> Assets.Texts.get("elimination.outWord") + "!";
            case VICTORY -> Assets.Texts.get("over.victory");
        };
    }

    /**
     * @param moment a big moment
     * @return the sentence under its words
     */
    String lineOf(Game.BigMoment moment) {
        String name = moment.player().name();
        return switch (moment.kind()) {
            case FIRST_BLOOD -> Assets.Texts.get("recap.firstBloodLine", name);
            case EATEN -> Assets.Texts.get("recap.eatenLine", name, moment.other().name());
            case HOME -> Assets.Texts.get("moment.homeLine", name);
            case THREE_SIXES -> Assets.Texts.get("moment.threeSixesLine", name);
            case OUT -> Assets.Texts.get("elimination.out", name);
            case VICTORY -> Assets.Texts.get("recap.victoryLine", name);
        };
    }

    /**
     * @param moment a big moment
     * @return the player whose color the moment has: the one whose panther was eaten, otherwise the one it belongs to
     */
    static Player colorOwner(Game.BigMoment moment) {
        return moment.kind() == Game.BigMoment.Kind.EATEN ? moment.other() : moment.player();
    }

    /**
     * @param moment a big moment
     * @return how the game screen shows it
     */
    static Moments.Kind kindOf(Game.BigMoment moment) {
        return switch (moment.kind()) {
            case FIRST_BLOOD -> Moments.Kind.FIRST_BLOOD;
            case EATEN -> Moments.Kind.EATEN;
            case HOME -> Moments.Kind.HOME;
            case VICTORY -> Moments.Kind.VICTORY;
            case THREE_SIXES -> Moments.Kind.THREE_SIXES;
            case OUT -> Moments.Kind.OUT;
        };
    }

    // ------------------------------------------------------------------ for the tests

    /**
     * @return the number of the moment on screen, from 0
     */
    int current() {
        return current;
    }

    /**
     * @return {@code true} while the moments play by themselves
     */
    boolean isPlaying() {
        return playing;
    }

    /**
     * @return the words of the cards in the list now, each as title, round and sentence
     */
    List<String> listTexts() {
        List<String> texts = new ArrayList<>();
        for (Component part : list.getComponents()) {
            if (part instanceof MomentCard card) {
                texts.add(card.text());
            }
        }
        return texts;
    }

    /**
     * @return the line under the title, the two chips and "Moment 2 of 5", as they are written
     */
    List<String> headTexts() {
        return List.of(line.getText(), count.getText(), rounds.getText(), place.getText());
    }

    /**
     * @return the previous, pause and next keys, in this order
     */
    List<AbstractButton> keys() {
        return List.of(previous, pause, next);
    }

    // ------------------------------------------------------------------ the parts

    /**
     * Where a moment plays: a picture of the game screen, dark, with the moment over it, in a box with round corners.
     */
    private final class Stage extends JComponent {

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(560, 300);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int w = getWidth();
            int h = getHeight();
            g2.clip(new RoundRectangle2D.Double(0, 0, w, h, 16, 16));
            g2.setColor(new Color(0x1E1B2E));
            g2.fillRect(0, 0, w, h);
            if (backdrop != null) {
                // The picture fills the box; what does not fit is cut off evenly at its sides.
                double scale = Math.max(w / (double) backdrop.getWidth(), h / (double) backdrop.getHeight());
                int pw = (int) Math.ceil(backdrop.getWidth() * scale);
                int ph = (int) Math.ceil(backdrop.getHeight() * scale);
                g2.drawImage(backdrop, (w - pw) / 2, (h - ph) / 2, pw, ph, null);
                g2.setColor(new Color(20, 18, 34, 170));
                g2.fillRect(0, 0, w, h);
            }
            if (!moments.isEmpty()) {
                Game.BigMoment moment = moments.get(current);
                Moments.Kind kind = kindOf(moment);
                // Paused, or after its end, the moment rests where it is best seen.
                double elapsed = (System.nanoTime() - startedNanos) / 1e6;
                double rest = kind.millis() - Moments.MILLIS * 0.45;
                double shown = playing ? Math.min(elapsed, rest) : rest;
                long now = System.nanoTime();
                Moments.Moment drawn = new Moments.Moment(kind, title(moment), lineOf(moment),
                        Theme.colorOf(colorOwner(moment).color()), now - (long) (shown * 1e6));
                Moments.paint(g2, drawn, now, w, h);
            }
            g2.dispose();
        }
    }

    /**
     * A key under the stage: a white key with round ends, an ink frame and an ink shadow; the middle one is pink.
     */
    private static final class RoundKey extends JButton {

        static final int PREVIOUS = 0;
        static final int PAUSE = 1;
        static final int NEXT = 2;
        static final int PLAY = 3;

        private int kind;

        RoundKey(int kind) {
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get(kind == PREVIOUS ? "recap.previous" : kind == NEXT ? "recap.next"
                    : "recap.pause");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        void setKind(int kind) {
            this.kind = kind;
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(64, 50);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isEnabled();
            int down = on && getModel().isPressed() ? 3 : 0;
            boolean middle = kind == PAUSE || kind == PLAY;
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 5, 62, 44, 44, 44));
            g2.setColor(!on ? new Color(0xE4E1EF) : middle ? new Color(0xF9A8D4) : Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1 + down, 62, 44, 44, 44));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(new RoundRectangle2D.Double(1, 1 + down, 62, 44, 44, 44));
            if (isFocusOwner()) {
                g2.setColor(Theme.Brand.PURPLE);
                g2.draw(new RoundRectangle2D.Double(1, 1 + down, 62, 44, 44, 44));
            }
            g2.setColor(on ? (middle ? INK : Popups.Question.letters()) : new Color(0x9A95B4));
            double cx = 32;
            double cy = 23 + down;
            if (kind == PAUSE) {
                g2.fill(new RoundRectangle2D.Double(cx - 7, cy - 8, 5, 16, 2, 2));
                g2.fill(new RoundRectangle2D.Double(cx + 2, cy - 8, 5, 16, 2, 2));
            } else {
                // A triangle that points back for Previous and ahead for Next and Play.
                boolean ahead = kind != PREVIOUS == getComponentOrientation().isLeftToRight();
                Path2D arrow = new Path2D.Double();
                arrow.moveTo(cx + (ahead ? 8 : -8), cy);
                arrow.lineTo(cx + (ahead ? -6 : 6), cy - 8);
                arrow.lineTo(cx + (ahead ? -6 : 6), cy + 8);
                arrow.closePath();
                g2.fill(arrow);
            }
            g2.dispose();
        }
    }

    /**
     * The dots after "Moment 2 of 5": one for each moment of the page, the one on screen pink, the played ones light
     * purple, the others white.
     */
    private static final class Dots extends JComponent {

        private int count;
        private int current;

        void setCount(int count) {
            this.count = count;
            revalidate();
        }

        void setCurrent(int current) {
            this.current = current;
            revalidate();
            repaint();
        }

        private int shown() {
            int first = current / PER_PAGE * PER_PAGE;
            return Math.max(0, Math.min(PER_PAGE, count - first));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Math.max(1, shown() * 26), 22);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int first = current / PER_PAGE * PER_PAGE;
            boolean ltr = getComponentOrientation().isLeftToRight();
            for (int i = 0; i < shown(); i++) {
                int index = first + i;
                double x = ltr ? i * 26 + 3 : getWidth() - (i + 1) * 26 + 3;
                Ellipse2D dot = new Ellipse2D.Double(x, 3, 16, 16);
                g2.setColor(index == current ? nowPink : index < current ? new Color(0xC4B5FD)
                        : Popups.Question.face());
                g2.fill(dot);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(dot);
            }
            g2.dispose();
        }
    }

    /**
     * A chip of the head card: a pill with an ink frame and an ink shadow; the first one is light purple.
     */
    private static final class Chip extends JLabel {

        private final boolean filled;

        Chip(boolean filled) {
            super(" ");
            this.filled = filled;
            setFont(Theme.Fonts.baseFont(15, true));
            setBorder(BorderFactory.createEmptyBorder(7, 18, 10, 18));
            setForeground(filled ? INK : Popups.Question.letters());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight() - 4;
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, h - 1, h, h));
            g2.setColor(filled ? new Color(0xC4B5FD) : Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, h, h));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, h, h));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * One moment in the list: the round panther of its player, its words in the player's color, the round, and the
     * sentence. The card of the moment on screen has a pink frame and the NOW tag.
     */
    private final class MomentCard extends JComponent {

        private final Game.BigMoment moment;
        private final boolean now;

        MomentCard(Game.BigMoment moment, boolean now) {
            this.moment = moment;
            this.now = now;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("recap.playThis"));
        }

        String text() {
            return title(moment) + " | " + Assets.Texts.get("recap.roundTag", moment.round()) + " | " + lineOf(moment);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(420, 72);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight() - 6;
            boolean ltr = getComponentOrientation().isLeftToRight();
            Color color = Theme.colorOf(colorOwner(moment).color());
            // The bright shade of the player's color for the words and the shadow of the card.
            Color strong = Keys.dark() ? color : Theme.mix(color, Color.BLACK, 0.76);
            // The shadow under the card is in the player's color, pink for the moment on screen.
            g2.setColor(now ? nowPink : strong);
            g2.fill(new RoundRectangle2D.Double(1, 6, w - 2, h - 1, 14, 14));
            g2.setColor(now ? (Keys.dark() ? new Color(0x3A1F3A) : new Color(0xFDF2F8)) : Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, 14, 14));
            g2.setColor(now ? nowPink : INK);
            g2.setStroke(new BasicStroke(now ? 3.5f : 2.5f));
            g2.draw(new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 2, 14, 14));
            double size = Math.min(58, h - 14);
            double ax = ltr ? 16 + size / 2 : w - 16 - size / 2;
            Theme.Panther.paintAvatar(g2, ax, 1 + h / 2.0, size, color, 0);
            String title = title(moment);
            Font big = Theme.Fonts.comicFont(Math.min(28f, h * 0.36f), title).deriveFont(Font.ITALIC);
            g2.setFont(big);
            FontMetrics fm = g2.getFontMetrics();
            int textStart = (int) (16 + size + 14);
            int titleX = ltr ? textStart : w - textStart - fm.stringWidth(title);
            int titleY = (int) (h * 0.2 + fm.getAscent() * 0.86);
            g2.setColor(strong);
            g2.drawString(title, titleX, titleY);
            String round = Assets.Texts.get("recap.roundTag", moment.round()).toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.baseFont(11, true));
            g2.setColor(Theme.textMuted());
            int roundWidth = g2.getFontMetrics().stringWidth(round);
            g2.drawString(round, ltr ? titleX + fm.stringWidth(title) + 8 : titleX - 8 - roundWidth, titleY);
            g2.setFont(Theme.Fonts.baseFont(14, true));
            g2.setColor(Popups.Question.letters());
            String sentence = lineOf(moment);
            FontMetrics lm = g2.getFontMetrics();
            int room = w - textStart - (now ? 76 : 18);
            while (lm.stringWidth(sentence) > room && sentence.length() > 4) {
                sentence = sentence.substring(0, sentence.length() - 2).stripTrailing() + "…";
            }
            g2.drawString(sentence, ltr ? textStart : w - textStart - lm.stringWidth(sentence),
                    (int) (h * 0.2 + fm.getAscent() * 0.86 + lm.getHeight() + 4));
            if (now) {
                String tag = Assets.Texts.get("recap.now").toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.comicFont(13f, tag).deriveFont(Font.ITALIC));
                FontMetrics tm = g2.getFontMetrics();
                int tw = tm.stringWidth(tag) + 18;
                double tx = ltr ? w - 16 - tw : 16;
                g2.setColor(nowPink);
                g2.fill(new RoundRectangle2D.Double(tx, h / 2.0 - 10, tw, 20, 20, 20));
                // Dark letters: white ones do not read on the light pink.
                g2.setColor(INK);
                g2.drawString(tag, (float) (tx + 9), (float) (h / 2.0 + (tm.getAscent() - tm.getDescent()) / 2.0));
            }
            g2.dispose();
        }
    }
}
