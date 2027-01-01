package view;

import model.GameLogs;

import javax.swing.*;
import java.awt.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * My recordings: the parts of games the player recorded with Record game. On top two counters: how many recordings
 * this computer keeps (there is no limit), and how many of them the server of the game keeps for the logged-in
 * player. Under them the recordings, four on a page, the newest first: each with its day, its length, its big
 * moments, and the keys Watch (the game plays that part again by itself), Big moments, Upload and Delete.
 */
public final class RecordingsPanel extends Widgets.Background {

    /**
     * Receives what is pressed on the page.
     */
    public interface Listener {

        /** Back was pressed. */
        void recordingsClosed();

        /**
         * Watch: the game plays the recording again.
         *
         * @param id the number of the recording
         */
        void recordingWatched(int id);

        /**
         * Big moments: only the big moments of the recording play.
         *
         * @param id the number of the recording
         */
        void recordingMomentsWanted(int id);

        /**
         * Upload: the recording is kept on the server of the game too.
         *
         * @param id the number of the recording
         */
        void recordingUploadWanted(int id);

        /**
         * Delete, after the player said yes.
         *
         * @param id the number of the recording
         */
        void recordingDeleted(int id);

        /**
         * Save video: the recording plays once and is written to a video file.
         *
         * @param id the number of the recording
         */
        default void recordingVideoWanted(int id) {
        }
    }

    /** How many recordings one page shows. */
    static final int ON_PAGE = 4;
    /** {@code true} to give the rows deeper shades in light mode. */
    static boolean deeperInLight;
    private static final Color LILAC = new Color(0xC4B5FD);
    private static final Color CLOUD = new Color(0x7DD3FC);
    private static final Color DAY_TAG = new Color(0xC4B5FD);
    private static final Color TIME_TAG = new Color(0x67E8F9);
    private static final Color STAR_TAG = new Color(0xFDE047);
    private static final Color SIZE_TAG = new Color(0xCBD5E1);
    /** The two ends of the ribbon over the page. */
    private static final Color RIBBON_PINK = new Color(0xEC4899);
    private static final Color RIBBON_BLUE = new Color(0x38BDF8);
    /** The colors of the tags on the white cards of light mode: deep, with white letters, so they read clearly. */
    private static final Color DAY_DEEP = new Color(0x6D28D9);
    private static final Color TIME_DEEP = new Color(0x0369A1);
    private static final Color STAR_DEEP = new Color(0xB45309);
    private static final Color CLOUD_DEEP = new Color(0x0E7490);
    private static final Color SIZE_DEEP = new Color(0x475569);
    private static final Color ORANGE = new Color(0xF97316);
    private static final Color GREEN = new Color(0x4ADE80);
    private static final Color GREEN_END = new Color(0x16A34A);
    private static final Color GREY = new Color(0x94A3B8);
    private static final Color GREY_END = new Color(0x64748B);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JPanel rows = PlayerParts.column();
    private final JLabel here = PlayerParts.comic(" ", 26f, Theme.Brand.GOLD);
    private final JLabel there = PlayerParts.comic(" ", 26f, Theme.Brand.GOLD);
    private final JLabel thereLine = PlayerParts.muted(" ");
    private List<GameLogs.Recording> shown = List.of();
    /** How many bytes each recording takes on this computer, by its number. */
    private java.util.Map<Integer, Long> sizes = java.util.Map.of();
    private Listener listener;

