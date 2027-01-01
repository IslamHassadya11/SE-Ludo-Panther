package view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * The tabs of the screens that share one key of the main menu. My progress holds Achievements, Game History, Daily
 * Challenge and Practice; Player management holds the player directory and the Admin inbox; System monitoring holds
 * the Activity Log and the System report.
 *
 * <p>Every screen of a group starts with the same first line: Back, the ribbon with the name of the group, and one
 * tab for each screen of the group. The line stands in the same place on every screen, so pressing a tab changes
 * only what is under it. The tab of the open screen carries a white bar under its name.
 *
 * <p>This class also holds the parts of the headers those screens share.
 */
public final class ScreenTabs {

    /** A key of the main menu that holds several screens. */
    public enum Group {
        /** Achievements, Game History, Daily Challenge and Practice. */
        PROGRESS,
        /** The player directory and the Admin inbox. */
        PLAYERS,
        /** The Activity Log and the System report. */
        SYSTEM
    }

    /** A screen that is reached through a tab. */
    public enum Tab {
        /** The achievements and the leaderboards. */
        ACHIEVEMENTS(Group.PROGRESS, "menu.achievements", "icon_win", 0xFFD23F, 0xFF8A4C),
        /** The finished games. */
        HISTORY(Group.PROGRESS, "menu.history", "icon_history", 0x7DB8FF, 0x1D6FD1),
        /** The board situation of the day. */
        DAILY_CHALLENGE(Group.PROGRESS, "menu.challenge", "feature_crown_pawn", 0xFFB37A, 0xF0508A),
        /** Questions with no board. */
        PRACTICE(Group.PROGRESS, "menu.practice", "feature_quiz_master", 0x67E8F9, 0x06B6D4),
        /** Every player who has a profile. */
        PLAYERS(Group.PLAYERS, "tabs.playerDirectory", "images/panthers/admin_shield.png", 0xFF9BCB, 0xE0409A),
        /** What the players and the game sent to the admin. */
        INBOX(Group.PLAYERS, "menu.adminInbox", "images/panthers/admin_white.png", 0x93C5FD, 0x2563EB),
        /** Every action of the admin on this computer. */
        ACTIVITY_LOG(Group.SYSTEM, "admin.activityLog", "welcome_login", 0xA3E635, 0x4D7C0F),
        /** How the game is used. */
        SYSTEM_REPORT(Group.SYSTEM, "system.title", "icon_stats", 0xFBBF24, 0xD97706);

        private final Group group;
        private final String textKey;
        private final String picture;
        private final Color from;
        private final Color to;

        Tab(Group group, String textKey, String picture, int from, int to) {
            this.group = group;
            this.textKey = textKey;
            this.picture = picture;
            this.from = new Color(from);
            this.to = new Color(to);
        }

        /**
         * @return the group this screen belongs to
         */
        public Group group() {
            return group;
        }

        /**
         * @return the name on the tab, in the language of the screens
         */
        public String text() {
            return Assets.Texts.get(textKey);
        }
    }

    /** Told when a tab is pressed. */
    public interface Listener {

        /**
         * @param tab the screen the user asked for
         */
        void tabChosen(Tab tab);
    }

    /** Room above the first line of these screens. */
    static final int TOP = 18;

    /** Room the corner keys of the window need at the end of the first line. */
    private static final int CORNER_ROOM = 252;

    private static Listener listener;
    private static String playerName;
    /** The first lines that show the ribbon of My progress, to give them the name of the player. */
    private static final List<WeakReference<TopLine>> PROGRESS_LINES = new ArrayList<>();

    private ScreenTabs() {
    }

    /**
     * @param newListener told when a tab is pressed; one listener serves every screen
     */
    public static void setListener(Listener newListener) {
        listener = newListener;
    }

