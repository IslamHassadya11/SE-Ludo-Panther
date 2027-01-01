package view;

import javax.swing.JComponent;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;

/**
 * Makes a screen follow the size of the window. A screen that needs more room than the window has is drawn
 * smaller, all of it by the same measure, so nothing is cut off and no scroll bar is needed; in a window that has
 * the room the screen is shown as it is and this pane does nothing.
 * <p>While the screen is drawn smaller, three things keep it working as before:
 * <ul>
 *     <li>the screen is laid out at its full size and painted through a scale;</li>
 *     <li>a part of the screen that asks to be painted again is painted through this pane
 *         ({@link #install()});</li>
 *     <li>the mouse is caught by a clear sheet over the screen, which hands every press, move and turn of the
 *         wheel to the part that is drawn under the pointer.</li>
 * </ul>
 * A window smaller than {@link #SMALLEST} of what the screen needs is too small to read: from there on the screen
 * keeps that size and the scroll pane around it scrolls.
 */
final class FitPane extends JComponent {

    /** The smallest a screen is ever drawn, as a part of its full size. */
    static final double SMALLEST = 0.62;

    /** How many panes paint their screen through a scale right now; only the thread of the screen counts. */
    private static int scaling;

    private final JComponent screen;
    /** The window size at which a growing screen has its normal size, or {@code null}. */
    private final Dimension growFrom;
    private final double growMost;
    /**
     * The smallest window a screen that grows with the window is arranged for; in a smaller window it is drawn
     * smaller as a whole.
     */
    private static final Dimension SMALL = new Dimension(1280, 720);
    /** For a pop-up over a grown screen: how much larger it is drawn; 0 for a pane of a screen. */
    private double enlarged;
    private final Sheet sheet = new Sheet();
    private double scale = 1;

    /**
     * A screen that knows how high it must be arranged to hold all of its parts.
     */
    interface Needs {

        /**
         * @return the height the screen must be arranged at, or 0 while it does not know
         */
        int neededHeight();
    }

    /**
     * @param screen the screen to show
     */
    FitPane(JComponent screen) {
        this(screen, null, 1);
    }

    /**
     * A pane that makes its screen larger in a large window: the screen is arranged as in a window of the given size
     * and drawn larger by the same measure in both directions, so it fills a large monitor instead of leaving its
     * parts small and far apart. In a window smaller than 1280 by 720 the screen is arranged as in such a window and
     * drawn smaller as a whole, so nothing of it is cut.
     *
     * @param screen   the screen to show
     * @param growFrom the size of a window in which the screen has its normal size, or {@code null} to never grow
     * @param growMost the largest the screen is drawn, as a multiple of its normal size
     */
    FitPane(JComponent screen, Dimension growFrom, double growMost) {
        this.growFrom = growFrom;
        this.growMost = growMost;
        this.screen = screen;
        setLayout(null);
        setOpaque(false);
        sheet.setVisible(false);
        add(sheet);
        add(screen);
        install();
    }

    /**
     * Makes a pane for the content of a pop-up that opens over a grown screen: the content is drawn larger by the same
     * measure as that screen, so a pop-up never looks small beside it.
     *
     * @param content the content of the pop-up
     * @param factor  how much larger the screen under it is drawn
     * @return the pane to use as the content of the pop-up
     */
    static FitPane enlarged(JComponent content, double factor) {
        FitPane pane = new FitPane(content);
        pane.enlarged = factor;
        return pane;
    }

    /**
     * @param part a component of a window of the game, or the window itself
     * @return how much larger the screen that shows in that window is drawn: 1 for a screen at its normal size
     */
    static double grownIn(Component part) {
        java.awt.Window window = part == null ? null : part instanceof java.awt.Window w ? w
                : SwingUtilities.getWindowAncestor(part);
        return window == null ? 1 : grownUnder(window);
    }

