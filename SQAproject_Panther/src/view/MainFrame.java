package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;

/**
 * The single application window; screens are swapped with a {@link CardLayout}. A change of screen is a quick fade:
 * the new screen is there (and usable) at once while the old one fades away over it.
 * <p>The Settings gear floats above every screen in the top corner (on the right, or on the left in Hebrew and
 * Arabic). The Settings screen hides it.
 */
public final class MainFrame extends JFrame {

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private Runnable onCloseRequested = this::dispose;
    private final FadeTransition transition = new FadeTransition();
    private String current;
    private final Widgets.GearButton settingsButton = new Widgets.GearButton(50);
    /** The picture of who is at the computer, beside the gear on the screens that do not show it themselves. */
    private final SessionBadge sessionBadge = new SessionBadge(44);
    private boolean badgeVisible;
    /**
     * The helper panther, on every screen: beside the gear and the picture, on their inner side. The game screen
     * has its own key beside Rules, so this one hides there.
     */
    private final HelperKey helperKey = new HelperKey(44);

    /**
     * Creates the window sized for 1280×720 screens (NFR-01).
     */
    public MainFrame() {
        super(Assets.Texts.get("app.window"));
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onCloseRequested.run();
            }
        });
        showProgramIcon();
        content.setBackground(Theme.background());
        setContentPane(content);
        setGlassPane(transition);
        getLayeredPane().add(settingsButton, JLayeredPane.PALETTE_LAYER);
        getLayeredPane().add(sessionBadge, JLayeredPane.PALETTE_LAYER);
        getLayeredPane().add(helperKey, JLayeredPane.PALETTE_LAYER);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                placeCornerButtons();
            }
        });
        // Never bigger than the free part of the user's screen, even on a small or highly scaled screen.
        Rectangle usable = Widgets.ScreenFit.usableArea(null);
        setMinimumSize(new Dimension(Math.min(1024, usable.width), Math.min(640, usable.height)));
        // It opens large enough for the board, the side panel with one-line game actions and the test panel.
        setSize(new Dimension(Math.min(1440, usable.width), Math.min(900, usable.height)));
        setLocationRelativeTo(null);
    }

    /**
     * Shows the game's own panther icon in the title bar and the taskbar, in place of the plain Java icon. The
     * dialogs of this window show it too. On a system with a dock (macOS) the dock gets the largest picture.
     */
    private void showProgramIcon() {
        java.util.List<Image> icons = Assets.Images.appIcons();
        if (icons.isEmpty()) {
            return;
        }
        setIconImages(icons);
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                Taskbar.getTaskbar().setIconImage(icons.get(icons.size() - 1));
            }
        } catch (UnsupportedOperationException | SecurityException e) {
            // The window still has its icon; only the dock keeps the system's default picture.
        }
    }

    /**
     * @param name   screen key
     * @param screen screen component (it may be wrapped, e.g. in a scroll pane)
     */
    public void addScreen(String name, JComponent screen) {
        content.add(screen, name);
        GamePanel game = gameOf(screen);
        if (game != null) {
            // The gear of the game screen sits in the row of Rules and Quit Game, so it follows that row.
            game.addPropertyChangeListener(GamePanel.KEYS_ROW_MOVED, e -> placeCornerButtons());
        }
    }

    /**
     * @param screen a screen of the window
     * @return the game screen, if that is the screen or the screen that grows with the window around it; otherwise
     *         {@code null}
     */
    private static GamePanel gameOf(Component screen) {
        return screen instanceof GamePanel plain ? plain
                : screen instanceof FitPane pane && pane.screen() instanceof GamePanel grown ? grown : null;
    }

    /**
     * Shows a screen.
     *
     * @param name    screen key to display
     * @param animate {@code false} to switch at once, without the slide (e.g. right after a login)
     */
    public void showScreen(String name, boolean animate) {
        animate = animate && isShowing() && current != null && !current.equals(name)
                && content.getWidth() > 0 && content.getHeight() > 0;
        java.awt.image.BufferedImage before = animate ? snapshot() : null;
        cards.show(content, name);
        current = name;
        placeCornerButtons();
        // Once more when the new screen has its places: the helper panther steps aside from its keys.
        javax.swing.SwingUtilities.invokeLater(() -> {
            content.validate();
            placeCornerButtons();
        });
        if (before != null) {
            transition.play(before);
        }
    }

    /**
     * Gives the keyboard focus to the first control of the screen on display, for players who use the keyboard only.
     */
    public void focusFirstControl() {
        for (Component screen : content.getComponents()) {
            if (screen.isVisible() && screen instanceof Container container) {
                FocusReader.focusFirst(container);
            }
        }
    }

    /**
     * A picture of the screen as it is now. It is taken at the window's own size (not the screen's extra HiDPI pixels):
     * it only fades out for a fraction of a second, so the cheaper picture makes the switch start at once.
     */
    private java.awt.image.BufferedImage snapshot() {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(Math.max(1, content.getWidth()),
                Math.max(1, content.getHeight()), java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        content.paint(g);
        g.dispose();
        return image;
    }

    /**
     * Paints the old screen over the new one while it fades out quickly (under a fifth of a second). The new screen
     * can be used straight away: the overlay never catches clicks or keys.
     */
    private static final class FadeTransition extends JComponent {

        private static final double MILLIS = 180;
        private java.awt.image.BufferedImage image;
        private long start;
        private final Timer timer = new Timer(15, e -> step());

        /**
         * Creates the hidden overlay. It has no mouse listener, so clicks go straight to the new screen under it.
         */
        FadeTransition() {
            setOpaque(false);
        }

        /**
         * Fades out a picture of the screen that is leaving.
         *
         * @param before a picture of the old screen
         */
        void play(java.awt.image.BufferedImage before) {
            image = before;
            start = System.nanoTime();
            setVisible(true);
            timer.start();
            repaint();
        }

        /**
         * Moves the fade one frame on and hides the overlay when it is done.
         */
        private void step() {
            if ((System.nanoTime() - start) / 1e6 >= MILLIS) {
                timer.stop();
                image = null;
                setVisible(false);
            }
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (image == null) {
                return;
            }
            double t = Math.min(1, (System.nanoTime() - start) / 1e6 / MILLIS);
            // Fast at first, so the new screen shows up almost at once.
            double e = 1 - (1 - t) * (1 - t);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (1 - e)));
            // A small slide to the side, drawn at its own size (no scaling), which keeps every frame cheap.
            g2.drawImage(image, (int) Math.round(-getWidth() * 0.04 * e), 0, null);
            g2.dispose();
        }
    }

    /**
     * Puts the gear in the top corner on the side where lines end.
     */
    private void placeCornerButtons() {
        Rectangle area = getContentPane().getBounds();
        boolean ltr = getComponentOrientation().isLeftToRight();

        int edge = 16;
        Dimension g = settingsButton.getPreferredSize();
        int top = area.y + 12;
        boolean onGame = false;
        // The gear of the game screen sits down next to Rules and Quit Game, and grows with the game screen.
        for (Component screen : content.getComponents()) {
            GamePanel game = gameOf(screen);
            if (!screen.isVisible() || game == null) {
                continue;
            }
            double scale = screen instanceof FitPane pane ? Math.max(0.75, pane.scale()) : 1;
            g = new Dimension((int) Math.round(g.width * scale), (int) Math.round(g.height * scale));
            Rectangle row = game.keysRow();
            // The game screen has the same sides in every language, so its gear stays at the right end.
            onGame = true;
            if (row != null && game.isShowing() && getLayeredPane().isShowing()) {
                top = FitPane.onMonitor(game, 0, row.y + row.height / 2).y
                        - getLayeredPane().getLocationOnScreen().y - g.height / 2;
            }
        }
        settingsButton.setBounds(ltr || onGame ? area.x + area.width - g.width - edge : area.x + edge, top, g.width,
                g.height);
        settingsButton.setVisible(cornerVisible);
        // The picture of who is here stands beside the gear, on its inner side.
        Dimension b = sessionBadge.getPreferredSize();
        boolean gearRight = ltr || onGame;
        int gearX = gearRight ? area.x + area.width - g.width - edge : area.x + edge;
        sessionBadge.setBounds(gearRight ? gearX - b.width - 10 : gearX + g.width + 10, top + (g.height - b.height) / 2,
                b.width, b.height);
        sessionBadge.setVisible(cornerVisible && badgeVisible && sessionBadge.who() != SessionBadge.Who.NOBODY);
        // The helper panther stands on the inner side of what is in the corner: beside the picture, or beside the
        // gear where there is no picture, or in the corner itself on the screen that hides the gear.
        int taken = 0;
        if (settingsButton.isVisible()) {
            taken += g.width + 10;
        }
        if (sessionBadge.isVisible()) {
            taken += b.width + 10;
        }
        // Its ASK ME tag points at it from the inner side. Where the key with the tag finds no free place, the key
        // stands without the tag, so it never covers a part of the screen.
        helperKey.setTagAtLeft(gearRight);
        // In the row with the tag; else in the row without it; else under the gear, again with the tag first.
        Rectangle free = null;
        boolean tag = true;
        for (int way = 0; way < 4 && free == null; way++) {
            tag = way % 2 == 0;
            Dimension h = helperKey.sizeWith(tag);
            Rectangle place = new Rectangle(gearRight ? area.x + area.width - edge - taken - h.width
                    : area.x + edge + taken, top + (g.height - h.height) / 2, h.width, h.height);
            free = clearOfKeys(place, gearRight, way >= 2, way < 3);
        }
        helperKey.setTagShown(tag);
        helperKey.setBounds(free);
        helperKey.setVisible(!onGame);
    }

    /** {@code true} while the corner waits to be placed again after the screen got new places. */
    private boolean cornerQueued;

    /**
     * The root of the window tells when the screen that is shown was arranged again, e.g. when its data arrived
     * and its parts got other places: the corner is placed once more, so the helper panther never stays where a
     * part of the screen has come to stand.
     */
    @Override
    protected JRootPane createRootPane() {
        JRootPane root = new JRootPane() {
            @Override
            public void validate() {
                super.validate();
                if (!cornerQueued && content != null && MainFrame.this.isShowing()) {
                    cornerQueued = true;
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        cornerQueued = false;
                        placeCornerButtons();
                    });
                }
            }
        };
        root.setOpaque(true);
        return root;
    }

    /**
     * Finds a place for the helper panther where it covers nothing of the screen: no key, pill, label or field.
     * In the row it steps from where it would stand to the inner side of whatever stands there, and again if
     * another part stands there. Under the gear, where it goes when the whole row is taken, as on the end screen of
     * a game, it steps lower while something stands there.
     *
     * @param wanted     where the helper panther would stand in the row
     * @param inwardLeft {@code true} when the inner side is the left one
     * @param underGear  {@code true} to look under the gear, {@code false} to look in the row
     * @param orNothing  {@code true} to get {@code null} when no place is free, {@code false} to get the last place
     *                   that was looked at
     * @return where it stands free of the parts of the screen
     */
    private Rectangle clearOfKeys(Rectangle wanted, boolean inwardLeft, boolean underGear, boolean orNothing) {
        Component screen = null;
        for (Component each : content.getComponents()) {
            if (each.isVisible()) {
                screen = each;
            }
        }
        if (!(screen instanceof Container holder) || !screen.isShowing()) {
            return wanted;
        }
        java.util.List<Rectangle> parts = new java.util.ArrayList<>();
        collectParts(holder, parts);
        if (!underGear) {
            int width = getLayeredPane().getWidth();
            Rectangle at = new Rectangle(wanted);
            for (int round = 0; round < 12; round++) {
                Rectangle hit = partAt(parts, at);
                if (hit == null && round > 0) {
                    // A place it stepped to is taken only with free room on its inner side too, so it never stands
                    // squeezed between two parts of the row.
                    hit = partAt(parts, new Rectangle(inwardLeft ? at.x - STEP_ROOM : at.x + at.width, at.y,
                            STEP_ROOM, at.height));
                }
                if (hit == null) {
                    return at;
                }
                at.x = inwardLeft ? hit.x - 10 - at.width : hit.x + hit.width + 10;
                if (at.x < 8 || at.x + at.width > width - 8) {
                    break;
                }
            }
            return orNothing ? null : wanted;
        }
        // Under the gear, in the corner, with its picture right under the gear.
        Rectangle gear = settingsButton.getBounds();
        int side = helperKey.side();
        int pictureX = settingsButton.isVisible() ? gear.x + (gear.width - side) / 2
                : inwardLeft ? wanted.x + wanted.width - side : wanted.x;
        Rectangle under = new Rectangle(inwardLeft ? pictureX + side - wanted.width : pictureX,
                (settingsButton.isVisible() ? gear.y + gear.height : wanted.y + wanted.height) + 8, wanted.width,
                wanted.height);
        int lowest = getLayeredPane().getHeight() / 2;
        for (int round = 0; round < 8 && under.y <= lowest; round++) {
            Rectangle hit = partAt(parts, under);
            if (hit == null) {
                return under;
            }
            under.y = hit.y + hit.height + 8;
        }
        if (orNothing) {
            return null;
        }
        under.y = Math.min(under.y, lowest);
        return under;
    }

    /**
     * @param parts where the parts of the screen are seen
     * @param at    a place
     * @return the first part that stands at that place or right beside it, or {@code null} if the place is free
     */
    private static Rectangle partAt(java.util.List<Rectangle> parts, Rectangle at) {
        Rectangle near = new Rectangle(at.x - 8, at.y - 4, at.width + 16, at.height + 8);
        for (Rectangle part : parts) {
            if (near.intersects(part)) {
                return part;
            }
        }
        return null;
    }

    /** The free room the helper panther asks for on its inner side at a place it stepped to. */
    private static final int STEP_ROOM = 36;

    /** A part taller than this is a picture or a card of the screen, not something of a row of keys. */
    private static final int ROW_PART_HEIGHT = 110;

    /**
     * Collects where the parts of a screen that show something are seen: the keys, and every label, pill, field or
     * other part that holds no other parts and is no taller than a row of keys.
     */
    private void collectParts(Container holder, java.util.List<Rectangle> into) {
        for (Component each : holder.getComponents()) {
            if (!each.isVisible() || each.getWidth() <= 0 || each.getHeight() <= 0) {
                continue;
            }
            boolean key = each instanceof javax.swing.AbstractButton;
            boolean leaf = !(each instanceof Container inner) || inner.getComponentCount() == 0;
            if (key || leaf) {
                // A filler, a bare panel and a label without words or picture show nothing.
                boolean empty = each instanceof Box.Filler || each.getClass() == JPanel.class
                        || each instanceof JLabel label && (label.getText() == null || label.getText().isBlank())
                        && label.getIcon() == null;
                if (key || !empty && each.getHeight() <= ROW_PART_HEIGHT && each instanceof JComponent) {
                    // Where the part is seen: a screen that is drawn smaller has its parts at other places than it
                    // is arranged with.
                    into.add(FitPane.drawnBounds(each, getLayeredPane()));
                }
            } else {
                collectParts((Container) each, into);
            }
        }
    }

    /** Runs once, right after the first picture of the window was painted; {@code null} after it ran. */
    private Runnable afterFirstPicture;

    /**
     * Asks to be told when the window has painted its first picture: what must not start before the players see
     * the game (its music) waits for this.
     *
     * @param then runs once on the screen thread, after the first picture of the window
     */
    public void whenFirstPainted(Runnable then) {
        afterFirstPicture = then;
    }

    @Override
    public void paint(java.awt.Graphics g) {
        super.paint(g);
        Runnable then = afterFirstPicture;
        if (then != null) {
            afterFirstPicture = null;
            javax.swing.SwingUtilities.invokeLater(then);
        }
    }

    /**
     * Shows a friend request over the screen that is open: a card with the panther, who asks, and the keys Accept
     * and Later.
     *
     * @param name   the name of the player who asks
     * @param accept runs when Accept is pressed
     */
    public void showFriendRequest(String name, Runnable accept) {
        closeFriendRequest();
        requestCard = MessageCard.show(content, "images/panthers/message.png",
                Assets.Texts.get("friends.request.title").toUpperCase(java.util.Locale.ROOT),
                Assets.Texts.get("friends.request.line", name), Assets.Texts.get("friends.request.small"), null,
                Assets.Texts.get("friends.request.accept"), accept, Assets.Texts.get("friends.request.later"));
    }

    /** Closes the card of a friend request that is open; {@code null} while none was shown. */
    private Runnable requestCard;

    /**
     * Closes the card of a friend request if one is open: the player it was for logged out, or the screens were
     * built again in another language or look and the request is shown again in it.
     */
    public void closeFriendRequest() {
        if (requestCard != null) {
            requestCard.run();
            requestCard = null;
        }
    }

    /**
     * Shows who is at the computer in the corner of the window.
     *
     * @param who     who it is
     * @param profile the profile of a logged-in player, or {@code null}
     */
    public void showSession(SessionBadge.Who who, model.PlayerAccounts.Profile profile) {
        sessionBadge.show(who, profile);
        placeCornerButtons();
    }

    /**
     * @param visible {@code true} on the screens where the picture of who is here stands beside the gear
     */
    public void setSessionBadgeVisible(boolean visible) {
        badgeVisible = visible;
        placeCornerButtons();
    }

    /**
     * @param handler called when the Settings gear is pressed
     */
    public void setOnSettings(Runnable handler) {
        // One handler at a time: the screens are built anew in the same window, and each build sets its handler.
        for (ActionListener old : settingsButton.getActionListeners()) {
            settingsButton.removeActionListener(old);
        }
        settingsButton.addActionListener(e -> handler.run());
    }

    /**
     * @param handler called when the key of the helper panther in the corner is pressed
     */
    public void setOnHelper(Runnable handler) {
        for (ActionListener old : helperKey.getActionListeners()) {
            helperKey.removeActionListener(old);
        }
        helperKey.addActionListener(e -> handler.run());
    }

    /**
     * @param visible {@code false} to hide the gear (on the Settings screen)
     */
    public void setCornerButtonsVisible(boolean visible) {
        cornerVisible = visible;
        placeCornerButtons();
    }

    /** {@code false} while the screen on display hides the gear (the Settings screen). */
    private boolean cornerVisible = true;

    @Override
    public void applyComponentOrientation(ComponentOrientation orientation) {
        super.applyComponentOrientation(orientation);
        placeCornerButtons();
    }

    /**
     * Empties the window for screens that are built anew, when the language or the look changes: the window itself
     * stays where it is and as it is, so the change shows in place and no second window opens. Everything the old
     * screens had put over the window goes with them; the settings key stays.
     */
    public void startOver() {
        closeFriendRequest();
        for (Component screen : content.getComponents()) {
            if (screen instanceof Container holder) {
                Theme.Motion.unsubscribeWithin(holder);
            }
        }
        content.removeAll();
        JLayeredPane layers = getLayeredPane();
        for (Component over : layers.getComponents()) {
            if (over != settingsButton && over != sessionBadge && over != helperKey && over != content
                    && JLayeredPane.getLayer((javax.swing.JComponent) over) > JLayeredPane.DEFAULT_LAYER) {
                if (over instanceof Container holder) {
                    Theme.Motion.unsubscribeWithin(holder);
                }
                layers.remove(over);
            }
        }
        current = null;
        setTitle(Assets.Texts.get("app.window"));
        content.setBackground(Theme.background());
        settingsButton.repaint();
    }

    /**
     * @param handler called when the user closes the window
     */
    public void setOnCloseRequested(Runnable handler) {
        this.onCloseRequested = handler;
    }
}