    /**
     * Names the player whose progress the screens of My progress show.
     *
     * @param name the name of the logged-in player, or {@code null} for a guest
     */
    public static void setPlayerName(String name) {
        playerName = name == null || name.isBlank() ? null : name;
        synchronized (PROGRESS_LINES) {
            Iterator<WeakReference<TopLine>> lines = PROGRESS_LINES.iterator();
            while (lines.hasNext()) {
                TopLine line = lines.next().get();
                if (line == null) {
                    lines.remove();
                } else {
                    line.showRibbon();
                }
            }
        }
    }

    /**
     * @param group a group of screens
     * @return the words on its ribbon
     */
    static String ribbonText(Group group) {
        return switch (group) {
            case PROGRESS -> playerName == null ? Assets.Texts.get("menu.myProgress")
                    : Assets.Texts.get("tabs.progressOf", playerName);
            case PLAYERS -> Assets.Texts.get("menu.playerManagement");
            case SYSTEM -> Assets.Texts.get("menu.systemMonitoring");
        };
    }

    /**
     * The first line of a screen: Back, the ribbon of the group and the tabs of its screens.
     *
     * @param back the Back key of the screen
     * @param open the screen this line stands on
     * @return the line
     */
    static JComponent topLine(Widgets.Button back, Tab open) {
        return new TopLine(back, open, false);
    }

    /**
     * The first line of a screen whose header card is narrower than the screen. The tabs are a little slimmer, and
     * {@link #startRibbonAt} moves the ribbon to the edge of that card.
     *
     * @param back the Back key of the screen
     * @param open the screen this line stands on
     * @return the line
     */
    static JComponent slimTopLine(Widgets.Button back, Tab open) {
        return new TopLine(back, open, true);
    }

    /**
     * Moves the ribbon and the tabs of a first line so the ribbon starts over the edge of a card under the line.
     *
     * @param line a line made by {@link #slimTopLine}
     * @param card the card under it
     */
    static void startRibbonAt(JComponent line, JComponent card) {
        if (line instanceof TopLine top && card.isShowing() && top.isShowing()) {
            top.startAt(javax.swing.SwingUtilities.convertPoint(card, 0, 0, top).x);
        }
    }

    /** Back, the ribbon and the tabs. */
    private static final class TopLine extends JPanel {

        /** The room between Back and the ribbon. */
        private static final int ROW_INSET = 16;

        private final Tab open;
        private final JPanel ribbonPlace = clear(new BorderLayout());
        private final JPanel row = clear(new GridBagLayout());
        private int rowInset = -1;

        private void setRowInset(int inset) {
            if (inset != rowInset) {
                rowInset = inset;
                boolean leftToRight = getComponentOrientation().isLeftToRight();
                row.setBorder(BorderFactory.createEmptyBorder(0, leftToRight ? inset : 0, 0, leftToRight ? 0 : inset));
                row.revalidate();
            }
        }

        /**
         * Moves the ribbon so it starts at a place of this line.
         *
         * @param x where the ribbon starts, counted from the start of this line
         */
        void startAt(int x) {
            if (!getComponentOrientation().isLeftToRight()) {
                // Right to left the ribbon keeps its place after Back.
                return;
            }
            int origin = javax.swing.SwingUtilities.convertPoint(row, 0, 0, this).x;
            setRowInset(Math.max(ROW_INSET, x - origin));
        }

        /** The tabs of the group, in their order. */
        private final java.util.List<TabKey> keys = new java.util.ArrayList<>();
        private final JComponent backRow;
        private final Component cornerRoom;
        /** How closely the line is set when it is built; a narrower window sets it closer. */
        private final int loosest;
        private int tightness = -1;

        /** The letters of the ribbon, by how closely the line is set. */
        private static final float[] RIBBON_LETTERS = {23f, 23f, 23f, 20.5f, 18.5f, 17f};
        /** The letters of a tab. */
        private static final float[] TAB_LETTERS = {18f, 18f, 16.5f, 15f, 13.5f, 12.5f};
        /** The room before the first tab and between two tabs. */
        private static final int[] BEFORE_FIRST = {18, 10, 8, 7, 6, 5};
        private static final int[] BETWEEN = {8, 5, 4, 4, 3, 3};

