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
 * two big bubble cards — "I'm a Guest" and "I'm the Admin" — and a smaller red Exit card in the middle under them. The guest card goes straight to the main menu; the admin card opens
 * the admin login. The Settings gear of the window is there too, so the appearance and language can be changed before
 * logging in. Guests never see admin features.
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
         * The administrator wants to log in.
         */
        void adminLoginChosen();

        /**
         * The Exit button was pressed.
         */
        void exitChosen();
    }

    private final Widgets.Button guest = new Widgets.Button(Assets.Texts.get("welcome.guestGo"), Theme.neonCyan(), true);
    private final Widgets.Button admin = new Widgets.Button(Assets.Texts.get("welcome.adminGo"), Theme.Brand.PINK,
            true);
    private final Widgets.Button exit = new Widgets.Button(Assets.Texts.get("common.exit"), Theme.error(), true);
    private final Widgets.Logo logo = new Widgets.Logo(190);
    private final List<ActionListener> onGuest = new ArrayList<>();
    private final List<ActionListener> onAdmin = new ArrayList<>();
    private final List<ActionListener> onExit = new ArrayList<>();

    /**
     * Builds the entry screen: the logo, the question, and the three cards.
     */
    public WelcomePanel() {
        super(new BorderLayout());
        guest.setGradient(new Color(0x2563EB), new Color(0x38BDF8));
        admin.setGradient(new Color(0xE83E8C), new Color(0xFF8FC8));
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

        EntryCard guestCard = new EntryCard(new Color(0x3B82F6), new PantherGroup(96),
                Assets.Texts.get("welcome.guestTitle"), new Color(0x2563EB), new Color(0x38BDF8),
                Assets.Texts.get("welcome.guestText"), guest, 230, onGuest);
        EntryCard adminCard = new EntryCard(Theme.Brand.PINK, new JLabel(Theme.iconOf("feature_quiz_master", 100)),
                Assets.Texts.get("welcome.adminTitle"), new Color(0xE83E8C), new Color(0xFF8FC8),
                Assets.Texts.get("welcome.adminText"), admin, 230, onAdmin);
        EntryCard exitCard = new EntryCard(Theme.error(), new ExitSign(58), Assets.Texts.get("welcome.exitTitle"),
                Theme.Brand.RED, new Color(0xFF7AA8), Assets.Texts.get("welcome.exitText"), exit, 200, onExit);

        // The two choices side by side, and the smaller Exit card in the middle under them. The column never makes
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
        c.insets = new Insets(20, 0, 0, 0);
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
            setBorder(BorderFactory.createEmptyBorder(26, 36, 40, 48));
            boolean narrow = textWidth < 210;
            button.setPreferredSize(null);
            button.setFont(Theme.Fonts.baseFont(17, true));
            button.setBorder(BorderFactory.createEmptyBorder(9, 36, 9, 36));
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
            pictureBox.setPreferredSize(new Dimension(narrow ? 84 : 132, 110));
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            for (JComponent part : new JComponent[]{heading, body, button}) {
                part.setAlignmentX(Component.CENTER_ALIGNMENT);
            }
            texts.add(heading);
            texts.add(Box.createVerticalStrut(10));
            texts.add(body);
            texts.add(Box.createVerticalStrut(20));
            texts.add(button);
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
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double lift = 4 * hover;
            RoundRectangle2D card = new RoundRectangle2D.Double(4, 4 - lift, getWidth() - 16, getHeight() - 18, 34, 34);
            RoundRectangle2D under = new RoundRectangle2D.Double(12, 14, card.getWidth(), card.getHeight(), 34, 34);
            g2.setColor(Theme.Comic.candyColor(shadow));
            g2.fill(under);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(3f));
            g2.draw(under);
            g2.setColor(Decor.face());
            g2.fill(card);
            g2.setStroke(new BasicStroke(4f));
            g2.draw(card);
            g2.dispose();
        }
    }

    /**
     * The sign of the Exit card: a red glowing circle with a power symbol.
     */
    private static final class ExitSign extends JComponent {

        /**
         * @param size diameter in pixels
         */
        ExitSign(int size) {
            setPreferredSize(new Dimension(size + 20, size));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double d = Math.min(getWidth() - 20, getHeight()) - 6;
            double x = (getWidth() - d) / 2;
            double y = (getHeight() - d) / 2;
            Color red = Theme.error();
            Theme.Glow.paintHalo(g2, x + d / 2, y + d / 2, d * 0.62, red, 0.45);
            g2.setPaint(new GradientPaint(0, (float) y, new Color(0xFF7A8C), 0, (float) (y + d), new Color(0xD11F3F)));
            g2.fill(new java.awt.geom.Ellipse2D.Double(x, y, d, d));
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(3f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(x, y, d, d));
            // The power symbol: an open ring and a bar through its gap.
            double r = d * 0.26;
            double cx = x + d / 2;
            double cy = y + d / 2 + d * 0.03;
            g2.setColor(Color.WHITE);
            // A sign squeezed to nothing has no symbol to draw.
            if (d <= 0) {
                g2.dispose();
                return;
            }
            g2.setStroke(new BasicStroke((float) (d * 0.085), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new java.awt.geom.Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 125, 290, java.awt.geom.Arc2D.OPEN));
            g2.draw(new java.awt.geom.Line2D.Double(cx, cy - r * 1.25, cx, cy - r * 0.2));
            g2.dispose();
        }
    }

    /**
     * Three overlapping player panthers (blue, pink, green) for the guest card.
     */
    private static final class PantherGroup extends JComponent {

        /**
         * @param size height in pixels
         */
        PantherGroup(int size) {
            setPreferredSize(new Dimension((int) (size * 1.3), size));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Side by side with only a little overlap, all three whole and inside the component (glow included).
            double size = Math.min(getHeight() * 0.56, getWidth() / 2.5);
            double cy = getHeight() / 2.0;
            double step = size * 0.74;
            double cx = getWidth() / 2.0;
            Theme.Panther.paintAvatar(g2, cx - step, cy + size * 0.06, size * 0.92, Theme.Brand.PINK, 0.25);
            Theme.Panther.paintAvatar(g2, cx + step, cy + size * 0.06, size * 0.92, new Color(0x2EE66B), 0.25);
            Theme.Panther.paintAvatar(g2, cx, cy - size * 0.04, size, new Color(0x3D9BFF), 0.45);
            g2.dispose();
        }
    }

}
