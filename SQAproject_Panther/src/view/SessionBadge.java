package view;

import model.PlayerAccounts;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

/**
 * The round picture of who is at this computer: the panther picture of the logged-in player in the player's color,
 * the grey panther of a guest, or the golden panther of the admin. It stands beside the name on the main menu and
 * in the corner of the other screens, so the player always sees whose profile is open. As a badge of its own, in
 * the corner, it carries the name beside the picture, the two in one pill.
 */
public final class SessionBadge extends JComponent {

    /** Who is at the computer. */
    public enum Who {
        /** Nobody yet: before the welcome screen was passed. The badge shows nothing. */
        NOBODY,
        /** A guest. */
        GUEST,
        /** A player who is logged in to a profile. */
        PLAYER,
        /** The admin of the game. */
        ADMIN
    }

    private final int size;
    private Who who = Who.NOBODY;
    private PlayerAccounts.Profile profile;

    /**
     * @param size the side of the badge, in pixels
     */
    public SessionBadge(int size) {
        this.size = size;
        setOpaque(false);
    }

    /**
     * Shows who is at the computer.
     *
     * @param now     who it is
     * @param profile the profile of a logged-in player, or {@code null}
     */
    public void show(Who now, PlayerAccounts.Profile profile) {
        this.who = now == null ? Who.NOBODY : now;
        this.profile = profile;
        String name = switch (who) {
            case NOBODY -> null;
            case GUEST -> Assets.Texts.get("menu.guest");
            case PLAYER -> profile == null ? null : profile.name();
            case ADMIN -> Assets.Texts.get("badge.admin");
        };
        setToolTipText(name);
        repaint();
    }

    /**
     * @return who the badge shows
     */
    public Who who() {
        return who;
    }

    /** @return the name beside the picture, or {@code null} */
    private String name() {
        return switch (who) {
            case NOBODY -> null;
            case GUEST -> Assets.Texts.get("menu.guest");
            case PLAYER -> profile == null ? null : profile.name();
            case ADMIN -> Assets.Texts.get("badge.admin");
        };
    }

    private Font nameFont(String name) {
        return Theme.Fonts.comicFont(18f, name);
    }

    @Override
    public Dimension getPreferredSize() {
        String name = name();
        if (name == null) {
            return new Dimension(size, size);
        }
        String shown = name.toUpperCase(java.util.Locale.ROOT);
        return new Dimension(size + 8 + getFontMetrics(nameFont(shown)).stringWidth(shown) + 18, size);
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
        String name = name();
        boolean ltr = getComponentOrientation().isLeftToRight();
        double side = Math.min(getWidth(), getHeight());
        if (name != null) {
            // The picture and the name in one pill, as on the main menu.
            String shown = name.toUpperCase(java.util.Locale.ROOT);
            double h = getHeight() - 6;
            java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1.5, 3, getWidth() - 3,
                    h, h, h);
            g2.setPaint(new GradientPaint(0, 0, new Color(0xC6CAD6), getWidth(), 0, new Color(0x9AA1B2)));
            g2.fill(pill);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(pill);
            g2.setFont(nameFont(shown));
            FontMetrics fm = g2.getFontMetrics();
            float tx = ltr ? (float) (side + 6) : 12f;
            float ty = (float) ((getHeight() + fm.getAscent() - fm.getDescent()) / 2.0);
            g2.setColor(Theme.Brand.INK);
            g2.drawString(shown, tx + 1.2f, ty + 1.2f);
            g2.setColor(Color.WHITE);
            g2.drawString(shown, tx, ty);
        }
        paint(g2, who, profile, ltr ? side / 2.0 : getWidth() - side / 2.0, getHeight() / 2.0, side);
        g2.dispose();
    }

    /**
     * Paints the round picture of who is at the computer, wherever it is wanted: as a badge of its own, or inside
     * the pill or the key that carries the name.
     *
     * @param g       graphics
     * @param who     who it is
     * @param profile the profile of a logged-in player, or {@code null}
     * @param cx      center x
     * @param cy      center y
     * @param side    the diameter in pixels
     */
    public static void paint(Graphics2D g, Who who, PlayerAccounts.Profile profile, double cx, double cy,
                             double side) {
        if (who == null || who == Who.NOBODY) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        // A dark disc behind, so the picture stands out on a light screen as on a dark one.
        g2.setColor(new Color(0x14, 0x10, 0x2A));
        g2.fill(new Ellipse2D.Double(cx - side / 2, cy - side / 2, side, side));
        double inner = side - 4;
        if (who == Who.PLAYER && profile != null) {
            ShopArt.paintProfile(g2, profile.picture(), profile.look(), new Color(profile.color()), cx, cy, inner);
        } else {
            BufferedImage picture = who == Who.ADMIN ? Assets.Images.get("images/panthers/pic_gold.png")
                    : ShopArt.guestPicture();
            if (picture != null) {
                ShopArt.paintPicture(g2, picture, cx, cy, inner);
            }
        }
        g2.setColor(who == Who.ADMIN ? new Color(0xFFC83D) : who == Who.GUEST ? new Color(0xC9D3E6)
                : profile == null ? Color.WHITE : new Color(profile.color()));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(new Ellipse2D.Double(cx - side / 2 + 1, cy - side / 2 + 1, side - 2, side - 2));
        g2.dispose();
    }
}