        TopLine(Widgets.Button back, Tab open, boolean slim) {
            super(new BorderLayout());
            this.open = open;
            this.loosest = slim ? 1 : 0;
            setOpaque(false);
            backRow = Widgets.PageLayout.backRow(back);
            add(backRow, BorderLayout.LINE_START);
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = 0;
            c.weighty = 1;
            row.add(ribbonPlace, c);
            // A tab stands on the edge of the card under this line, so the tabs keep to the foot of the line.
            c.anchor = GridBagConstraints.PAGE_END;
            for (Tab tab : Tab.values()) {
                if (tab.group != open.group) {
                    continue;
                }
                TabKey key = new TabKey(tab, tab == open);
                key.addActionListener(e -> chosen(tab));
                row.add(key, c);
                keys.add(key);
            }
            setRowInset(ROW_INSET);
            JPanel start = clear(new BorderLayout());
            start.add(row, BorderLayout.LINE_START);
            add(start, BorderLayout.CENTER);
            cornerRoom = Box.createHorizontalStrut(slim ? CORNER_ROOM - 14 : CORNER_ROOM);
            add(cornerRoom, BorderLayout.LINE_END);
            setTightness(loosest);
            if (open.group == Group.PROGRESS) {
                synchronized (PROGRESS_LINES) {
                    PROGRESS_LINES.add(new WeakReference<>(this));
                }
            }
        }

        /**
         * Sets the ribbon and the tabs closer together and in smaller letters, or looser and larger.
         *
         * @param wanted 0 for the normal line, up to the last place of {@link #TAB_LETTERS} for the closest
         */
        private void setTightness(int wanted) {
            if (wanted == tightness) {
                return;
            }
            tightness = wanted;
            GridBagLayout layout = (GridBagLayout) row.getLayout();
            for (int i = 0; i < keys.size(); i++) {
                TabKey key = keys.get(i);
                key.setLook(wanted >= 1, TAB_LETTERS[wanted]);
                GridBagConstraints c = layout.getConstraints(key);
                c.insets = new Insets(0, i == 0 ? BEFORE_FIRST[wanted] : BETWEEN[wanted], 0, 0);
                layout.setConstraints(key, c);
            }
            showRibbon();
            row.revalidate();
        }

        /** Shows the ribbon with the words of the group as they are now. */
        void showRibbon() {
            ribbonPlace.removeAll();
            ribbonPlace.add(new Decor.RibbonTitle(ribbonText(open.group), RIBBON_LETTERS[Math.max(0, tightness)],
                    null));
            ribbonPlace.revalidate();
            ribbonPlace.repaint();
        }

        /**
         * Keeps every tab in sight: when the ribbon and the tabs are wider than the room between Back and the corner
         * keys (a small window, or the longer words of a language), the line is set closer step by step until they
         * fit.
         */
        @Override
        public void doLayout() {
            int room = getWidth() - backRow.getPreferredSize().width - cornerRoom.getPreferredSize().width;
            if (room > 0) {
                int fits = TAB_LETTERS.length - 1;
                for (int step = loosest; step < TAB_LETTERS.length; step++) {
                    if (widthAt(step) <= room) {
                        fits = step;
                        break;
                    }
                }
                setTightness(fits);
            }
            super.doLayout();
        }

        /**
         * @param step how closely the line is set
         * @return how wide the ribbon and the tabs are then, with the room before the ribbon
         */
        private int widthAt(int step) {
            int width = Math.max(0, rowInset)
                    + new Decor.RibbonTitle(ribbonText(open.group), RIBBON_LETTERS[step], null).getPreferredSize().width;
            for (int i = 0; i < keys.size(); i++) {
                width += (i == 0 ? BEFORE_FIRST[step] : BETWEEN[step]) + keys.get(i).widthWith(step >= 1,
                        TAB_LETTERS[step]);
            }
            return width;
        }

