package view;

import model.Game;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The two windows of a saved game (F11), short and simple, over the dimmed screen:
 * <ul>
 *     <li>LEAVE THE GAME? when Quit Game is pressed: Stay, Save and quit, or Quit without saving;</li>
 *     <li>CONTINUE YOUR GAME? when Continue Game is pressed on the main menu: only the players, the level, when it
 *         was saved and a small picture of the board, with Back and Continue.</li>
 * </ul>
 * The windows only ask; what is chosen is passed back to the controller.
 */
public final class SaveWindows {

    /**
     * What was chosen in the LEAVE THE GAME? window.
     */
    public enum LeaveChoice {
        /** Go on playing. */
        STAY,
        /** Save the game to continue later, then leave it. */
        SAVE_AND_QUIT,
        /** Leave the game without saving it. */
        QUIT_WITHOUT_SAVING,
        /** Only the player whose turn it is leaves: the computer plays on for that player (Stand-in). */
        STAND_IN
    }

    /** The size of the board picture in the Continue window, on a screen 1600 pixels wide (F11). */
    private static final int BOARD = 132;

    /**
     * Only static helpers; no objects of this class are created.
     */
    private SaveWindows() {
    }

    /**
     * Asks whether to leave the game, and whether to save it first. Esc stays in the game.
     *
     * @param parent a component of the game screen
     * @return what was chosen
     */
    public static LeaveChoice askLeave(Component parent) {
        return askLeave(parent, null);
    }

