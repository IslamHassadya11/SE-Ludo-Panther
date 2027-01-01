package view;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * Takes pictures of the window of the game for a video: what the window shows, with the windows that stand over it
 * (a question, a surprise), as one picture of a fixed size. The pictures are painted by the game itself and are
 * not taken from the screen of the computer, so another window that covers the game does not get into the video
 * and the pointer of the mouse is not in it.
 * <p>While a video is made, a small note in the window says how far it is. It stands in the free place the game
 * screen gives it, so it never covers the board. The note is for the person at the computer: it paints nothing while a picture is taken, so the video
 * does not show it.
 */
public final class ScreenFilm {

    /** The height of the pictures of a video of normal quality and of high quality, in pixels. */
    public static final int NORMAL = 480;
    public static final int HIGH = 720;

    /** {@code true} while a picture is taken; only the thread of the screen reads and writes it. */
    private static boolean taking;

    private final Window window;
    private final BufferedImage picture;
    private Note note;
    /** Gives the free room of the note in the layered pane of the window, or {@code null} for none. */
    private java.util.function.Supplier<java.awt.Rectangle> noteRoom = () -> null;

    /**
     * @param window the window of the game
     */
    public ScreenFilm(Window window) {
        this(window, NORMAL);
    }

    /**
     * @param window the window of the game
     * @param height the height of the pictures, in pixels: {@link #NORMAL} or {@link #HIGH}
     */
    public ScreenFilm(Window window, int height) {
        this.window = window;
        Dimension size = sizeFor(window.getWidth(), window.getHeight(), height);
        picture = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
    }

    /**
     * @param width  the width of the window
     * @param height the height of the window
     * @return the size of the pictures of its video of normal quality
     */
    static Dimension sizeFor(int width, int height) {
        return sizeFor(width, height, NORMAL);
    }

    /**
     * @param width  the width of the window
     * @param height the height of the window
     * @param high   the height of the pictures, in pixels
     * @return the size of the pictures of its video: as high as asked and as wide as the shape of the window asks,
     *         never wider than a wide screen of that height (16 to 9), both even numbers as a video file needs
     */
    static Dimension sizeFor(int width, int height, int high) {
        double shape = height <= 0 ? 16 / 9.0 : width / (double) height;
        int widest = (int) Math.round(high * 16 / 9.0 / 2) * 2;
        int wide = (int) Math.round(high * shape / 2) * 2;
        return new Dimension(Math.max(2, Math.min(widest, wide)), high);
    }

    /**
     * @return the width of the pictures, in pixels
     */
    public int width() {
        return picture.getWidth();
    }

    /**
     * @return the height of the pictures, in pixels
     */
    public int height() {
        return picture.getHeight();
    }

