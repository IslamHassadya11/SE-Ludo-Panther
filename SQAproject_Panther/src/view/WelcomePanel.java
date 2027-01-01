package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * First screen (TD-09): the Panther Ludo logo, "Who's playing today?" in comic letters over a pink and blue ribbon,
 * two big bubble cards — "I'm a Player" and "I'm the Admin" — and a smaller red Exit card in the middle under them.
 * The player card has two keys: Play as guest goes straight to the main menu, and Log in opens the login of a player
 * with a profile on the Panther server. The admin card opens the admin login. The Settings gear of the window is
 * there too, so the appearance and language can be changed before logging in. Guests and players never see admin
 * features.
 */
public final class WelcomePanel extends Widgets.Background {

    /**
     * Receives the choices made on the welcome screen.
     */
    public interface Listener {

        /**
         * A guest wants to play.
         */
        void guestChosen();

        /**
         * A player wants to log in to the profile on the Panther server, or to register one.
         */
        void playerLoginChosen();

        /**
         * The administrator wants to log in.
         */
        void adminLoginChosen();

        /**
         * The Exit button was pressed.
         */
        void exitChosen();
    }

    private final Widgets.Button guest = new Widgets.Button(Assets.Texts.get("welcome.guestGo"), Theme.neonCyan(), true);
    private final Widgets.Button player = new Widgets.Button(Assets.Texts.get("welcome.playerGo"),
            new Color(0x8B5CF6), true);
    private final Widgets.Button admin = new Widgets.Button(Assets.Texts.get("welcome.adminGo"), Theme.Brand.PINK,
            true);
    private final Widgets.Button exit = new Widgets.Button(Assets.Texts.get("common.exit"), Theme.error(), true);
    private final Widgets.Logo logo = new Widgets.Logo(190);
    private final List<ActionListener> onGuest = new ArrayList<>();
    private final List<ActionListener> onPlayer = new ArrayList<>();
    private final List<ActionListener> onAdmin = new ArrayList<>();
    private final List<ActionListener> onExit = new ArrayList<>();

    /**
     * Builds the entry screen: the logo, the question, and the three cards.
     */
    public WelcomePanel() {
        super(new BorderLayout());
        guest.setGradient(new Color(0x2563EB), new Color(0x38BDF8));
        player.setText(Assets.Texts.get("welcome.adminGo"));
        player.setGradient(new Color(0xE83E8C), new Color(0xFF8FC8));
        admin.setGradient(new Color(0xE83E8C), new Color(0xFF8FC8));
        // The two Log in keys carry the same words; their names tell them apart.
        guest.setName("playAsGuest");
        player.setName("playerLogin");
        admin.setName("adminLogin");
        player.addActionListener(e -> runAction(onPlayer));
        exit.setGradient(Theme.Brand.RED, new Color(0xFF7AA8));
        guest.addActionListener(e -> runAction(onGuest));
        admin.addActionListener(e -> runAction(onAdmin));
        exit.addActionListener(e -> runAction(onExit));
        build();
    }

    /**
     * Arranges the screen: the logo, the question and its ribbon over two cards side by side with the exit card under
     * them.
     */
    private void build() {
        removeAll();
        buildForComputer();
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    private void buildForComputer() {
        JPanel center = new JPanel(new GridBagLayout());
        center.setOpaque(false);
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));

        JComponent title = new Decor.ComicTitle(Assets.Texts.get("welcome.who"), 50f);
        // The line under the title on a pink and blue ribbon, without its full stop.
        JComponent ribbon = new Decor.Ribbon(Assets.Texts.get("welcome.pick").replace(".", "")
                .toUpperCase(Locale.ROOT), 18f);