    /**
     * Shows the LEAVE THE GAME? window of a match with Stand-in: it has a fourth key, with which only the player
     * whose turn it is leaves and the computer plays on for that player.
     *
     * @param parent  a component of the game screen
     * @param standIn the name of the player whose turn it is, or {@code null} for the window without that key
     * @return what was chosen
     */
    public static LeaveChoice askLeave(Component parent, String standIn) {
        LeaveChoice[] chosen = {LeaveChoice.STAY};
        JDialog dialog = dialog(parent, Assets.Texts.get("save.leave.title"));
        float s = scale(parent);

        int side = Math.round(40 * s);
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(Math.round(22 * s),
                side, Math.round(32 * s), side));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        // The title on our ribbon, pink to purple.
        card.add(ribbon(Assets.Texts.get("save.leave.title"), Theme.Brand.PINK, Theme.Brand.PURPLE, s), c);
        JLabel line = new JLabel(Assets.Texts.get("save.leave.line"),
                SwingConstants.CENTER);
        line.setFont(Theme.Fonts.baseFont(Math.round(22 * s), false));
        line.setForeground(Theme.text());
        c.gridy++;
        c.insets = new Insets(Math.round(4 * s), 0, Math.round(20 * s), 0);
        card.add(line, c);
        Object[][] keys = {
                {LeaveChoice.STAY, "save.leave.stay", Theme.Brand.LIGHT_PURPLE, Theme.Brand.PINK,
                        Theme.Brand.DEEP_PURPLE},
                {LeaveChoice.SAVE_AND_QUIT, "save.leave.save", new Color(0x16A34A), new Color(0x34D399),
                        new Color(0x0F7A35)},
                {LeaveChoice.QUIT_WITHOUT_SAVING, "save.leave.quit", new Color(0xE11D48), new Color(0xFF4D6D),
                        new Color(0xA3102F)}};
        if (standIn != null) {
            // Stand-in: after Stay, in the blue of the computer player.
            Object[][] more = new Object[keys.length + 1][];
            more[0] = keys[0];
            more[1] = new Object[]{LeaveChoice.STAND_IN, "save.leave.standIn", new Color(0x2563EB),
                    new Color(0x5CC8FF), new Color(0x1E40AF)};
            System.arraycopy(keys, 1, more, 2, keys.length - 1);
            keys = more;
        }
        Keys.Push first = null;
        for (Object[] key : keys) {
            LeaveChoice choice = (LeaveChoice) key[0];
            String words = choice == LeaveChoice.STAND_IN ? Assets.Texts.get((String) key[1], standIn)
                    : Assets.Texts.get((String) key[1]);
            Keys.Push push = new Keys.Push(words.toUpperCase(Locale.ROOT),
                    (Color) key[2], (Color) key[3], (Color) key[4], (choice == LeaveChoice.STAND_IN ? 22 : 28) * s);
            push.setName("leave " + choice.name());
            push.setPreferredSize(new Dimension(Math.round(460 * s), push.getPreferredSize().height));
            push.addActionListener(e -> {
                chosen[0] = choice;
                dialog.dispose();
            });
            c.gridy++;
            c.insets = new Insets(Math.round(6 * s), 0, Math.round(6 * s), 0);
            card.add(push, c);
            if (first == null) {
                first = push;
            }
        }
        show(dialog, parent, card, first, () -> chosen[0] = LeaveChoice.STAY,
                Assets.Texts.get("save.leave.title") + ". " + Assets.Texts.get("save.leave.line"));
        return chosen[0];
    }

    /**
     * Asks whether to continue the saved game. Esc goes back.
     *
     * @param parent  a component of the main menu
     * @param players the names of the players, in turn order
     * @param level   the level of the saved game
     * @param savedAt when it was saved
     * @param board   the saved game, for the small picture of its board
     * @return {@code true} to continue it
     */
    public static boolean askContinue(Component parent, List<String> players, Game.Level level, Instant savedAt,
                                      Game.State board) {
        boolean[] chosen = {false};
        JDialog dialog = dialog(parent, Assets.Texts.get("save.continue.title"));
        float s = scale(parent);
        int side = Math.round(40 * s);
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(Math.round(22 * s),
                side, Math.round(30 * s), side));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        // The title on our ribbon, cyan to purple.
        card.add(ribbon(Assets.Texts.get("save.continue.title"), Theme.Brand.CYAN, Theme.Brand.PURPLE, s), c);

        JPanel about = new JPanel(new GridBagLayout());
        about.setOpaque(false);
        GridBagConstraints a = new GridBagConstraints();
        a.gridx = 0;
        a.gridy = 0;
        a.gridheight = 2;
        a.insets = new Insets(0, 0, 0, Math.round(20 * s));
        about.add(new BoardPicture(board, Math.round(BOARD * s)), a);
        String names = String.join(" " + Assets.Texts.get("save.continue.vs") + " ", players);
        JLabel who = new JLabel(Assets.Texts.directional(names));
        who.setFont(Theme.Fonts.baseFont(Math.round(25 * s), true));
        who.setForeground(Theme.text());
        // The names, and under them the level and when it was saved, in the middle of the room next to the board.
        a.gridx = 1;
        a.gridheight = 1;
        a.weightx = 1;
        a.anchor = GridBagConstraints.PAGE_END;
        a.insets = new Insets(0, 0, Math.round(8 * s), 0);
        about.add(who, a);
        JPanel when = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        when.setOpaque(false);
        JLabel saved = new JLabel(savedWhen(savedAt));
        saved.setFont(Theme.Fonts.baseFont(Math.round(21 * s), false));
        saved.setForeground(Theme.text());
        when.add(new LevelPill(Assets.Texts.get("level." + level.name()), s));
        when.add(Box.createHorizontalStrut(Math.round(14 * s)));
        when.add(saved);
        a.gridy = 1;
        a.anchor = GridBagConstraints.PAGE_START;
        a.insets = new Insets(0, 0, 0, 0);
        about.add(when, a);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(Math.round(14 * s), 0, Math.round(26 * s), 0);
        card.add(about, c);
        c.fill = GridBagConstraints.NONE;

        Keys.Push back = new Keys.Push(Assets.Texts.get("save.continue.back").toUpperCase(Locale.ROOT), Color.WHITE,
                Color.WHITE, new Color(0xD9D3F0), 27 * s);
        back.setLetterColor(Theme.Comic.inkColor());
        back.addActionListener(e -> dialog.dispose());
        Keys.Push go = new Keys.Push(Assets.Texts.get("save.continue.go").toUpperCase(Locale.ROOT),
                new Color(0x16A34A), new Color(0x34D399), new Color(0x0F7A35), 27 * s);
        go.showPlay();
        go.addActionListener(e -> {
            chosen[0] = true;
            dialog.dispose();
        });
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.CENTER, Math.round(18 * s), 0));
        keys.setOpaque(false);
        keys.add(back);
        keys.add(go);
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(keys, c);
        show(dialog, parent, card, go, () -> chosen[0] = false,
                Assets.Texts.get("save.continue.title") + " " + names + ", " + Assets.Texts.get("level."
                        + level.name()) + ", " + savedWhen(savedAt));
        return chosen[0];
    }

    /**
     * @param savedAt when the game was saved
     * @return "saved just now", "saved today at 14:05", "saved yesterday" or "saved on 12 Dec 2026"
     */
    static String savedWhen(Instant savedAt) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = savedAt.atZone(zone).toLocalDate();
        LocalDate today = LocalDate.now(zone);
        if (day.equals(today)) {
            if (Duration.between(savedAt, Instant.now()).toMinutes() < 1) {
                return Assets.Texts.get("save.when.now");
            }
            return Assets.Texts.get("save.when.today", savedAt.atZone(zone).toLocalTime()
                    .format(DateTimeFormatter.ofPattern("HH:mm")));
        }
        if (day.equals(today.minusDays(1))) {
            return Assets.Texts.get("save.when.yesterday");
        }
        return Assets.Texts.get("save.when.date", day.format(DateTimeFormatter.ofPattern("d MMM uuuu",
                Locale.forLanguageTag(Assets.Texts.language().code()))));
    }

    // ------------------------------------------------------------------ the window

    /**
     * @return how large the window is drawn: 1 on a screen 1600 pixels wide, as in F11; a little smaller or larger on
     *         a smaller or larger window
     */
    static float scale(Component parent) {
        Window window = parent == null ? null : parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        int width = window == null || window.getWidth() <= 0 ? 1600 : window.getWidth();
        return Math.max(0.7f, Math.min(1.2f, width / 1600f));
    }

    /**
     * @return a modal window without a title bar
     */
    static JDialog dialog(Component parent, String title) {
        Window owner = parent == null ? null : parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        return dialog;
    }

    /**
     * Shows the card over the dimmed screen until a key is pressed; Esc counts as {@code onEscape}.
     */
    static void show(JDialog dialog, Component parent, JComponent card, JButton first, Runnable onEscape,
                     String spoken) {
        // Around the card the window shows the dimmed screen behind it, so only the card is seen.
        BufferedImage[] behind = new BufferedImage[1];
        Point[] offset = {new Point()};
        JPanel holder = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (behind[0] != null) {
                    g.drawImage(behind[0], offset[0].x, offset[0].y, null);
                }
            }
        };
        holder.setOpaque(true);
        holder.setBackground(Theme.surface());
        holder.add(card);
        holder.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        holder.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onEscape.run();
                dialog.dispose();
            }
        });
        dialog.setContentPane(holder);
        Assets.Texts.applyOrientation(dialog);
        dialog.getRootPane().setDefaultButton(first);
        Widgets.ScreenFit.packAndPlace(dialog, parent);
        // The screen behind the window is dimmed while it is open.
        JRootPane root = parent == null ? null : SwingUtilities.getRootPane(parent);
        Component glass = root == null ? null : root.getGlassPane();
        Color dim = new Color(10, 8, 30, 110);
        JComponent shade = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(dim);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        if (root != null) {
            root.setGlassPane(shade);
            shade.setVisible(true);
            if (root.isShowing() && root.getWidth() > 0 && root.getHeight() > 0) {
                behind[0] = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g2 = behind[0].createGraphics();
                root.getContentPane().paint(g2);
                g2.setColor(dim);
                g2.fillRect(0, 0, root.getWidth(), root.getHeight());
                g2.dispose();
                Point rootAt = root.getLocationOnScreen();
                Point dialogAt = dialog.getLocation();
                offset[0] = new Point(rootAt.x - dialogAt.x, rootAt.y - dialogAt.y);
            }
        }
        Speech.announce(() -> spoken);
        try {
            dialog.setVisible(true);
        } finally {
            if (root != null) {
                shade.setVisible(false);
                root.setGlassPane(glass);
            }
        }
    }

    // ------------------------------------------------------------------ the parts of the cards

    /**
     * @return the title of a card on our ribbon with cut ends, in white comic letters
     */
    static JComponent ribbon(String title, Color from, Color to, float s) {
        AchievementsPage.Ribbon ribbon = new AchievementsPage.Ribbon(title.toUpperCase(Locale.ROOT), from, to);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        holder.setOpaque(false);
        ribbon.setPreferredSize(new Dimension(Math.round(460 * s), Math.round(62 * s)));
        holder.add(ribbon);
        holder.setBorder(BorderFactory.createEmptyBorder(0, 0, Math.round(6 * s), 0));
        return holder;
    }

    /**
     * The title of a card: comic letters in ink over a soft purple shadow.
     */
    public static final class Title extends JComponent {

        private final String text;
        private final float size;

        public Title(String text, float size) {
            this.text = text;
            this.size = size;
            getAccessibleContext();
        }

        /**
         * Gives the drawn title a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }

                    @Override
                    public String getAccessibleName() {
                        return text;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(size, text));
            return new Dimension(fm.stringWidth(text) + Theme.textSlack(fm, text) + 16, fm.getAscent() + 16);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font font = Theme.Fonts.comicFont(size, text);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            float x = (getWidth() - fm.stringWidth(text)) / 2f;
            float y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2f;
            g2.setColor(Theme.alpha(Theme.Brand.LIGHT_PURPLE, 0.55));
            g2.drawString(text, x + size / 11f, y + size / 11f);
            g2.setColor(Theme.text());
            g2.drawString(text, x, y);
            g2.dispose();
        }
    }

    /**
     * The level of the saved game in a small gold pill.
     */
    static final class LevelPill extends JLabel {

        LevelPill(String level, float scale) {
            super(level);
            setFont(Theme.Fonts.baseFont(Math.round(18 * scale), true));
            setForeground(Theme.Brand.INK);
            setBorder(BorderFactory.createEmptyBorder(Math.round(4 * scale), Math.round(16 * scale),
                    Math.round(5 * scale), Math.round(16 * scale)));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D pill = new RoundRectangle2D.Double(1, 1, getWidth() - 3, getHeight() - 3,
                    getHeight() - 3, getHeight() - 3);
            g2.setColor(new Color(0xFFE08A));
            g2.fill(pill);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(pill);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * A small picture of the board of the saved game, drawn once by the board of the game screen.
     */
    static final class BoardPicture extends JComponent {

        private final BufferedImage picture;

        BoardPicture(Game.State game, int size) {
            setPreferredSize(new Dimension(size, size));
            picture = draw(game);
        }

        /**
         * @return the board drawn large, to be shown small and sharp
         */
        private static BufferedImage draw(Game.State game) {
            int size = BOARD * 4;
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            BoardPanel board = new BoardPanel();
            board.setGame(game);
            board.setSize(size, size);
            board.doLayout();
            Graphics2D g2 = image.createGraphics();
            try {
                board.paint(g2);
            } catch (RuntimeException e) {
                // Without a picture the card shows an empty frame.
            } finally {
                g2.dispose();
            }
            return image;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            // Only the board itself, with its own frame: no frame around it.
            g2.drawImage(picture, 0, 0, getWidth(), getHeight(), null);
            g2.dispose();
        }
    }
}
