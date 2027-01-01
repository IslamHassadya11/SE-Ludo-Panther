package view;

import javax.swing.JButton;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

/**
 * The round key of the helper panther: its picture, a little larger while the mouse is over it, and beside it a
 * small speech tag that says ASK ME, so a player sees that the panther answers questions. It stands beside Rules on
 * the game screen and in the top corner of every other screen, and opens the helper panther. Where the tag has no
 * room, the key shows the picture alone.
 */
final class HelperKey extends JButton {

    /** The room between the tag and the picture, where the point of the tag is. */
    private static final int TAG_GAP = 8;
    /** How high the tag is. */
    private static final int TAG_HIGH = 26;

    private final int side;
    /** {@code true} while the tag is shown beside the picture. */
    private boolean tagShown = true;
    /** {@code true} when the tag stands at the left of the picture, {@code false} when at its right. */
    private boolean tagAtLeft = true;

    /**
     * @param side the side of the picture, in pixels
     */
    HelperKey(int side) {
        this.side = side;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setName("helpKey");
        setToolTipText(Assets.Texts.get("helper.tip"));
        getAccessibleContext().setAccessibleName(Assets.Texts.get("helper.title"));
        setFocusable(false);
    }

    /**
     * Shows or hides the tag; the key is as wide as what it shows.
     *
     * @param shown {@code true} to show the tag beside the picture
     */
    void setTagShown(boolean shown) {
        if (tagShown != shown) {
            tagShown = shown;
            revalidate();
            repaint();
        }
    }

    /**
     * @return {@code true} while the tag is shown
     */
    boolean isTagShown() {
        return tagShown;
    }

    /**
     * Sets the side of the tag: the side away from the corner of the screen the key stands in.
     *
     * @param atLeft {@code true} for the tag at the left of the picture
     */
    void setTagAtLeft(boolean atLeft) {
        if (tagAtLeft != atLeft) {
            tagAtLeft = atLeft;
            repaint();
        }
    }

    /**
     * @return how much wider the key is with its tag than without it
     */
    int tagRoom() {
        return tagWidth() + TAG_GAP;
    }

    /**
     * @return where the picture is inside the key, as its left edge
     */
    int pictureX() {
        return tagShown && tagAtLeft ? tagRoom() : 0;
    }

    /**
     * @return the side of the picture
     */
    int side() {
        return side;
    }

    /** The words of the tag, in capitals where the comic letters have them. */
    private static String words() {
        String text = Assets.Texts.get("helper.askMe");
        return Theme.Fonts.comicFont(12f).canDisplayUpTo(text) == -1 ? text.toUpperCase(Locale.ROOT) : text;
    }

    private static Font tagFont() {
        return Theme.Fonts.comicFont(14f, words());
    }

    private int tagWidth() {
        return getFontMetrics(tagFont()).stringWidth(words()) + 22;
    }

    /**
     * @param tag {@code true} for the key with its tag
     * @return how large the key is with or without its tag
     */
    Dimension sizeWith(boolean tag) {
        return new Dimension(side + (tag ? tagRoom() : 0), side);
    }

    @Override
    public Dimension getPreferredSize() {
        return sizeWith(tagShown);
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
    protected void paintComponent(Graphics g) {
        BufferedImage icon = Assets.Images.get("images/icons/helper.png");
        if (icon == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        double size = Math.min(side, getHeight()) - (getModel().isRollover() ? 0 : 4);
        boolean tag = tagShown && getWidth() >= side + tagRoom();
        double pictureLeft = tag && tagAtLeft ? getWidth() - side : 0;
        ShopArt.paintPicture(g2, icon, pictureLeft + side / 2.0, getHeight() / 2.0, size);
        if (tag) {
            paintTag(g2, tagAtLeft ? 0 : side + TAG_GAP);
        }
        g2.dispose();
    }

    /**
     * Draws the speech tag with its point toward the picture.
     *
     * @param x the left edge of the body of the tag
     */
    private void paintTag(Graphics2D g2, double x) {
        int w = tagWidth();
        double y = (getHeight() - TAG_HIGH) / 2.0;
        Path2D point = new Path2D.Double();
        if (tagAtLeft) {
            point.moveTo(x + w - 3, y + 7);
            point.lineTo(x + w + TAG_GAP - 1, y + TAG_HIGH / 2.0);
            point.lineTo(x + w - 3, y + TAG_HIGH - 7);
        } else {
            point.moveTo(x + 3, y + 7);
            point.lineTo(x - TAG_GAP + 1, y + TAG_HIGH / 2.0);
            point.lineTo(x + 3, y + TAG_HIGH - 7);
        }
        point.closePath();
        Area shape = new Area(new RoundRectangle2D.Double(x + 1.5, y, w - 3, TAG_HIGH, TAG_HIGH, TAG_HIGH));
        shape.add(new Area(point));
        Color ink = new Color(0x1B1140);
        g2.setColor(new Color(0, 0, 0, 70));
        g2.translate(0, 2.5);
        g2.fill(shape);
        g2.translate(0, -2.5);
        g2.setPaint(new GradientPaint(0, (float) y, Color.WHITE, 0, (float) (y + TAG_HIGH), new Color(0xE9E4FF)));
        g2.fill(shape);
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(shape);
        String words = words();
        g2.setFont(tagFont());
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(words, (float) (x + (w - fm.stringWidth(words)) / 2.0),
                (float) (y + (TAG_HIGH + fm.getAscent() - fm.getDescent()) / 2.0));
    }
}