        private void chosen(Tab tab) {
            if (tab != open && listener != null) {
                listener.tabChosen(tab);
            }
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            // As tall as the ribbon on every screen, so the line never moves between the screens of a group.
            int ribbon = new Decor.RibbonTitle("X", 23f, null).getPreferredSize().height;
            return new Dimension(size.width, Math.max(ribbon, TabKey.HEIGHT) + 6);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(super.getMinimumSize().width, getPreferredSize().height);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    /**
     * A tab: round at the top and flat at the foot, where it stands on the card. It has the picture and the colors of
     * its screen. The tab of the open screen is joined to the card and carries a white bar under its name.
     */
    static final class TabKey extends JButton {

        static final int HEIGHT = 46;

        private final Tab tab;
        private final boolean open;
        /** With less room around the picture and the name. */
        private boolean slim;
        /** The size the letters of the name were asked in; a language without comic letters is drawn in its own. */
        private float letters = 18f;
        private Font font;

        TabKey(Tab tab, boolean open) {
            super(tab.text());
            this.tab = tab;
            this.open = open;
            this.font = Theme.Fonts.comicFont(18f, label());
            setName("tab." + tab.name());
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(open ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(tab.text());
        }

        /**
         * @param slim    {@code true} for less room around the picture and the name
         * @param letters the size of the letters of the name
         */
        void setLook(boolean slim, float letters) {
            this.slim = slim;
            this.letters = letters;
            this.font = Theme.Fonts.comicFont(letters, label());
            revalidate();
            repaint();
        }

        /**
         * @return the screen this tab opens
         */
        Tab tab() {
            return tab;
        }

        /**
         * @return {@code true} for the tab of the screen that is shown
         */
        boolean isOpen() {
            return open;
        }

        private String label() {
            String text = tab.text();
            // The comic letters are capitals; other scripts keep their own letters.
            return Theme.Fonts.comicFont(12f).canDisplayUpTo(text) == -1 ? text.toUpperCase(Locale.ROOT) : text;
        }

        /**
         * @param slim    {@code true} for less room around the picture and the name
         * @param letters the size of the letters of the name
         * @return how wide the tab is with that look
         */
        int widthWith(boolean slim, float letters) {
            return (slim ? 7 : 12) + 26 + (slim ? 5 : 6)
                    + getFontMetrics(Theme.Fonts.comicFont(letters, label())).stringWidth(label()) + (slim ? 9 : 14) + 4;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(widthWith(slim, letters), HEIGHT);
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
            Color ink = Theme.Comic.inkColor();
            double w = getWidth() - 4;
            double h = getHeight();
            Path2D face = new Path2D.Double();
            face.moveTo(2, h + 2);
            face.lineTo(2, 12);
            face.quadTo(2, 2, 12, 2);
            face.lineTo(w - 8, 2);
            face.quadTo(w + 2, 2, w + 2, 12);
            face.lineTo(w + 2, h + 2);
            face.closePath();
            boolean pressed = getModel().isArmed() && getModel().isPressed();
            Color from = pressed ? Theme.mix(tab.from, Color.BLACK, 0.88) : tab.from;
            Color to = pressed ? Theme.mix(tab.to, Color.BLACK, 0.88) : tab.to;
            g2.setPaint(new GradientPaint(0, 0, from, (float) w, 0, to));
            g2.fill(face);
            if (!open) {
                // The darker foot of a tab that is not open, where it meets the card.
                Shape clip = g2.getClip();
                g2.clip(face);
                g2.setColor(new Color(0, 0, 0, 70));
                g2.fill(new Rectangle2D.Double(0, h - 8, getWidth(), 10));
                g2.setClip(clip);
            }
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(face);
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            String text = label();
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();
            int textWidth = fm.stringWidth(text);
            double edge = 2 + (slim ? 7 : 12);
            double gap = slim ? 5 : 6;
            double pictureX = leftToRight ? edge : w + 4 - edge - 26;
            float textX = (float) (leftToRight ? edge + 26 + gap : pictureX - gap - textWidth);
            double cy = (h - 6) / 2 + 2;
            paintPicture(g2, tab.picture, pictureX, cy - 13, 26);
            float textY = (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0);
            g2.setColor(ink);
            g2.drawString(text, textX + 1.5f, textY + 1.5f);
            g2.setColor(Color.WHITE);
            g2.drawString(text, textX, textY);
            if (open) {
                g2.setColor(ink);
                g2.fill(new RoundRectangle2D.Double(textX - 1, textY + 5, textWidth + 3, 5.5, 5, 5));
                g2.setColor(Color.WHITE);
                g2.fill(new RoundRectangle2D.Double(textX, textY + 6, textWidth, 3.5, 3.5, 3.5));
            }
            if (isFocusOwner()) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.8f));
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(1.4f));
                g2.draw(new RoundRectangle2D.Double(6, 6, w - 8, h - 14, 10, 10));
            }
            g2.dispose();
        }
    }

    /**
     * Draws a small picture: an icon of the game by its name, or a picture of the program by its path.
     */
    private static void paintPicture(Graphics2D g2, String picture, double x, double y, int size) {
        if (picture.contains("/")) {
            BufferedImage whole = Assets.Images.get(picture);
            if (whole == null) {
                return;
            }
            Image small = whole.getScaledInstance(size * 2, size * 2, Image.SCALE_AREA_AVERAGING);
            Graphics2D gi = (Graphics2D) g2.create();
            gi.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            gi.drawImage(small, (int) Math.round(x), (int) Math.round(y), size, size, null);
            gi.dispose();
        } else {
            Theme.drawIcon(g2, picture, x + size / 2.0, y + size / 2.0, size);
        }
    }

    /**
     * A picture of the program, drawn small and smooth.
     *
     * @param path     the path of the picture in the program
     * @param size     the side of the picture on the screen
     * @param mirrored {@code true} to turn the picture to face the other way
     * @return the picture
     */
    static JComponent picture(String path, int size, boolean mirrored) {
        BufferedImage image = Assets.Images.get(path);
        JComponent picture = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                if (image == null) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                Image small = image.getScaledInstance(size * 2, size * 2, Image.SCALE_AREA_AVERAGING);
                if (mirrored) {
                    g2.drawImage(small, size, 0, -size, size, null);
                } else {
                    g2.drawImage(small, 0, 0, size, size, null);
                }
                g2.dispose();
            }
        };
        picture.setPreferredSize(new Dimension(size, size));
        return picture;
    }

    /**
     * The heading of a header card: a picture where reading starts, the name in comic letters and one line under it.
     *
     * @param picture the picture of the screen
     * @param title   the name of the screen
     * @param words   the line under the name, or {@code null}
     * @return the heading
     */
    static JPanel heading(JComponent picture, String title, String words) {
        JPanel row = clear(new BorderLayout(14, 0));
        JPanel holder = clear(new GridBagLayout());
        holder.add(picture);
        row.add(holder, BorderLayout.LINE_START);
        JPanel texts = clear(null);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        boolean leftToRight = Assets.Texts.language() == null || !Assets.Texts.language().isRightToLeft();
        float start = leftToRight ? Component.LEFT_ALIGNMENT : Component.RIGHT_ALIGNMENT;
        JComponent name = new Decor.ComicTitle(title.toUpperCase(Locale.ROOT), 34f);
        name.setAlignmentX(start);
        texts.add(name);
        if (words != null) {
            JLabel line = new JLabel(words);
            line.setFont(Theme.Fonts.baseFont(16, true));
            line.setForeground(Theme.text());
            line.setBorder(BorderFactory.createEmptyBorder(6, 6, 0, 6));
            line.setAlignmentX(start);
            texts.add(line);
        }
        JPanel middle = clear(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.anchor = GridBagConstraints.LINE_START;
        middle.add(texts, c);
        row.add(middle, BorderLayout.CENTER);
        return row;
    }

    /**
     * A heading in the middle of a card: a picture at each side of the name, and one line under them.
     *
     * @param left  the picture before the name
     * @param title the name of the screen
     * @param right the picture after the name
     * @param words the line under the name
     * @return the heading
     */
    static JPanel middleHeading(JComponent left, String title, JComponent right, String words) {
        JPanel all = clear(null);
        all.setLayout(new BoxLayout(all, BoxLayout.Y_AXIS));
        JPanel first = clear(new FlowLayout(FlowLayout.CENTER, 16, 0));
        JPanel leftHolder = clear(new GridBagLayout());
        leftHolder.add(left);
        first.add(leftHolder);
        JPanel name = clear(new GridBagLayout());
        name.add(new Decor.ComicTitle(title.toUpperCase(Locale.ROOT), 34f));
        first.add(name);
        JPanel rightHolder = clear(new GridBagLayout());
        rightHolder.add(right);
        first.add(rightHolder);
        all.add(first);
        JLabel line = new JLabel(words, SwingConstants.CENTER);
        line.setFont(Theme.Fonts.baseFont(15, true));
        line.setForeground(Theme.text());
        line.setAlignmentX(Component.CENTER_ALIGNMENT);
        line.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        all.add(line);
        return all;
    }

    /**
     * @return the pink, purple and blue line under a heading
     */
    static JComponent neonLine() {
        JComponent line = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new LinearGradientPaint(0, 0, Math.max(1, getWidth()), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
                g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), 4, 4, 4));
                g2.dispose();
            }
        };
        line.setPreferredSize(new Dimension(10, 4));
        return line;
    }

    /**
     * A low card in the look of the header cards: the stripe where reading starts, a dark line around it and a hard
     * shadow.
     *
     * @return the card, with a border layout
     */
    static JPanel lowCard() {
        JPanel card = new JPanel(new BorderLayout(16, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double w = getWidth() - 8;
                double h = getHeight() - 8;
                boolean leftToRight = getComponentOrientation().isLeftToRight();
                RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, w, h, 22, 22);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(1.5 + 5, 2.5 + 5, w, h, 22, 22));
                g2.setColor(Keys.face());
                g2.fill(face);
                Shape clip = g2.getClip();
                g2.clip(face);
                double stripe = leftToRight ? 1.5 : 1.5 + w - 14;
                g2.setPaint(new LinearGradientPaint(0, 1, 0, (float) (1 + h), new float[]{0f, 0.5f, 1f},
                        new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
                g2.fill(new Rectangle2D.Double(stripe, 1.5, 14, h));
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new Rectangle2D.Double(leftToRight ? stripe + 14 : stripe - 2.5, 1.5, 2.5, h));
                g2.setClip(clip);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.6f));
                g2.draw(face);
                g2.dispose();
            }

            @Override
            public void setComponentOrientation(java.awt.ComponentOrientation o) {
                super.setComponentOrientation(o);
                boolean leftToRight = o.isLeftToRight();
                setBorder(BorderFactory.createEmptyBorder(4, leftToRight ? 34 : 20, 10, leftToRight ? 20 : 34));
            }
        };
        card.setOpaque(false);
        card.setComponentOrientation(card.getComponentOrientation());
        return card;
    }

    /**
     * Presses the tab of a screen, as a click on it does.
     *
     * @param holder a part of a screen that holds a first line
     * @param tab    the tab to press
     * @return {@code true} if the tab was found and pressed
     */
    static boolean press(java.awt.Container holder, Tab tab) {
        for (Component part : holder.getComponents()) {
            if (part instanceof TabKey key && key.tab == tab) {
                key.doClick(0);
                return true;
            }
            if (part instanceof java.awt.Container inner && press(inner, tab)) {
                return true;
            }
        }
        return false;
    }

    private static JPanel clear(java.awt.LayoutManager layout) {
        JPanel panel = layout == null ? new JPanel() : new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }
}
