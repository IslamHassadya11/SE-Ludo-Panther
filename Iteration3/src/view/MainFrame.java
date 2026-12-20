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
        if (screen instanceof GamePanel) {
            // The gear of the game screen sits in the row of Rules and Quit Game, so it follows that row.
            screen.addPropertyChangeListener(GamePanel.KEYS_ROW_MOVED, e -> placeCornerButtons());
        }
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
        // On a phone held upright the gear is the smaller one of the approved phone screens, 14 from the corner.
        boolean phone = Theme.Phone.upright(this);
        settingsButton.setPhoneLook(phone);
        int edge = phone ? Theme.Phone.SIDE : 16;
        Dimension g = settingsButton.getPreferredSize();
        int top = area.y + (phone ? Theme.Phone.TOP : 12);
        // The game screen of a phone, upright or sideways, has its menu key where the gear would be; Settings is in
        // its list. On a computer the gear of the game screen sits down next to Rules and Quit Game.
        boolean gameShown = false;
        for (Component screen : content.getComponents()) {
            if (screen.isVisible() && screen instanceof GamePanel game) {
                gameShown = true;
                Rectangle row = game.keysRow();
                if (!phone && row != null) {
                    top = SwingUtilities.convertPoint(game, 0, row.y + row.height / 2, getLayeredPane()).y
                            - g.height / 2;
                }
            }
        }
        settingsButton.setBounds(ltr ? area.x + area.width - g.width - edge : area.x + edge, top, g.width, g.height);
        settingsButton.setVisible(cornerVisible && !((phone || Theme.Phone.sideways(this)) && gameShown));
    }

    /**
     * @param handler called when the Settings gear is pressed
     */
    public void setOnSettings(Runnable handler) {
        settingsButton.addActionListener(e -> handler.run());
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

    /**
     * Opens the settings, as the gear does; the game screen of a phone has its menu key in its place.
     */
    public void openSettings() {
        settingsButton.doClick();
    }

    @Override
    public void applyComponentOrientation(ComponentOrientation orientation) {
        super.applyComponentOrientation(orientation);
        placeCornerButtons();
    }

    /**
     * @param handler called when the user closes the window
     */
    public void setOnCloseRequested(Runnable handler) {
        this.onCloseRequested = handler;
    }
}