    /**
     * Builds the page; {@link #show} fills it.
     */
    public RecordingsPanel() {
        super(new GridBagLayout());
        JPanel all = new JPanel(new BorderLayout(0, 14));
        all.setOpaque(false);
        JPanel top = new JPanel(new GridLayout(1, 2, 16, 0));
        top.setOpaque(false);
        top.add(counter(Assets.Texts.get("recordings.here"), PlayerParts.muted(Assets.Texts.get("recordings.noLimit")),
                here, Theme.Brand.PURPLE, LILAC, false));
        top.add(counter(Assets.Texts.get("recordings.server"), thereLine, there, Theme.Brand.CYAN, Theme.Brand.CYAN,
                true));
        all.add(top, BorderLayout.NORTH);
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("recordings.band"), Theme.Brand.PURPLE,
                Theme.Brand.PINK);
        JPanel body = PlayerParts.column();
        body.add(Box.createVerticalStrut(6));
        rows.setAlignmentX(0f);
        body.add(rows);
        body.add(Box.createVerticalGlue());
        body.add(PlayerParts.leading(PlayerParts.line(FlowLayout.CENTER, 0, pager)));
        box.add(body, BorderLayout.CENTER);
        all.add(box, BorderLayout.CENTER);
        all.setBorder(BorderFactory.createEmptyBorder(PlayerParts.UNDER_RIBBON, 0, 0, 0));
        all.setPreferredSize(new Dimension(1180, 524));
        PlayerParts.page(this, back, Assets.Texts.get("recordings.title"), all);
        // The keys of the pages take the two ends of the ribbon of the page, pink and blue, and the words between
        // them its pink.
        pager.tint(RIBBON_PINK, RIBBON_BLUE, Keys.dark() ? new Color(0xF9A8D4) : new Color(0xDB2777));
        pager.setOnTurn(this::showPage);
        back.addActionListener(e -> tell(Listener::recordingsClosed));
    }

    /**
     * One counter of the top: its name, a quiet line under it, and its number at the end.
     */
    private static JComponent counter(String name, JLabel line, JLabel number, Color frame, Color words,
                                      boolean cloud) {
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, frame, false);
        box.setLayout(new BorderLayout(12, 0));
        box.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        JPanel text = PlayerParts.column();
        JLabel title = PlayerParts.comic(name, 18f, words);
        if (cloud) {
            title.setIcon(new PlayerParts.Glyph(PlayerParts.Glyph.Kind.CLOUD, Keys.dark() ? CLOUD
                    : PlayerParts.onPaper(CLOUD), 24));
            title.setIconTextGap(8);
        }
        text.add(PlayerParts.leading(title));
        text.add(PlayerParts.leading(line));
        box.add(text, BorderLayout.CENTER);
        box.add(number, BorderLayout.LINE_END);
        return box;
    }

    /**
     * @param listener receives what is pressed here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the recordings.
     *
     * @param recordings the recordings of this computer, the newest first
     * @param onServer   how many recordings the server keeps for the logged-in player; -1 if nobody is logged in
     * @param serverMost how many the server keeps at most for one player
     */
    public void show(List<GameLogs.Recording> recordings, int onServer, int serverMost) {
        show(recordings, java.util.Map.of(), onServer, serverMost);
    }

    /**
     * Shows the recordings with the room each takes on this computer.
     *
     * @param recordings the recordings of this computer, the newest first
     * @param bytes      how many bytes each recording takes here, by its number; a recording that is missing or
     *                   takes 0 shows no size
     * @param onServer   how many recordings the server keeps for the logged-in player; -1 if nobody is logged in
     * @param serverMost how many the server keeps at most for one player
     */
    public void show(List<GameLogs.Recording> recordings, java.util.Map<Integer, Long> bytes, int onServer,
                     int serverMost) {
        sizes = java.util.Map.copyOf(bytes);
        shown = List.copyOf(recordings);
        setComic(here, Assets.Texts.get(shown.size() == 1 ? "recordings.countOne" : "recordings.count",
                shown.size()));
        setComic(there, onServer < 0 ? "-" : Assets.Texts.get("recordings.of", onServer, serverMost));
        thereLine.setText(Assets.Texts.get(onServer < 0 ? "recordings.serverLogin" : "recordings.serverLine"));
        pager.setPages(Math.max(1, (shown.size() + ON_PAGE - 1) / ON_PAGE));
        showPage();
    }

    private static void setComic(JLabel label, String text) {
        label.setText(text.toUpperCase(Locale.ROOT));
        label.setFont(Theme.Fonts.comicFont(26f, label.getText()));
    }

    private void showPage() {
        rows.removeAll();
        if (shown.isEmpty()) {
            JPanel none = PlayerParts.column();
            none.add(Box.createVerticalStrut(60));
            none.add(PlayerParts.centered(PlayerParts.label(Assets.Texts.get("recordings.none"), 15f, true,
                    Theme.text())));
            none.add(Box.createVerticalStrut(6));
            none.add(PlayerParts.centered(PlayerParts.muted(Assets.Texts.get("recordings.noneHow"))));
            none.setAlignmentX(0f);
            rows.add(none);
        }
        int first = pager.page() * ON_PAGE;
        for (int i = first; i < Math.min(shown.size(), first + ON_PAGE); i++) {
            rows.add(PlayerParts.leading(row(shown.get(i))));
            rows.add(Box.createVerticalStrut(9));
        }
        Assets.Texts.applyOrientation(rows);
        rows.revalidate();
        rows.repaint();
    }

    /**
     * @param each a recording
     * @return its title: the level of the game and who won, or the stage of a tournament game
     */
    static String titleOf(GameLogs.Recording each) {
        GameLogs.About about = each.about();
        if (!about.stage().isEmpty()) {
            return Assets.Texts.get("recordings.titleStage", about.stage());
        }
        String level = Assets.Texts.level(about.level());
        return about.winner().isEmpty() ? Assets.Texts.get("recordings.titleGame", level)
                : Assets.Texts.get("recordings.titleWon", level, about.winner());
    }

    /**
     * @param seconds a length in seconds
     * @return the length in words: whole minutes, or seconds under a minute
     */
    static String lengthOf(long seconds) {
        return seconds < 60 ? Assets.Texts.get("recordings.seconds", seconds)
                : Assets.Texts.get("gamelog.minutes", Math.round(seconds / 60.0));
    }

    /**
     * @param bytes a size in bytes
     * @return the size in words: whole kilobytes, or megabytes with one digit after the point from 1 MB on
     */
    static String sizeOf(long bytes) {
        if (bytes < 1_000_000) {
            return Assets.Texts.get("recordings.sizeKb", Math.max(1, Math.round(bytes / 1000.0)));
        }
        return Assets.Texts.get("recordings.sizeMb", String.format(Locale.ROOT, "%.1f", bytes / 1_000_000.0));
    }

    /**
     * A tag of a recording: a few words in the comic letters of the page on a color, with a small picture in front
     * of some (a clock for the length, a star for the big moments, a cloud for the cloud). On the dark cards the
     * tag is a bright color with dark letters; on the white cards of light mode it is a deep color with white
     * letters, because bright yellow and light blue do not read on white.
     */
    private static final class Tag extends JComponent {

        private final PlayerParts.Glyph.Kind picture;
        private final String words;
        private final Color bright;
        private final Color deep;

        Tag(PlayerParts.Glyph.Kind picture, String words, Color bright, Color deep) {
            this.picture = picture;
            this.words = words.toUpperCase(Locale.ROOT);
            this.bright = bright;
            this.deep = deep;
            setOpaque(false);
            getAccessibleContext();
        }

        /**
         * Gives the drawn tag a name that screen readers can read.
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
                        return words;
                    }
                };
            }
            return accessibleContext;
        }

        /** The size of the letters; the row of the tags makes it smaller where the keys leave less room. */
        private float size = TagRow.BIGGEST;

        private Font font() {
            return Theme.Fonts.comicFont(size, words);
        }

        @Override
        public Dimension getPreferredSize() {
            int text = getFontMetrics(font()).stringWidth(words);
            return new Dimension(text + (picture == null ? 22 : 41), 24);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean dark = Keys.dark();
            Color face = dark ? bright : deep;
            Color ink = dark ? new Color(0x1B1640) : Color.WHITE;
            int w = getWidth();
            int h = getHeight();
            g.setColor(face);
            g.fill(new java.awt.geom.RoundRectangle2D.Double(0, 0, w, h, 9, 9));
            boolean ltr = getComponentOrientation().isLeftToRight();
            g.setFont(font());
            FontMetrics fm = g.getFontMetrics();
            int text = fm.stringWidth(words);
            int x = 11;
            if (picture != null) {
                new PlayerParts.Glyph(picture, ink, 14).paintIcon(this, g, ltr ? 10 : w - 24, (h - 14) / 2);
                x = ltr ? 30 : 11;
            }
            g.setColor(ink);
            g.drawString(words, ltr || picture == null ? x : w - 30 - text, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    /**
     * The tags of a recording in a row. Where the keys of the recording leave them less room, as with the longer
     * words of another language, the tags get smaller letters; if they still do not fit, the last tags are left
     * out, so no tag is ever cut.
     */
    private static final class TagRow extends JPanel {

        static final float BIGGEST = 14.5f;
        private static final float SMALLEST = 10.5f;
        private static final int GAP = 8;
        private final List<Tag> tags;

        TagRow(List<Tag> tags) {
            super(null);
            this.tags = List.copyOf(tags);
            setOpaque(false);
            for (Tag tag : tags) {
                add(tag);
            }
        }

        private int wide(int count) {
            int wide = 0;
            for (int i = 0; i < count; i++) {
                wide += tags.get(i).getPreferredSize().width + (i > 0 ? GAP : 0);
            }
            return wide;
        }

        private void letters(float size) {
            for (Tag tag : tags) {
                tag.size = size;
            }
        }

        @Override
        public Dimension getPreferredSize() {
            letters(BIGGEST);
            return new Dimension(wide(tags.size()), 24);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, 24);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 24);
        }

        @Override
        public void doLayout() {
            float size = BIGGEST;
            letters(size);
            while (size > SMALLEST && wide(tags.size()) > getWidth()) {
                size -= 0.5f;
                letters(size);
            }
            int shown = tags.size();
            while (shown > 1 && wide(shown) > getWidth()) {
                shown--;
            }
            boolean ltr = getComponentOrientation().isLeftToRight();
            int x = 0;
            for (int i = 0; i < tags.size(); i++) {
                Tag tag = tags.get(i);
                tag.setVisible(i < shown);
                Dimension d = tag.getPreferredSize();
                tag.setBounds(ltr ? x : getWidth() - x - d.width, 0, d.width, d.height);
                x += d.width + GAP;
            }
        }
    }

    /**
     * One recording: the panther in the color of its game, its title, its tags, and its keys at the end.
     */
    private JComponent row(GameLogs.Recording each) {
        GameLogs.About about = each.about();
        Color tone = new Color(about.color() & 0xFFFFFF);
        // In light mode the frame and the title of a row can take a deeper shade of the color of its game.
        Color shade = deeperInLight && !Keys.dark() ? Theme.mix(tone, Theme.Brand.INK, 0.45) : tone;
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, Theme.alpha(shade, 190 / 255.0), false);
        box.setLayout(new BorderLayout(14, 0));
        box.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
        JPanel panther = new JPanel(new GridBagLayout());
        panther.setOpaque(false);
        panther.add(new PlayerParts.Avatar(tone, 46, true));
        box.add(panther, BorderLayout.LINE_START);

        JPanel text = PlayerParts.column();
        text.add(PlayerParts.leading(PlayerParts.comic(titleOf(each), 20f, shade)));
        text.add(Box.createVerticalStrut(6));
        List<Tag> tags = new ArrayList<>();
        tags.add(new Tag(null, DAY.format(Instant.ofEpochMilli(each.made()).atZone(ZoneId.systemDefault())),
                DAY_TAG, DAY_DEEP));
        tags.add(new Tag(PlayerParts.Glyph.Kind.CLOCK, lengthOf(each.seconds()), TIME_TAG, TIME_DEEP));
        tags.add(new Tag(PlayerParts.Glyph.Kind.STAR, Assets.Texts.get(about.moments() == 1
                ? "recordings.momentOne" : "recordings.moments", about.moments()), STAR_TAG, STAR_DEEP));
        if (!about.online().isEmpty()) {
            tags.add(new Tag(PlayerParts.Glyph.Kind.CLOUD, Assets.Texts.get("recordings.onServer"), CLOUD,
                    CLOUD_DEEP));
        } else if (sizes.getOrDefault(each.id(), 0L) > 0) {
            // A recording that is only on this computer shows how much room it takes here.
            tags.add(new Tag(null, sizeOf(sizes.get(each.id())), SIZE_TAG, SIZE_DEEP));
        }
        text.add(PlayerParts.leading(new TagRow(tags)));
        JPanel middle = new JPanel(new GridBagLayout());
        middle.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;
        middle.add(text, c);
        box.add(middle, BorderLayout.CENTER);

        List<JComponent> keys = new ArrayList<>();
        keys.add(key("recordings.watch", "recordingWatch", each, Theme.Brand.PURPLE, Theme.Brand.PINK,
                l -> l.recordingWatched(each.id())));
        Widgets.Button moments = key("recordings.bigMoments", "recordingMoments", each, ORANGE, Theme.Brand.GOLD,
                l -> l.recordingMomentsWanted(each.id()));
        moments.setEnabled(about.moments() > 0);
        keys.add(moments);
        if (about.online().isEmpty()) {
            keys.add(key("recordings.upload", "recordingUpload", each, Theme.Brand.BLUE, Theme.Brand.CYAN,
                    l -> l.recordingUploadWanted(each.id())));
        }
        Widgets.Button video = key("recordings.video", "recordingVideo", each, GREEN, GREEN_END,
                l -> l.recordingVideoWanted(each.id()));
        video.setToolTipText(Assets.Texts.get("recordings.videoTip"));
        keys.add(video);
        keys.add(key("recordings.delete", "recordingDelete", each, GREY, GREY_END, l -> {
            if (Popups.Message.confirm(this, Assets.Texts.get("recordings.deleteAsk"))) {
                l.recordingDeleted(each.id());
            }
        }));
        JPanel end = new JPanel(new GridBagLayout());
        end.setOpaque(false);
        end.add(PlayerParts.line(FlowLayout.TRAILING, 8, keys.toArray(new JComponent[0])));
        box.add(end, BorderLayout.LINE_END);
        return box;
    }

    private Widgets.Button key(String text, String name, GameLogs.Recording each, Color from, Color to,
                               java.util.function.Consumer<Listener> then) {
        Widgets.Button key = PlayerParts.key(Assets.Texts.get(text), from, to, 13.5f);
        key.setName(name + each.id());
        key.addActionListener(e -> tell(then));
        return key;
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }
}