    private static double grownUnder(Container root) {
        for (Component child : root.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof FitPane pane && pane.growFrom != null) {
                return pane.isShowing() ? Math.max(1, pane.scale) : 1;
            }
            if (child instanceof Container inner) {
                double found = grownUnder(inner);
                if (found != 1) {
                    return found;
                }
            }
        }
        return 1;
    }

    /**
     * Where a part of a screen is drawn. A screen inside a pane that draws it smaller or larger is arranged at its
     * full size, so the place a part has there is not the place where the player sees it.
     *
     * @param part   a part of a screen
     * @param target the component whose measures the answer is in
     * @return where the part is seen, in the measures of the target
     */
    static java.awt.Rectangle drawnBounds(Component part, Component target) {
        for (Component up = part.getParent(); up != null; up = up.getParent()) {
            if (up instanceof FitPane pane && pane.scale != 1) {
                java.awt.Rectangle inside = SwingUtilities.convertRectangle(part.getParent(), part.getBounds(),
                        pane.screen);
                java.awt.Rectangle seen = new java.awt.Rectangle((int) Math.floor(inside.x * pane.scale),
                        (int) Math.floor(inside.y * pane.scale), (int) Math.ceil(inside.width * pane.scale),
                        (int) Math.ceil(inside.height * pane.scale));
                return SwingUtilities.convertRectangle(pane, seen, target);
            }
        }
        return SwingUtilities.convertRectangle(part.getParent(), part.getBounds(), target);
    }

    /**
     * @return how much larger the content of a pop-up is drawn; 0 for a pane of a screen
     */
    double enlargedBy() {
        return enlarged;
    }

    /**
     * @return the screen this pane shows
     */
    JComponent screen() {
        return screen;
    }

    /**
     * @return how small the screen is drawn now: 1 for its full size
     */
    double scale() {
        return scale;
    }

    /**
     * @return the size the screen has when nothing makes it smaller
     */
    Dimension fullSize() {
        return screen.getPreferredSize();
    }

    @Override
    public Dimension getPreferredSize() {
        if (isPreferredSizeSet()) {
            return super.getPreferredSize();
        }
        if (enlarged > 0) {
            Dimension normal = screen.getPreferredSize();
            return new Dimension((int) Math.ceil(normal.width * enlarged), (int) Math.ceil(normal.height * enlarged));
        }
        Dimension full = screen.getPreferredSize();
        return new Dimension((int) Math.ceil(full.width * SMALLEST), (int) Math.ceil(full.height * SMALLEST));
    }

    @Override
    public Dimension getMinimumSize() {
        if (enlarged > 0) {
            // A pop-up may be as small as its content allows, in the size it is drawn in.
            Dimension least = screen.getMinimumSize();
            return new Dimension((int) Math.ceil(least.width * enlarged), (int) Math.ceil(least.height * enlarged));
        }
        Dimension full = screen.getPreferredSize();
        return new Dimension((int) Math.ceil(full.width * SMALLEST), (int) Math.ceil(full.height * SMALLEST));
    }

    @Override
    public void doLayout() {
        int w = getWidth();
        int h = getHeight();
        if (growFrom != null) {
            // The screen may say how high it must be arranged to hold all of its parts; once it has its room it is
            // asked again, because its answer is known only after it was arranged.
            for (int pass = 0; pass < 3; pass++) {
                int asked = screen instanceof Needs needs ? needs.neededHeight() : 0;
                int small = Math.max(SMALL.height, asked);
                double grow = Math.min(growMost, Math.min(w / (double) growFrom.width,
                        h / (double) Math.max(growFrom.height, asked)));
                if (w < SMALL.width || h < small) {
                    // A window smaller than the smallest one the screen is arranged for, or lower than the screen
                    // needs: the screen is arranged in the size it needs and drawn smaller as a whole, so none of
                    // it is cut and nothing leaves the window.
                    grow = Math.max(SMALLEST, Math.min(w / (double) SMALL.width, h / (double) small));
                } else if (grow < 1.03) {
                    grow = 1;
                }
                scale = grow;
                screen.setBounds(0, 0, (int) Math.ceil(w / scale), (int) Math.ceil(h / scale));
                screen.validate();
                if (!(screen instanceof Needs again) || again.neededHeight() == asked) {
                    break;
                }
            }
            sheet.setBounds(0, 0, w, h);
            sheet.setVisible(scale != 1);
            return;
        }
        Dimension full = screen.getPreferredSize();
        if (enlarged > 0) {
            // As large as the screen under the pop-up.
            scale = enlarged;
            screen.setBounds(0, 0, (int) Math.ceil(w / scale), (int) Math.ceil(h / scale));
            sheet.setBounds(0, 0, w, h);
            sheet.setVisible(scale != 1);
            return;
        }
        double fits = Math.min(1, Math.min(full.width <= 0 ? 1 : w / (double) full.width,
                full.height <= 0 ? 1 : h / (double) full.height));
        scale = Math.max(SMALLEST, fits);
        if (scale >= 1) {
            scale = 1;
            screen.setBounds(0, 0, w, h);
        } else {
            screen.setBounds(0, 0, (int) Math.ceil(w / scale), (int) Math.ceil(h / scale));
        }
        sheet.setBounds(0, 0, w, h);
        sheet.setVisible(scale < 1);
    }

    @Override
    public boolean isOptimizedDrawingEnabled() {
        return false;
    }

    @Override
    protected void paintChildren(Graphics g) {
        if (scale == 1) {
            super.paintChildren(g);
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.scale(scale, scale);
        // While the screen is painted through the scale, no part of it may start a buffered paint of its own:
        // that would go around the scale and land full size in the wrong place.
        scaling++;
        try {
            screen.paint(g2);
        } finally {
            scaling--;
        }
        g2.dispose();
    }

    /**
     * Where a point of a part really is on the monitor. A part of a screen that is drawn through a scale believes it
     * stands where it would stand at full size; a list that opens under it must open where the part is drawn.
     *
     * @param part a showing part
     * @param x    a point in the part
     * @param y    a point in the part
     * @return that point on the monitor
     */
    static Point onMonitor(Component part, int x, int y) {
        FitPane pane = shrinking(part);
        if (pane == null) {
            Point at = part.getLocationOnScreen();
            return new Point(at.x + x, at.y + y);
        }
        Point in = SwingUtilities.convertPoint(part, x, y, pane.screen);
        Point corner = pane.getLocationOnScreen();
        return new Point(corner.x + (int) Math.round(in.x * pane.scale), corner.y + (int) Math.round(in.y * pane.scale));
    }

    /**
     * @param part a component
     * @return the pane that draws it smaller now, or {@code null} if nothing does
     */
    private static FitPane shrinking(Component part) {
        for (Container up = part.getParent(); up != null; up = up.getParent()) {
            if (up instanceof FitPane pane) {
                return pane.scale != 1 && part != pane.sheet ? pane : null;
            }
        }
        return null;
    }

    /**
     * Makes every part of a screen that is drawn smaller paint itself through its pane. Swing paints a part that
     * changed directly, at its full size; here that request is turned into one for the place the part is really
     * drawn at. Called once; later calls do nothing.
     */
    static synchronized void install() {
        if (RepaintManager.currentManager(null) instanceof Repaints) {
            return;
        }
        RepaintManager.setCurrentManager(new Repaints());
    }

    /**
     * The repaint manager of the game: as Swing's own, but a part inside a screen that is drawn smaller is painted
     * through the pane that draws it.
     */
    private static final class Repaints extends RepaintManager {

        @Override
        public boolean isDoubleBufferingEnabled() {
            return scaling == 0 && super.isDoubleBufferingEnabled();
        }

        @Override
        public void addDirtyRegion(JComponent part, int x, int y, int w, int h) {
            FitPane pane = shrinking(part);
            if (pane == null) {
                super.addDirtyRegion(part, x, y, w, h);
                return;
            }
            // The part of the component that really shows (a request may ask for "all of it" with huge numbers).
            int left = Math.max(0, x);
            int top = Math.max(0, y);
            int right = (int) Math.min(part.getWidth(), (long) x + w);
            int bottom = (int) Math.min(part.getHeight(), (long) y + h);
            if (right <= left || bottom <= top) {
                return;
            }
            Point at = SwingUtilities.convertPoint(part, left, top, pane.screen);
            double s = pane.scale;
            super.addDirtyRegion(pane, (int) Math.floor(at.x * s) - 1, (int) Math.floor(at.y * s) - 1,
                    (int) Math.ceil((right - left) * s) + 3, (int) Math.ceil((bottom - top) * s) + 3);
        }
    }

    /**
     * The clear sheet over a screen that is drawn smaller. It gets every mouse event and hands it to the part of
     * the screen that is drawn under the pointer, as the window itself would at full size: the part that is pressed
     * keeps the mouse until it is let go, and a part hears when the pointer comes onto it and leaves it.
     */
    private final class Sheet extends JComponent {

        /** The part under the pointer, or {@code null}. */
        private Component over;
        /** The part that was pressed and still holds the mouse, or {@code null}. */
        private Component held;
        /** The part of the last press, for the click that follows its release. */
        private Component clicked;

        Sheet() {
            setOpaque(false);
            MouseAdapter all = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    Component target = target(e, false);
                    held = target;
                    clicked = target;
                    pass(e, target);
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    Component target = held != null ? held : target(e, false);
                    pass(e, target);
                    if ((e.getModifiersEx() & (MouseEvent.BUTTON1_DOWN_MASK | MouseEvent.BUTTON2_DOWN_MASK
                            | MouseEvent.BUTTON3_DOWN_MASK)) == 0) {
                        held = null;
                        moved(e);
                    }
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    // A click belongs to the part that was pressed, if the pointer is still on it.
                    Component target = target(e, false);
                    if (target != null && target == clicked) {
                        pass(e, target);
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    moved(e);
                    pass(e, over);
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    pass(e, held != null ? held : target(e, false));
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    moved(e);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    if (held == null) {
                        leave(e);
                    }
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    pass(e, target(e, true));
                }
            };
            addMouseListener(all);
            addMouseMotionListener(all);
            addMouseWheelListener(all);
        }

        /**
         * @return the point of the screen that is drawn under the pointer
         */
        private Point onScreen(MouseEvent e) {
            return new Point((int) (e.getX() / scale), (int) (e.getY() / scale));
        }

        /**
         * The part that gets a mouse event at the pointer: the deepest part there that listens to the mouse, as
         * the window chooses it.
         *
         * @param wheel {@code true} to look for a part that listens to the wheel
         */
        private Component target(MouseEvent e, boolean wheel) {
            Point at = onScreen(e);
            Component deepest = SwingUtilities.getDeepestComponentAt(screen, at.x, at.y);
            for (Component part = deepest; part != null && part != FitPane.this; part = part.getParent()) {
                boolean listens = wheel ? part.getMouseWheelListeners().length > 0
                        : part.getMouseListeners().length > 0 || part.getMouseMotionListeners().length > 0;
                if (listens && part.isEnabled()) {
                    return part;
                }
            }
            return null;
        }

        /**
         * The pointer moved: the part it left and the part it came onto are told, and the pointer takes the shape
         * the new part asks for.
         */
        private void moved(MouseEvent e) {
            Component now = target(e, false);
            if (now == over) {
                return;
            }
            leave(e);
            over = now;
            if (now != null) {
                send(e, now, MouseEvent.MOUSE_ENTERED);
                setCursor(now.getCursor());
            }
        }

        private void leave(MouseEvent e) {
            if (over != null) {
                send(e, over, MouseEvent.MOUSE_EXITED);
                over = null;
            }
            setCursor(null);
        }

        private void pass(MouseEvent e, Component target) {
            if (target != null) {
                send(e, target, e.getID());
            }
            e.consume();
        }

        /**
         * Hands an event to a part of the screen, with the point the pointer has on that part.
         */
        private void send(MouseEvent e, Component target, int id) {
            if (!target.isShowing()) {
                return;
            }
            Point at = SwingUtilities.convertPoint(screen, onScreen(e), target);
            MouseEvent copy;
            if (e instanceof MouseWheelEvent wheel && id == MouseEvent.MOUSE_WHEEL) {
                copy = new MouseWheelEvent(target, id, e.getWhen(), e.getModifiersEx(), at.x, at.y,
                        e.getXOnScreen(), e.getYOnScreen(), e.getClickCount(), e.isPopupTrigger(),
                        wheel.getScrollType(), wheel.getScrollAmount(), wheel.getWheelRotation(),
                        wheel.getPreciseWheelRotation());
            } else {
                copy = new MouseEvent(target, id, e.getWhen(), e.getModifiersEx(), at.x, at.y, e.getXOnScreen(),
                        e.getYOnScreen(), e.getClickCount(), e.isPopupTrigger(), e.getButton());
            }
            target.dispatchEvent(copy);
        }
    }
}
