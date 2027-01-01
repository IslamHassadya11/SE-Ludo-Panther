package view;

import model.Game;
import model.Player;
import model.QrCode;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Connect your phones screen, between New Game and the match: every player has a card and chooses Phone or This
 * PC. A player who chooses Phone gets a code of his own, as a QR code to scan and as signs to type on the phone page,
 * so each phone knows whose dice it rolls. The card says when the phone is connected.
 * <p>
 * In an online room the screen is Connect your phone: each computer shows only the code of its own player, and under
 * it how the other players of the room play.
 */
public final class PhoneConnectPanel extends Widgets.Background {

    /**
     * Receives what the players do on the screen.
     */
    public interface Listener {

        /** Back was pressed: New Game returns. */
        void phonesClosed();

        /**
         * A player chose Phone or This PC.
         *
         * @param row   the number of the player, from 0
         * @param phone {@code true} for Phone, {@code false} for This PC
         */
        void phoneWanted(int row, boolean phone);

        /** Play without phones was pressed. */
        void playWithoutPhones();

        /** Start game was pressed. */
        void startWithPhones();

        /** Rules was pressed: the rules of the game open over this screen. */
        default void phonesRulesChosen() {
        }
    }

    /** How a player plays. */
    public enum Choice {
        /** With the phone as the controller. */
        PHONE,
        /** At the computer, as always. */
        THIS_PC
    }

    /**
     * Another player of an online room, on the list under the card of this computer's player.
     *
     * @param name  the name of the player
     * @param rgb   the panther color of the player
     * @param phone {@code true} if a phone is the controller of the player
     */
    public record Other(String name, int rgb, boolean phone) {
    }

    private static final Color INK = new Color(0x24203A);

    /** The room the Settings gear takes in the top corner of the screen, in pixels. */
    private static final int GEAR_ROOM = 58;

    /**
     * @return the color of the small words on the cards (Player 1, the corner): light on the dark cards of dark
     *         mode, dark on the white cards of light mode
     */
    private static Color smallWords() {
        return Keys.dark() ? new Color(0xCFC9EC) : new Color(0x4A4466);
    }

    private final JLabel levelPill = pill(" ", new Color(0xF8D47A));
    private final JLabel playersPill = pill(" ", Color.WHITE);
    private final JPanel cards = new JPanel(new GridLayout(1, 0, 12, 0));
    private final List<Card> shown = new ArrayList<>();
    private final PlayerParts.WhiteKey without = new PlayerParts.WhiteKey(Assets.Texts.get("phones.without"));
    private final Widgets.Button start = PlayerParts.key(Assets.Texts.get("phones.start"), new Color(0x4ADE80),
            new Color(0x16A34A), 17f);
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /** The Rules key at the far end of the top row, as on the game screen. */
    private final Keys.Push rules = new Keys.Push(Assets.Texts.get("game.rules").toUpperCase(java.util.Locale.ROOT),
            new Color(0xFF9F1C), Theme.Brand.GOLD, new Color(0xB45309), 19f);
    private final Banner banner = new Banner(Assets.Texts.get("phones.title"));
    private final Widgets.Paragraph line = new Widgets.Paragraph(Assets.Texts.get("phones.line"),
            Theme.Fonts.baseFont(15, true), PlayerParts.words(), 620);
    /** In an online room: the card of this computer's player and the list of the others. */
    private final JPanel online = new JPanel(new GridBagLayout());
    private OnlineCard mine;
    private final List<Other> others = new ArrayList<>();
    private Listener listener;
    /** A third of the width of the row of the keys Phone and This PC on the card of a player. */
    private static final int PILL_WIDTH = 86;