    /**
     * Takes a picture of the window as it is now. Call it on the thread of the screen.
     *
     * @return the picture row after row, one number a pixel: red, green and blue in its low 24 bits; a new array
     *         every time
     */
    public int[] take() {
        JRootPane root = rootOf(window);
        Graphics2D g = picture.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, picture.getWidth(), picture.getHeight());
        if (root != null && root.getWidth() > 0 && root.getHeight() > 0) {
            // The whole window fits the picture, with its shape kept; a window that changed its shape since the
            // video began gets black bars.
            double fit = Math.min(picture.getWidth() / (double) root.getWidth(),
                    picture.getHeight() / (double) root.getHeight());
            g.translate((picture.getWidth() - root.getWidth() * fit) / 2,
                    (picture.getHeight() - root.getHeight() * fit) / 2);
            g.scale(fit, fit);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            taking = true;
            try {
                root.paint(g);
                Point corner = onScreen(root);
                for (Window over : window.getOwnedWindows()) {
                    JRootPane top = rootOf(over);
                    if (top == null || !over.isShowing() || corner == null) {
                        continue;
                    }
                    Point at = onScreen(top);
                    if (at == null) {
                        continue;
                    }
                    Graphics2D part = (Graphics2D) g.create();
                    part.translate(at.x - corner.x, at.y - corner.y);
                    top.paint(part);
                    part.dispose();
                }
            } finally {
                taking = false;
            }
        }
        g.dispose();
        return picture.getRGB(0, 0, picture.getWidth(), picture.getHeight(), null, 0, picture.getWidth());
    }

    private static JRootPane rootOf(Window window) {
        return window instanceof RootPaneContainer holder ? holder.getRootPane() : null;
    }

    private static Point onScreen(JComponent part) {
        try {
            return part.getLocationOnScreen();
        } catch (java.awt.IllegalComponentStateException e) {
            return null;
        }
    }

    /**
     * @param room gives the free room of the note, in the coordinates of the layered pane of the window; while it
     *             gives {@code null} the note stands in the middle of the top edge of the window
     */
    public void setNoteRoom(java.util.function.Supplier<java.awt.Rectangle> room) {
        noteRoom = room == null ? () -> null : room;
    }

    /**
     * Shows the note of the video in the window, or changes what it says.
     *
     * @param words what the note says, for example how far the video is
     */
    public void showNote(String words) {
        JRootPane root = rootOf(window);
        if (root == null) {
            return;
        }
        if (note == null) {
            note = new Note();
            root.getLayeredPane().add(note, JLayeredPane.POPUP_LAYER);
        }
        JLayeredPane layers = root.getLayeredPane();
        java.awt.Rectangle room = noteRoom.get();
        if (room == null || room.width <= 0) {
            room = new java.awt.Rectangle(layers.getWidth() / 2 - Note.WIDEST / 2, 4, Note.WIDEST, Note.TALL);
        }
        note.say(words, room.width);
        Dimension size = note.getPreferredSize();
        note.setBounds(room.x + (room.width - size.width) / 2, room.y + (room.height - size.height) / 2, size.width,
                size.height);
        note.repaint();
    }

    /**
     * Takes the note of the video out of the window.
     */
    public void hideNote() {
        if (note != null && note.getParent() != null) {
            JComponent layers = (JComponent) note.getParent();
            layers.remove(note);
            layers.repaint();
        }
        note = null;
    }

    /**
     * The note of the video: a dark pill with a line of white words. Its letters get smaller until the line fits
     * the room it is given. It lets the mouse through and is left out of the pictures of the video.
     */
    private static final class Note extends JComponent {

        /** How high the note is, and how wide at most where the game screen gives it no room. */
        static final int TALL = 24;
        static final int WIDEST = 380;
        private static final float BIGGEST = 12.5f;
        private static final float SMALLEST = 9f;
        /** The room at the two sides of the words, with the red dot before them. */
        private static final int SIDES = 38;

        private String words = "";
        private float size = BIGGEST;

        Note() {
            setOpaque(false);
            getAccessibleContext();
        }

        /**
         * Gives the note a name that screen readers can read.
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

        /**
         * @param said what the note says
         * @param room how wide the note may be: its letters get smaller until it fits
         */
        void say(String said, int room) {
            words = said;
            size = BIGGEST;
            while (size > SMALLEST && getPreferredSize().width > room) {
                size -= 0.5f;
            }
        }

        private Font font() {
            return Theme.Fonts.baseFont(size, true);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(font()).stringWidth(words) + SIDES, TALL);
        }

        @Override
        public boolean contains(int x, int y) {
            // The note never takes a click from what lies under it.
            return false;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            if (taking) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            RoundRectangle2D pill = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 22, 22);
            g.setColor(new Color(0x1E1B4B));
            g.fill(pill);
            g.setColor(Theme.Brand.PINK);
            g.setStroke(new BasicStroke(2f));
            g.draw(pill);
            g.setFont(font());
            FontMetrics fm = g.getFontMetrics();
            boolean rtl = Assets.Texts.language().isRightToLeft();
            int wide = fm.stringWidth(words);
            // A red dot before the words, as on a camera that films.
            g.setColor(new Color(0xEF4444));
            g.fillOval(rtl ? getWidth() - 21 : 13, getHeight() / 2 - 4, 8, 8);
            g.setColor(Color.WHITE);
            g.drawString(words, rtl ? getWidth() - 27 - wide : 27, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }
}
