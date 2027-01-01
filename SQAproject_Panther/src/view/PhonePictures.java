package view;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * The pictures of the page a phone opens to become the controller of a player: the logo of the game and the round
 * panther in the color of a player, as small PNG files made from the pictures of the game.
 */
public final class PhonePictures {

    private PhonePictures() {
    }

    /**
     * @return the logo of the game, 160 pixels across, as a PNG file; no bytes if it cannot be made
     */
    public static byte[] logo() {
        try {
            BufferedImage full = ImageIO.read(PhonePictures.class.getResource("/view/images/logo_light.png"));
            int side = 160;
            BufferedImage small = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = small.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            double scale = Math.min(side / (double) full.getWidth(), side / (double) full.getHeight());
            int w = (int) Math.round(full.getWidth() * scale);
            int h = (int) Math.round(full.getHeight() * scale);
            g2.drawImage(full, (side - w) / 2, (side - h) / 2, w, h, null);
            g2.dispose();
            return png(small);
        } catch (IOException | RuntimeException e) {
            return new byte[0];
        }
    }

    /**
     * @param rgb the color of a player
     * @return the round panther in that color, 128 pixels across, as a PNG file; no bytes if it cannot be made
     */
    public static byte[] avatar(int rgb) {
        try {
            int side = 128;
            BufferedImage picture = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = picture.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            Theme.Panther.paintAvatar(g2, side / 2.0, side / 2.0, side - 4, new Color(rgb & 0xFFFFFF), 0);
            g2.dispose();
            return png(picture);
        } catch (IOException | RuntimeException e) {
            return new byte[0];
        }
    }

    private static byte[] png(BufferedImage picture) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(picture, "png", out);
        return out.toByteArray();
    }
}