        // Two ways in: as a guest, or logged in. The one Log in leads to the login of the players; the admin
        // goes on from there to the login of the admin.
        EntryCard guestCard = new EntryCard(Theme.neonCyan(), new JLabel(Theme.iconOf("welcome_guest", 128)),
                Assets.Texts.get("welcome.guestGo"), new Color(0x2563EB), new Color(0x38BDF8),
                Assets.Texts.get("welcome.guestLine"), guest, 230, onGuest);
        EntryCard adminCard = new EntryCard(Theme.Brand.PINK, new JLabel(Theme.iconOf("welcome_login", 128)),
                Assets.Texts.get("welcome.adminGo"), new Color(0xE83E8C), new Color(0xFF8FC8),
                Assets.Texts.get("welcome.loginLine"), player, 230, onPlayer);
        EntryCard exitCard = new EntryCard(Theme.error(), new ExitSign(96), Assets.Texts.get("welcome.exitTitle"),
                Theme.Brand.RED, new Color(0xFF7AA8), Assets.Texts.get("welcome.exitText"), exit, 300, onExit);

        // The two choices side by side, and the low Exit card in the middle under them, with some room between. The column never makes
        // them smaller than they need to be: their size is measured again whenever it is asked for, because the
        // comic letters of Hebrew and Arabic are taller than the English ones.
        JPanel cards = new JPanel(new GridBagLayout()) {
            @Override
            public Dimension getMaximumSize() {
                return getPreferredSize();
            }
        };
        cards.setOpaque(false);
        JPanel two = new JPanel(new GridLayout(1, 2, 34, 0));
        two.setOpaque(false);
        two.add(guestCard);
        two.add(adminCard);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        cards.add(two, c);
        c.gridy = 1;
        c.insets = new Insets(36, 0, 0, 0);
        c.fill = GridBagConstraints.NONE;
        cards.add(exitCard, c);