    /**
     * Builds the screen; {@link #showPlayers} fills it.
     */
    public PhoneConnectPanel() {
        super(new BorderLayout(0, 14));
        // The margins and the cards are narrow enough for four players to fit a window 1280 wide without a scroll bar.
        setBorder(BorderFactory.createEmptyBorder(24, 24, 22, 24));
        JPanel north = new JPanel();
        north.setOpaque(false);
        north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        top.setOpaque(false);
        top.add(back);
        top.add(levelPill);
        top.add(playersPill);
        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(top, BorderLayout.LINE_START);
        rules.setName("phonesRules");
        JPanel rulesSide = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        rulesSide.setOpaque(false);
        rulesSide.add(rules);
        // The Settings gear floats in this corner: the RULES key stands beside it, not under it.
        rulesSide.add(Box.createHorizontalStrut(GEAR_ROOM));
        topRow.add(rulesSide, BorderLayout.LINE_END);
        topRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        north.add(topRow);
        north.add(Box.createVerticalStrut(14));
        JPanel head = new JPanel(new BorderLayout(18, 0));
        head.setOpaque(false);
        head.add(banner, BorderLayout.LINE_START);
        head.add(line.setFlexible(false), BorderLayout.CENTER);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        north.add(head);
        add(north, BorderLayout.NORTH);
        cards.setOpaque(false);
        online.setOpaque(false);
        add(cards, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
        bottom.setOpaque(false);
        without.setName("phonesWithout");
        without.setFont(Theme.Fonts.comicFont(19f, without.getText()));
        without.setBorder(BorderFactory.createEmptyBorder(10, 24, 12, 24));
        start.setName("phonesStart");
        start.setBorder(BorderFactory.createEmptyBorder(11, 26, 12, 26));
        bottom.add(without);
        bottom.add(start);
        add(bottom, BorderLayout.SOUTH);
        back.addActionListener(e -> tell(Listener::phonesClosed));
        rules.addActionListener(e -> tell(Listener::phonesRulesChosen));
        without.addActionListener(e -> tell(Listener::playWithoutPhones));
        start.addActionListener(e -> tell(Listener::startWithPhones));
        Assets.Texts.applyOrientation(this);
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    private static JLabel pill(String text, Color fill) {
        JLabel label = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 4,
                        getHeight(), getHeight());
                g2.setColor(INK);
                g2.fill(new RoundRectangle2D.Double(1, 3, getWidth() - 2, getHeight() - 4, getHeight(),
                        getHeight()));
                g2.setColor(getBackground());
                g2.fill(shape);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(shape);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        label.setBackground(fill);
        label.setForeground(INK);
        label.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        return label;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the players do on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the players of the match that is about to start; every player plays at the computer until Phone is
     * chosen. A computer player has a card without a choice.
     *
     * @param level   the level of the match
     * @param players the players, in their order
     */
    public void showPlayers(Game.Level level, List<Player.Setup> players) {
        mine = null;
        others.clear();
        banner.setWords(Assets.Texts.get("phones.title"));
        line.setVisible(true);
        setKeys(Assets.Texts.get("phones.without"), Assets.Texts.get("phones.start"));
        showCenter(cards);
        String levelWords = Assets.Texts.get("phones.level", Assets.Texts.level(level)).toUpperCase(Locale.ROOT);
        levelPill.setBackground(new Color(0xF8D47A));
        levelPill.setText(levelWords);
        levelPill.setFont(Theme.Fonts.comicFont(20f, levelWords));
        long people = players.stream().filter(player -> player.computer() == null).count();
        String playersWords = Assets.Texts.get("phones.players", people).toUpperCase(Locale.ROOT);
        playersPill.setText(playersWords);
        playersPill.setFont(Theme.Fonts.comicFont(20f, playersWords));
        cards.removeAll();
        shown.clear();
        for (int i = 0; i < players.size(); i++) {
            Card card = new Card(i, players.get(i));
            shown.add(card);
            cards.add(card);
        }
        revalidate();
        repaint();
    }

    private void setKeys(String left, String right) {
        without.setText(left.toUpperCase(Locale.ROOT));
        without.setFont(Theme.Fonts.comicFont(19f, without.getText()));
        start.setText(right);
    }

    private void showCenter(JComponent center) {
        Component now = ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.CENTER);
        if (now != center) {
            if (now != null) {
                remove(now);
            }
            add(center, BorderLayout.CENTER);
        }
    }

    /**
     * Shows the screen of an online room: the card of the player at this computer, who plays at the computer until
     * Phone is chosen, and under it the other players of the room.
     *
     * @param roomCode the code of the room
     * @param name     the name of the player at this computer
     * @param rgb      the panther color of that player
     * @param players  the other players of the room
     */
    public void showOnline(String roomCode, String name, int rgb, List<Other> players) {
        boolean same = mine != null && mine.name.equals(name) && mine.color.getRGB() == new Color(rgb).getRGB();
        banner.setWords(Assets.Texts.get("phones.titleOne"));
        line.setVisible(false);
        setKeys(Assets.Texts.get("phones.onThisPc"), Assets.Texts.get("phones.ready"));
        String onlineWords = Assets.Texts.get("phones.online").toUpperCase(Locale.ROOT);
        levelPill.setText(onlineWords);
        levelPill.setBackground(new Color(0x7DD3FC));
        levelPill.setFont(Theme.Fonts.comicFont(20f, onlineWords));
        String roomWords = Assets.Texts.get("phones.room", roomCode).toUpperCase(Locale.ROOT);
        playersPill.setText(roomWords);
        playersPill.setFont(Theme.Fonts.comicFont(20f, roomWords));
        shown.clear();
        others.clear();
        others.addAll(players);
        if (!same) {
            // The card of the same player keeps its code while the list under it changes.
            mine = new OnlineCard(name, new Color(rgb));
        }
        online.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.NORTH;
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        mine.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(mine);
        if (!players.isEmpty()) {
            column.add(Box.createVerticalStrut(12));
            JLabel every = PlayerParts.label(Assets.Texts.get("phones.everyPlayer").toUpperCase(Locale.ROOT), 12f,
                    true, smallWords());
            every.setAlignmentX(Component.LEFT_ALIGNMENT);
            column.add(every);
            for (Other other : players) {
                column.add(Box.createVerticalStrut(6));
                OtherRow row = new OtherRow(other);
                row.setAlignmentX(Component.LEFT_ALIGNMENT);
                column.add(row);
            }
        }
        // The column keeps the width of the picture it was approved in, in the middle of a wide screen.
        JPanel holder = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(Math.min(880, Math.max(560, PhoneConnectPanel.this.getWidth() - 80)),
                        size.height);
            }
        };
        holder.setOpaque(false);
        holder.add(column, BorderLayout.NORTH);
        c.fill = GridBagConstraints.NONE;
        c.weighty = 1;
        online.add(holder, c);
        showCenter(online);
        Assets.Texts.applyOrientation(online);
        revalidate();
        repaint();
    }

    /**
     * In an online room: shows the code of the player at this computer, and whether the phone is connected.
     *
     * @param code      the code as it is typed on the phone page
     * @param address   the address the QR code holds
     * @param connected {@code true} once the phone is connected
     */
    public void showOnlinePad(String code, String address, boolean connected) {
        if (mine == null) {
            return;
        }
        mine.choice = Choice.PHONE;
        mine.code = code;
        mine.connected = connected;
        mine.note = "";
        try {
            mine.qr = QrCode.of(address);
        } catch (IllegalArgumentException e) {
            // An address too long for a QR code: the signs of the code do the same.
            mine.qr = null;
        }
        mine.sync();
    }

    /**
     * In an online room: puts the player at this computer back to This PC, with a line that says why if the Panther
     * server gave no code.
     *
     * @param note the line, or an empty text
     */
    public void showOnlineThisPc(String note) {
        if (mine == null) {
            return;
        }
        mine.choice = Choice.THIS_PC;
        mine.code = "";
        mine.qr = null;
        mine.connected = false;
        mine.note = note == null ? "" : note;
        mine.sync();
    }

    /**
     * @return {@code true} while the screen shows an online room
     */
    public boolean isOnline() {
        return mine != null;
    }

    /**
     * @return in an online room, what the screen says: the words of the card of this computer's player, then a line
     *         for each other player; an empty text otherwise
     */
    public String onlineWords() {
        if (mine == null) {
            return "";
        }
        StringBuilder words = new StringBuilder(mine.words());
        for (Other other : others) {
            words.append(" | ").append(other.name()).append(": ").append(statusOf(other));
        }
        return words.toString();
    }

    /**
     * @return in an online room, {@code true} if the card shows a QR code
     */
    public boolean hasOnlineQr() {
        return mine != null && mine.choice == Choice.PHONE && mine.qr != null && !mine.connected;
    }

    private static String statusOf(Other other) {
        return Assets.Texts.get(other.phone() ? "phones.other.phone" : "phones.other.pc");
    }

    /**
     * Draws a QR code on white, with the light rim a reader needs around it.
     */
    private static void paintQr(Graphics2D g2, QrCode qr, double x, double y, int module) {
        int side = module * qr.size();
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Double(x - 2 * module, y - 2 * module, side + 4 * module, side + 4 * module,
                8, 8));
        g2.setColor(INK);
        for (int qy = 0; qy < qr.size(); qy++) {
            for (int qx = 0; qx < qr.size(); qx++) {
                if (qr.isDark(qx, qy)) {
                    g2.fillRect((int) Math.round(x) + qx * module, (int) Math.round(y) + qy * module, module,
                            module);
                }
            }
        }
    }

    /**
     * In an online room, the card of the player at this computer: the QR code at the side, and beside it who the
     * player is, the code in signs, what to do with it, and the choice.
     */
    private final class OnlineCard extends JPanel {

        private final String name;
        private final Color color;
        private Choice choice = Choice.THIS_PC;
        private String code = "";
        private QrCode qr;
        private boolean connected;
        private String note = "";
        private final ReportParts.Pill phoneKey = new ReportParts.Pill(Assets.Texts.get("phones.phone"),
                new Color(0xD5CFF1));
        private final ReportParts.Pill pcKey = new ReportParts.Pill(Assets.Texts.get("phones.thisPc"),
                new Color(0xD5CFF1));
        private final JLabel codeWords = PlayerParts.comic(" ", 40f, INK);
        private final Widgets.Paragraph say = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(13, true),
                new Color(0x3B3556), 420);
        private final JComponent picture = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                paintPicture((Graphics2D) g, getWidth(), getHeight());
            }
        };

        OnlineCard(String name, Color color) {
            super(new BorderLayout(22, 0));
            this.name = name;
            this.color = color;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(18, 20, 24, 20));
            picture.setPreferredSize(new Dimension(236, 236));
            add(picture, BorderLayout.LINE_START);
            JPanel side = new JPanel();
            side.setOpaque(false);
            side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
            JPanel who = new JPanel(new BorderLayout(10, 0));
            who.setOpaque(false);
            who.add(new PlayerParts.Avatar(color, 52, false), BorderLayout.LINE_START);
            JPanel names = new JPanel();
            names.setOpaque(false);
            names.setLayout(new BoxLayout(names, BoxLayout.PAGE_AXIS));
            names.add(PlayerParts.label(Assets.Texts.get("phones.youAre").toUpperCase(Locale.ROOT), 11f, true,
                    smallWords()));
            names.add(PlayerParts.comic(name, 28f, Theme.mix(color, Color.BLACK, 0.8)));
            who.add(names, BorderLayout.CENTER);
            who.setAlignmentX(Component.LEFT_ALIGNMENT);
            who.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
            side.add(who);
            side.add(Box.createVerticalStrut(10));
            JLabel yourCode = PlayerParts.label(Assets.Texts.get("phones.yourCode").toUpperCase(Locale.ROOT), 11f,
                    true, smallWords());
            yourCode.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(yourCode);
            codeWords.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(codeWords);
            side.add(Box.createVerticalStrut(4));
            say.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(say);
            side.add(Box.createVerticalGlue());
            JPanel pills = new JPanel(new GridLayout(1, 2, 4, 0));
            pills.setOpaque(false);
            phoneKey.setName("phone 0");
            pcKey.setName("thisPc 0");
            for (ReportParts.Pill key : new ReportParts.Pill[]{phoneKey, pcKey}) {
                key.setFont(Theme.Fonts.baseFont(12, true));
                pills.add(key);
            }
            phoneKey.addActionListener(e -> tell(l -> l.phoneWanted(0, true)));
            pcKey.addActionListener(e -> tell(l -> l.phoneWanted(0, false)));
            pills.setAlignmentX(Component.LEFT_ALIGNMENT);
            pills.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            side.add(pills);
            add(side, BorderLayout.CENTER);
            sync();
        }

        void sync() {
            phoneKey.setChosen(choice == Choice.PHONE);
            pcKey.setChosen(choice == Choice.THIS_PC);
            boolean phone = choice == Choice.PHONE;
            String signs = phone ? code : Assets.Texts.get("phones.thisPc").toUpperCase(Locale.ROOT);
            codeWords.setText(signs);
            codeWords.setFont(Theme.Fonts.comicFont(40f, signs));
            String words = !phone ? (note.isEmpty() ? Assets.Texts.get("phones.onPc", name) : note)
                    : connected ? Assets.Texts.get("phones.rolls", name) : Assets.Texts.get("phones.scanLine");
            say.setText(words);
            // This PC stands on a dark box in dark mode: its line is light there, so it can be read.
            say.setForeground(!phone && !note.isEmpty() ? (Keys.dark() ? new Color(0xFCA5A5) : new Color(0xB91C1C))
                    : !phone && Keys.dark() ? new Color(0xDAD6F2) : new Color(0x3B3556));
            revalidate();
            repaint();
        }

        String words() {
            if (choice == Choice.THIS_PC) {
                return note.isEmpty() ? Assets.Texts.get("phones.onPc", name) : note;
            }
            return connected ? Assets.Texts.get("phones.connected") + ". " + Assets.Texts.get("phones.rolls", name)
                    : code + ". " + Assets.Texts.get("phones.waiting", name);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(3, 3, getWidth() - 6, getHeight() - 11, 22, 22);
            g2.setColor(new Color(36, 32, 58, 60));
            g2.fill(new RoundRectangle2D.Double(3, 8, getWidth() - 6, getHeight() - 11, 22, 22));
            g2.setColor(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(5.5f));
            g2.draw(face);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(face);
            g2.dispose();
        }

        private void paintPicture(Graphics2D g, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int side = Math.min(w, h);
            double left = (w - side) / 2.0;
            double top = (h - side) / 2.0;
            if (choice == Choice.PHONE && !connected && qr != null) {
                int module = Math.max(2, side / (qr.size() + 4));
                double edge = module * qr.size();
                paintQr(g2, qr, left + (side - edge) / 2.0, top + (side - edge) / 2.0, module);
            } else if (choice == Choice.PHONE && connected) {
                RoundRectangle2D box = new RoundRectangle2D.Double(left + 1.5, top + 1.5, side - 3, side - 3, 16, 16);
                g2.setColor(new Color(0xECFFF3));
                g2.fill(box);
                g2.setColor(new Color(0x45D27F));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
                double cx = w / 2.0;
                double cy = h / 2.0 - 16;
                Ellipse2D circle = new Ellipse2D.Double(cx - 32, cy - 32, 64, 64);
                g2.setColor(new Color(0x2BC862));
                g2.fill(circle);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(circle);
                Path2D tick = new Path2D.Double();
                tick.moveTo(cx - 14, cy + 1);
                tick.lineTo(cx - 4, cy + 11);
                tick.lineTo(cx + 15, cy - 9);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tick);
                String words = Assets.Texts.get("phones.connected").toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.comicFont(22f, words));
                g2.setColor(INK);
                g2.drawString(words, (float) (cx - g2.getFontMetrics().stringWidth(words) / 2.0), (float) (cy + 64));
            } else {
                RoundRectangle2D box = new RoundRectangle2D.Double(left + 1.5, top + 1.5, side - 3, side - 3, 16, 16);
                g2.setColor(Keys.dark() ? new Color(0x34314D) : new Color(0xF4F2FA));
                g2.fill(box);
                g2.setColor(new Color(0xA9A3C6));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
                Theme.drawIcon(g2, "feature_dice_king", w / 2.0, h / 2.0, 84);
            }
            g2.dispose();
        }
    }

    /**
     * In an online room, the row of another player: the panther, the name, and how the player plays.
     */
    private static final class OtherRow extends JComponent {

        private final Other other;

        OtherRow(Other other) {
            this.other = other;
            setPreferredSize(new Dimension(400, 44));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 6, 12, 12);
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1.5, 4.5, w - 3, h - 6, 12, 12));
            g2.setColor(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            double cy = (h - 3) / 2.0;
            Theme.Panther.paintAvatar(g2, leftToRight ? 26 : w - 26, cy, 28, new Color(other.rgb()), 0);
            g2.setFont(Theme.Fonts.baseFont(14, true));
            FontMetrics fm = g2.getFontMetrics();
            float baseline = (float) (cy + fm.getAscent() / 2.0 - 2);
            g2.setColor(PlayerParts.words());
            g2.drawString(other.name(), leftToRight ? 48 : w - 48 - fm.stringWidth(other.name()), baseline);
            String status = statusOf(other);
            g2.setFont(Theme.Fonts.baseFont(12.5f, true));
            fm = g2.getFontMetrics();
            Color tone = other.phone() ? new Color(0x16A34A) : new Color(0xB7791F);
            int wide = fm.stringWidth(status);
            int x = leftToRight ? w - 18 - wide : 18 + 14;
            g2.setColor(tone);
            g2.fill(new Ellipse2D.Double(x - 14, cy - 4, 8, 8));
            g2.drawString(status, x, baseline);
            g2.dispose();
        }
    }

    /**
     * Shows the code of a player who chose Phone, and whether the phone is connected.
     *
     * @param row       the number of the player, from 0
     * @param code      the code as it is typed on the phone page
     * @param address   the address the QR code holds
     * @param connected {@code true} once the phone is connected
     */
    public void showPad(int row, String code, String address, boolean connected) {
        Card card = shown.get(row);
        card.choice = Choice.PHONE;
        card.code = code;
        card.connected = connected;
        card.note = "";
        try {
            card.qr = QrCode.of(address);
        } catch (IllegalArgumentException e) {
            // An address too long for a QR code: the signs of the code do the same.
            card.qr = null;
        }
        card.sync();
    }

    /**
     * Puts a player back to This PC, with a line that says why if the Panther server gave no code.
     *
     * @param row  the number of the player, from 0
     * @param note the line, or an empty text
     */
    public void showThisPc(int row, String note) {
        Card card = shown.get(row);
        card.choice = Choice.THIS_PC;
        card.code = "";
        card.qr = null;
        card.connected = false;
        card.note = note == null ? "" : note;
        card.sync();
    }

    /**
     * @param row the number of a player, from 0
     * @return how that player plays
     */
    public Choice choiceOf(int row) {
        return shown.get(row).choice;
    }

    /**
     * @param row the number of a player, from 0
     * @return what the card of that player says: the code and whether the phone is connected, or that the player
     *         plays at the computer
     */
    public String wordsOf(int row) {
        return shown.get(row).words();
    }

    /**
     * @param row the number of a player, from 0
     * @return {@code true} if the card of that player shows a QR code
     */
    public boolean hasQr(int row) {
        Card card = shown.get(row);
        return card.choice == Choice.PHONE && card.qr != null && !card.connected;
    }

    /**
     * The slanted pink banner with the title.
     */
    private static final class Banner extends JComponent {

        private String words = "";

        Banner(String text) {
            setWords(text);
        }

        void setWords(String text) {
            words = text.toUpperCase(Locale.ROOT);
            FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(40f, words));
            setPreferredSize(new Dimension(fm.stringWidth(words) + 64, 70));
            revalidate();
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.rotate(Math.toRadians(-1.5), getWidth() / 2.0, getHeight() / 2.0);
            RoundRectangle2D face = new RoundRectangle2D.Double(6, 6, getWidth() - 12, getHeight() - 18, 16, 16);
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(6, 10, getWidth() - 12, getHeight() - 18, 16, 16));
            g2.setPaint(new GradientPaint(0, 0, new Color(0xF053BC), getWidth(), 0, new Color(0x905DF6)));
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(face);
            Font font = Theme.Fonts.comicFont(40f, words);
            // A text layout puts the letters of Hebrew and Arabic in their reading order; plain glyphs do not.
            java.awt.font.TextLayout layout = new java.awt.font.TextLayout(words, font, g2.getFontRenderContext());
            Shape letters = layout.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(
                    (getWidth() - layout.getAdvance()) / 2.0, getHeight() / 2.0 + 10));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(letters);
            g2.setColor(Color.WHITE);
            g2.fill(letters);
            g2.dispose();
        }
    }

    /**
     * The card of one player: the panther and the name, the choice, and under it the code, the tick or the computer.
     */
    private final class Card extends JPanel {

        private final int row;
        private final Player.Setup player;
        private final Color color;
        private Choice choice = Choice.THIS_PC;
        private String code = "";
        private QrCode qr;
        private boolean connected;
        private String note = "";
        private final ReportParts.Pill phoneKey = new ReportParts.Pill(Assets.Texts.get("phones.phone"),
                new Color(0xD5CFF1));
        private final ReportParts.Pill pcKey = new ReportParts.Pill(Assets.Texts.get("phones.thisPc"),
                new Color(0xD5CFF1));
        private final JComponent body = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                paintBody((Graphics2D) g, getWidth(), getHeight());
            }
        };

        Card(int row, Player.Setup player) {
            super(new BorderLayout(0, 10));
            this.row = row;
            this.player = player;
            this.color = new Color(player.color() == null ? 0x2EE66B : player.color().rgb());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(16, 12, 20, 12));
            JPanel north = new JPanel(new BorderLayout(0, 10));
            north.setOpaque(false);
            JPanel who = new JPanel(new BorderLayout(10, 0));
            who.setOpaque(false);
            who.add(new PlayerParts.Avatar(color, 58, false), BorderLayout.LINE_START);
            JPanel names = new JPanel();
            names.setOpaque(false);
            names.setLayout(new BoxLayout(names, BoxLayout.PAGE_AXIS));
            names.add(PlayerParts.label(Assets.Texts.get("phones.player", row + 1).toUpperCase(Locale.ROOT), 11f,
                    true, smallWords()));
            names.add(PlayerParts.comic(player.trimmedName(), 28f, Theme.mix(color, Color.BLACK, 0.8)));
            who.add(names, BorderLayout.CENTER);
            north.add(who, BorderLayout.NORTH);
            if (player.computer() == null) {
                JPanel pills = new JPanel(new GridLayout(1, 2, 4, 0));
                pills.setOpaque(false);
                phoneKey.setName("phone " + row);
                pcKey.setName("thisPc " + row);
                for (ReportParts.Pill key : new ReportParts.Pill[]{phoneKey, pcKey}) {
                    key.setFont(Theme.Fonts.baseFont(12, true));
                    pills.add(key);
                }
                phoneKey.addActionListener(e -> tell(l -> l.phoneWanted(row, true)));
                pcKey.addActionListener(e -> tell(l -> l.phoneWanted(row, false)));
                // Two keys of one width; the width of their row also decides how wide a card must be.
                pills.setPreferredSize(new Dimension(3 * PILL_WIDTH + 8, 36));
                north.add(pills, BorderLayout.SOUTH);
            }
            add(north, BorderLayout.NORTH);
            add(body, BorderLayout.CENTER);
            sync();
        }

        void sync() {
            phoneKey.setChosen(choice == Choice.PHONE);
            pcKey.setChosen(choice == Choice.THIS_PC);
            repaint();
        }

        String words() {
            if (player.computer() != null) {
                return Assets.Texts.get("phones.cpu");
            }
            if (choice == Choice.THIS_PC) {
                return note.isEmpty() ? Assets.Texts.get("phones.onPc", player.trimmedName()) : note;
            }
            return connected ? Assets.Texts.get("phones.connected") + ". "
                    + Assets.Texts.get("phones.rolls", player.trimmedName())
                    : code + ". " + Assets.Texts.get("phones.waiting", player.trimmedName());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(3, 3, getWidth() - 6, getHeight() - 11, 22, 22);
            g2.setColor(new Color(36, 32, 58, 60));
            g2.fill(new RoundRectangle2D.Double(3, 8, getWidth() - 6, getHeight() - 11, 22, 22));
            g2.setColor(Keys.dark() ? new Color(0x2A2740) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(5.5f));
            g2.draw(face);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(face);
            g2.dispose();
        }

        private void paintBody(Graphics2D g, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 16, 16);
            boolean cpu = player.computer() != null;
            boolean phone = !cpu && choice == Choice.PHONE;
            if (phone && connected) {
                g2.setColor(new Color(0xECFFF3));
                g2.fill(box);
                g2.setColor(new Color(0x45D27F));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
                double cy = h / 2.0 - 34;
                Ellipse2D circle = new Ellipse2D.Double(w / 2.0 - 32, cy - 32, 64, 64);
                g2.setColor(new Color(0x2BC862));
                g2.fill(circle);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(circle);
                Path2D tick = new Path2D.Double();
                tick.moveTo(w / 2.0 - 14, cy + 1);
                tick.lineTo(w / 2.0 - 4, cy + 11);
                tick.lineTo(w / 2.0 + 15, cy - 9);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tick);
                center(g2, Assets.Texts.get("phones.connected").toUpperCase(Locale.ROOT), w, cy + 64, 24f, true, INK);
                center(g2, Assets.Texts.get("phones.rolls", player.trimmedName()), w, cy + 88, 13f, false,
                        new Color(0x3B3556));
            } else if (phone) {
                paintStage(g2, box, w, h, color);
                double top;
                if (qr != null) {
                    // The code on a white tile with an ink frame and a hard shadow in the color of the player;
                    // the white rim a reader needs around the code stays.
                    int room = (int) Math.max(60, Math.min(w - 56, h - 118));
                    int module = Math.max(2, room / (qr.size() + 4));
                    int side = module * qr.size();
                    double x = (w - side) / 2.0;
                    double y = Math.max(18 + 2 * module, (h - 76 - side) / 2.0);
                    double rim = 2.0 * module + 6;
                    RoundRectangle2D tile = new RoundRectangle2D.Double(x - rim, y - rim, side + 2 * rim,
                            side + 2 * rim, 18, 18);
                    g2.setColor(Theme.mix(color, Color.BLACK, 0.62));
                    g2.fill(new RoundRectangle2D.Double(tile.getX() + 5, tile.getY() + 6, tile.getWidth(),
                            tile.getHeight(), 18, 18));
                    g2.setColor(Color.WHITE);
                    g2.fill(tile);
                    g2.setColor(INK);
                    g2.setStroke(new BasicStroke(3f));
                    g2.draw(tile);
                    paintQr(g2, qr, x, y, module);
                    top = tile.getMaxY() + 12;
                } else {
                    top = h / 2.0 - 34;
                }
                // The signs of the code on a pill in the color of the player, as on a ticket.
                Font codeFont = Theme.Fonts.comicFont(26f, code);
                FontMetrics cm = g2.getFontMetrics(codeFont);
                double pillWide = Math.min(w - 24, cm.stringWidth(code) + 44);
                RoundRectangle2D pill = new RoundRectangle2D.Double((w - pillWide) / 2.0, top, pillWide, 36, 36, 36);
                g2.setColor(INK);
                g2.fill(new RoundRectangle2D.Double(pill.getX() + 2, pill.getY() + 4, pillWide, 36, 36, 36));
                g2.setPaint(new GradientPaint((float) pill.getX(), 0, Theme.mix(color, Color.WHITE, 0.55),
                        (float) pill.getMaxX(), 0, color));
                g2.fill(pill);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.4f));
                g2.draw(pill);
                Theme.Comic.outlinedText(g2, code, codeFont, w / 2.0,
                        top + (36 + cm.getAscent() - cm.getDescent()) / 2.0, Color.WHITE, 3.4f);
                center(g2, Assets.Texts.get("phones.waiting", player.trimmedName()), w, top + 60, 12.5f, false,
                        Keys.dark() ? new Color(0xDAD6F2) : new Color(0x3B3556));
            } else {
                paintStage(g2, box, w, h, new Color(0x8B7FD6));
                Theme.drawIcon(g2, cpu ? "feature_game_bot" : "feature_dice_king", w / 2.0, h / 2.0 - 30, 64);
                center(g2, (cpu ? Assets.Texts.get("phones.cpu") : Assets.Texts.get("phones.thisPc"))
                        .toUpperCase(Locale.ROOT), w, h / 2.0 + 34, 22f, true, PlayerParts.words());
                if (!cpu) {
                    center(g2, note.isEmpty() ? Assets.Texts.get("phones.onPc", player.trimmedName()) : note, w,
                            h / 2.0 + 58, 12.5f, false, note.isEmpty() ? smallWords()
                                    : Keys.dark() ? new Color(0xFCA5A5) : new Color(0xB91C1C));
                }
            }
            g2.dispose();
        }

        /**
         * The inside of a card in the look of the game: a soft field in a tone (the color of the player, or a
         * quiet violet), with faint dots, a glow from above and a thin frame in the tone.
         */
        private void paintStage(Graphics2D g2, RoundRectangle2D box, int w, int h, Color tone) {
            Color base = Keys.dark() ? new Color(0x221F3A) : Color.WHITE;
            g2.setPaint(new GradientPaint(0, 0, Theme.mix(tone, base, Keys.dark() ? 0.30 : 0.22), 0, h,
                    Theme.mix(tone, base, Keys.dark() ? 0.10 : 0.06)));
            g2.fill(box);
            Shape before = g2.getClip();
            g2.clip(box);
            g2.setColor(Theme.alpha(tone, Keys.dark() ? 0.16 : 0.20));
            for (double y = 10; y < h; y += 14) {
                for (double x = 10 + (Math.round(y / 14) % 2 == 0 ? 0 : 7); x < w; x += 14) {
                    g2.fill(new Ellipse2D.Double(x - 1.6, y - 1.6, 3.2, 3.2));
                }
            }
            g2.setPaint(new RadialGradientPaint(new java.awt.geom.Point2D.Double(w / 2.0, h * 0.42),
                    (float) Math.max(40, Math.min(w, h) * 0.62), new float[]{0f, 1f},
                    new Color[]{Theme.alpha(Color.WHITE, Keys.dark() ? 0.10 : 0.55), Theme.alpha(Color.WHITE, 0)}));
            g2.fillRect(0, 0, w, h);
            g2.setClip(before);
            g2.setColor(Theme.mix(tone, INK, Keys.dark() ? 0.75 : 0.55));
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(box);
        }

        private void center(Graphics2D g2, String words, int w, double baseline, float size, boolean comic,
                            Color color) {
            g2.setFont(comic ? Theme.Fonts.comicFont(size, words) : Theme.Fonts.baseFont(size, true));
            FontMetrics fm = g2.getFontMetrics();
            // A long line is made smaller until it fits the card.
            while (fm.stringWidth(words) > w - 16 && size > 9) {
                size -= 0.5f;
                g2.setFont(g2.getFont().deriveFont(size));
                fm = g2.getFontMetrics();
            }
            g2.setColor(color);
            g2.drawString(words, (float) ((w - fm.stringWidth(words)) / 2.0), (float) baseline);
        }
    }
}