        logo.setLogoSize(190);
        for (JComponent part : new JComponent[]{logo, title, ribbon, cards}) {
            part.setAlignmentX(Component.CENTER_ALIGNMENT);
        }
        column.add(logo);
        column.add(title);
        column.add(Box.createVerticalStrut(4));
        column.add(ribbon);
        column.add(Box.createVerticalStrut(26));
        column.add(cards);
        center.add(column);
        add(center, BorderLayout.CENTER);
    }

    /**
     * Keeps the logo the right size for the height of the window.
     */
    @Override
    public void doLayout() {
        // The logo grows with the window (up to its full sharp size) and shrinks on small screens.
        // It also shrinks on low windows (e.g. a laptop at 150% scaling), so Exit always stays on the screen.
        // The height that is really visible (the screen may sit in a scroll pane that is as tall as the screen asks),
        // so a low window makes the logo smaller instead of scrolling.
        Container visible = SwingUtilities.getAncestorOfClass(JViewport.class, this);
        int height = visible != null && visible.getHeight() > 0 ? visible.getHeight() : getHeight();
        // In a low window the logo gives up more of its room, so the cards and Exit fit.
        int size = (int) Math.max(64, Math.min(240, height * (height < 760 ? 0.11 : 0.17)));
        if (size != logo.getPreferredSize().width) {
            logo.setLogoSize(size);
            // The column around the logo keeps the sizes it measured last; it must measure the new size now.
            for (Container part = logo.getParent(); part != null && part != this; part = part.getParent()) {
                part.invalidate();
            }
            // The screen is shorter now: the scroll pane around it measures it again.
            SwingUtilities.invokeLater(this::revalidate);
        }
        super.doLayout();
    }

    /**
     * Tells the listeners that a card was chosen.
     */
    private static void runAction(List<ActionListener> listeners) {
        ActionEvent event = new ActionEvent(WelcomePanel.class, ActionEvent.ACTION_PERFORMED, "enter");
        listeners.forEach(l -> l.actionPerformed(event));
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        onGuest(e -> listener.guestChosen());
        onPlayer.add(e -> listener.playerLoginChosen());
        onAdminLogin(e -> listener.adminLoginChosen());
        onExit.add(e -> listener.exitChosen());
    }

    /**
     * @param l handler for "I'm a Guest"
     */
    private void onGuest(ActionListener l) {
        onGuest.add(l);
    }

    /**
     * @param l handler for "I'm the Admin"
     */
    private void onAdminLogin(ActionListener l) {
        onAdmin.add(l);
    }

    /**
     * One choice: a white bubble card with an ink frame and a hard shadow in its color. The picture is at the start;
     * the comic title, what the choice allows and the button are in the middle. The whole card can be clicked; it
     * lifts a little under the mouse.
     */
    private static final class EntryCard extends JPanel {

        private final Color shadow;
        private double hover;
        private double hoverTarget;
        private final Timer animation = new Timer(16, e -> step());

        /**
         * @param shadow    color of the hard shadow
         * @param picture   the picture at the start of the card
         * @param title     comic title
         * @param from      first color of the title
         * @param to        second color of the title
         * @param text      what the choice does
         * @param button    the card's button
         * @param textWidth width of the text in pixels; a narrow card gets a smaller title and picture room
         * @param listeners told when the card is clicked
         */
        EntryCard(Color shadow, JComponent picture, String title, Color from, Color to, String text,
                  Widgets.Button button, int textWidth, List<ActionListener> listeners) {
            super(new BorderLayout(26, 0));
            this.shadow = shadow;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hoverTarget = 1;
                    animation.start();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoverTarget = 0;
                    animation.start();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    Assets.Sound.play(Assets.Sound.Effect.CLICK);
                    runAction(listeners);
                }
            });
            // The Exit card is a low card in one row: its sign, the title over its line, and the key at the end.
            boolean row = picture instanceof ExitSign;
            setBorder(row ? BorderFactory.createEmptyBorder(20, 30, 34, 44)
                    : BorderFactory.createEmptyBorder(26, 36, 40, 48));
            boolean narrow = textWidth < 210 || row;
            button.setPreferredSize(null);
            button.setFont(Theme.Fonts.baseFont(row ? 20 : 17, true));
            button.setBorder(row ? BorderFactory.createEmptyBorder(11, 54, 11, 54)
                    : BorderFactory.createEmptyBorder(9, 36, 9, 36));
            JComponent heading = new Decor.GradientText(title, narrow ? 30f : 40f, from, to);
            JLabel body = new JLabel("<html><div style='text-align:center;width:" + textWidth + "px'>" + text
                    + "</div></html>");
            body.setFont(Theme.Fonts.baseFont(16, false));
            body.setForeground(Theme.text());
            body.setHorizontalAlignment(SwingConstants.CENTER);
            // The picture keeps a fixed room, so it never reaches past the card in any language.
            JPanel pictureBox = new JPanel(new GridBagLayout());
            pictureBox.setOpaque(false);
            pictureBox.add(picture);
            // A picture that is larger than the usual room gets the room it needs.
            Dimension room = picture.getPreferredSize();
            pictureBox.setPreferredSize(new Dimension(Math.max(narrow ? 84 : 132, room.width),
                    Math.max(110, room.height)));
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            for (JComponent part : new JComponent[]{heading, body, button}) {
                part.setAlignmentX(Component.CENTER_ALIGNMENT);
            }
            texts.add(heading);
            texts.add(Box.createVerticalStrut(row ? 6 : 10));
            texts.add(body);
            if (row) {
                JPanel keyBox = new JPanel(new GridBagLayout());
                keyBox.setOpaque(false);
                keyBox.add(button);
                add(keyBox, BorderLayout.LINE_END);
            } else {
                texts.add(Box.createVerticalStrut(20));
                texts.add(button);
            }
            add(pictureBox, BorderLayout.LINE_START);
            JPanel middle = new JPanel(new GridBagLayout());
            middle.setOpaque(false);
            middle.add(texts);
            add(middle, BorderLayout.CENTER);
        }

        /**
         * Moves the hover animation one frame on.
         */
        private void step() {
            hover += (hoverTarget - hover) * 0.25;
            if (Math.abs(hover - hoverTarget) < 0.02) {
                hover = hoverTarget;
                animation.stop();
            }
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintBubble(g, this, shadow, 4 * hover);
        }
    }

    /**
     * Paints the white bubble of a card with its ink frame and the hard shadow in the card's color.
     *
     * @param g      graphics
     * @param card   the card
     * @param shadow color of the hard shadow
     * @param lift   how many pixels the card is lifted under the mouse
     */
    private static void paintBubble(Graphics g, JComponent card, Color shadow, double lift) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        RoundRectangle2D face = new RoundRectangle2D.Double(4, 4 - lift, card.getWidth() - 16, card.getHeight() - 18,
                34, 34);
        RoundRectangle2D under = new RoundRectangle2D.Double(12, 14, face.getWidth(), face.getHeight(), 34, 34);
        g2.setColor(Theme.Comic.candyColor(shadow));
        g2.fill(under);
        g2.setColor(Theme.Comic.inkColor());
        g2.setStroke(new BasicStroke(3f));
        g2.draw(under);
        g2.setColor(Decor.face());
        g2.fill(face);
        g2.setStroke(new BasicStroke(4f));
        g2.draw(face);
        g2.dispose();
    }

    /**
     * The player's card: the comic title, two lines of what a player can do, and two ways in side by side, each a
     * round panther over its key: the blue panther over Play as guest and the pink panther over Log in.
     */
    private static final class PlayerCard extends JPanel {

        /**
         * @param guest the Play as guest key
         * @param login the Log in key
         */
        PlayerCard(Widgets.Button guest, Widgets.Button login) {
            super(new GridBagLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(14, 28, 32, 40));
            JComponent heading = new Decor.GradientText(Assets.Texts.get("welcome.playerTitle"), 40f,
                    new Color(0x2563EB), new Color(0x38BDF8));
            JLabel body = new JLabel("<html><div style='text-align:center'>" + Assets.Texts.get("welcome.playerText1")
                    + "<br>" + Assets.Texts.get("welcome.playerText2") + "</div></html>");
            body.setFont(Theme.Fonts.baseFont(16, false));
            body.setForeground(Theme.text());
            body.setHorizontalAlignment(SwingConstants.CENTER);
            // The two ways stand close enough for the screen to fit a window 1280 wide in every language.
            JPanel ways = new JPanel(new GridLayout(1, 2, 16, 0));
            ways.setOpaque(false);
            ways.add(way(new Color(0x3D9BFF), guest));
            ways.add(way(Theme.Brand.PINK, login));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            add(heading, c);
            c.gridy = 1;
            add(body, c);
            c.gridy = 2;
            c.insets = new Insets(6, 0, 0, 0);
            add(ways, c);
        }

        /**
         * @param color the color of the panther
         * @param key   the key under it
         * @return one way in: the round panther over its key
         */
        private static JComponent way(Color color, Widgets.Button key) {
            key.setPreferredSize(null);
            key.setFont(Theme.Fonts.baseFont(17, true));
            key.setBorder(BorderFactory.createEmptyBorder(9, 30, 9, 30));
            JComponent panther = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, getHeight() - 6, color, 0.3);
                    g2.dispose();
                }
            };
            panther.setPreferredSize(new Dimension(52, 52));
            JPanel column = new JPanel(new BorderLayout(0, 4));
            column.setOpaque(false);
            column.add(panther, BorderLayout.CENTER);
            column.add(key, BorderLayout.PAGE_END);
            return column;
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintBubble(g, this, new Color(0x3B82F6), 0);
        }
    }

    /**
     * The picture of the Exit card: the red panther at the door.
     */
    private static final class ExitSign extends JLabel {

        /**
         * @param size width and height in pixels
         */
        ExitSign(int size) {
            super(Theme.iconOf("welcome_exit", size));
        }
    }

}
