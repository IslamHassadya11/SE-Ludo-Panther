package view;

import model.Player;
import model.PlayerAccounts;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.util.function.Consumer;

/**
 * The Edit window of a player's profile, opened with Edit on the player card. The player picks the color of the
 * panther from the colors of the game or any color with Choose color, picks the picture of the profile from the
 * five panther pictures, and can change the password: the password of now, the new one, and a Show key to check
 * what was typed. The passwords are handed to the controller as {@code char[]} and the fields are cleared at once.
 */
public final class PlayerEditWindow {

    /**
     * Receives what the player does in the Edit window.
     */
    public interface Listener {

        /**
         * A color was picked for the panther.
         *
         * @param pane the window, to say what happened
         * @param rgb  the color
         */
        void colorChosen(Pane pane, int rgb);

        /**
         * A panther picture was picked for the profile.
         *
         * @param pane    the window, to say what happened
         * @param picture the picture
         */
        void pictureChosen(Pane pane, PlayerAccounts.Picture picture);

        /**
         * Save password was pressed. The arrays should be wiped after use.
         *
         * @param pane    the window, to say what happened
         * @param current the password of now
         * @param next    the new password
         */
        void passwordChangeRequested(Pane pane, char[] current, char[] next);
    }

    private PlayerEditWindow() {
    }

    /**
     * Shows the window over the dimmed screen until Close or Esc is pressed.
     *
     * @param parent   the screen behind the window
     * @param profile  the profile of the player
     * @param listener receives what the player does
     */
    public static void show(Component parent, PlayerAccounts.Profile profile, Listener listener) {
        show(parent, profile, listener, false);
    }

    /**
     * Opens the window for a player or for the admin of the game.
     *
     * @param parent   a component of the screen the window stands over
     * @param profile  the profile that is edited
     * @param listener hears what is chosen
     * @param admin    {@code true} if the admin of the game edits the profile: the golden panther can be picked
     */
    public static void show(Component parent, PlayerAccounts.Profile profile, Listener listener, boolean admin) {
        String title = Assets.Texts.get("player.edit.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        Pane pane = new Pane(profile, listener, SaveWindows.scale(parent), admin);
        pane.close.addActionListener(e -> dialog.dispose());
        SaveWindows.show(dialog, parent, pane, pane.close, () -> { }, title);
    }

    /**
     * The card of the window with everything on it.
     */
    public static final class Pane extends Keys.StripedCard {

        private final Listener listener;
        private final JPanel colors = new JPanel(new GridLayout(2, 6, 8, 8));
        private final JPanel pictures = new JPanel(new GridLayout(0, 5, 8, 8));
        private final Widgets.Button anyColor = PlayerParts.key(Assets.Texts.get("player.edit.anyColor"),
                new Color(0xE83E8C), new Color(0xFF8FC8), 13f);
        private PlayerAccounts.Picture picture;
        private final Widgets.PasswordField current = new Widgets.PasswordField(16,
                Assets.Texts.get("player.edit.current"));
        private final Widgets.PasswordField next = new Widgets.PasswordField(16,
                Assets.Texts.get("player.edit.new"));
        private final AbstractButton show = new Keys.Chip(Assets.Texts.get("login.show"), new Color(0x7DD3FC),
                new Color(0x0284C7));
        private final Decor.ProblemBox message = new Decor.ProblemBox(" ", Theme.Fonts.baseFont(13f, true),
                Theme.textMuted(), 340);
        private final Widgets.Button save = PlayerParts.key(Assets.Texts.get("player.edit.save"),
                new Color(0x8B5CF6), new Color(0xB79CFF), 15f);
        /** Close, made as Save password is: the same letters and the same size, in a quiet grey. */
        final Widgets.Button close = PlayerParts.key(Assets.Texts.get("common.close"), new Color(0x64748B),
                new Color(0x94A3B8), 15f);
        private int chosen;
        private boolean revealed;

        /**
         * @param profile  the profile of the player
         * @param listener receives what the player does
         * @param s        how large the window is drawn
         */
        public Pane(PlayerAccounts.Profile profile, Listener listener, float s) {
            this(profile, listener, s, false);
        }

        /**
         * @param profile  the profile that is edited
         * @param listener hears what is chosen
         * @param s        how much larger the window is drawn
         * @param admin    {@code true} if the admin of the game edits the profile: the golden panther is offered
         */
        public Pane(PlayerAccounts.Profile profile, Listener listener, float s, boolean admin) {
            super(new GridBagLayout(), true, false, new Insets(Math.round(18 * s), Math.round(28 * s),
                    Math.round(22 * s), Math.round(28 * s)));
            this.listener = listener;
            this.chosen = profile.color();
            this.picture = profile.picture();
            anyColor.setName("playerEditAnyColor");
            anyColor.addActionListener(e -> {
                // While a color is picked the pictures here follow it at once; Cancel brings the color of before
                // back.
                int before = chosen;
                java.util.Optional<Color> picked = ColorPickerWindow.show(this, new Color(chosen), color -> {
                    chosen = color.getRGB() & 0xFFFFFF;
                    colors.repaint();
                    pictures.repaint();
                });
                if (picked.isPresent()) {
                    chosen = picked.get().getRGB() & 0xFFFFFF;
                    if (listener != null) {
                        listener.colorChosen(this, chosen);
                    }
                } else {
                    chosen = before;
                }
                colors.repaint();
                pictures.repaint();
            });
            save.setName("playerEditSave");
            close.setName("playerEditClose");
            show.setFocusable(false);
            show.addActionListener(e -> {
                revealed = !revealed;
                current.setRevealed(revealed);
                next.setRevealed(revealed);
                show.setText(Assets.Texts.get(revealed ? "login.hide" : "login.show"));
            });
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            add(SaveWindows.ribbon(Assets.Texts.get("player.edit.title"), new Color(0x2563EB), Theme.Brand.CYAN, s),
                    c);
            c.gridy++;
            c.insets = new Insets(14, 0, 8, 0);
            add(PlayerParts.comic(Assets.Texts.get("player.edit.color"), 17f, PlayerParts.PURPLE), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            colors.setOpaque(false);
            for (Player.Color color : Player.Color.PRESETS) {
                colors.add(new Swatch(color));
            }
            c.fill = GridBagConstraints.NONE;
            c.anchor = GridBagConstraints.LINE_START;
            JPanel colorRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            colorRow.setOpaque(false);
            colorRow.add(colors);
            colorRow.add(Box.createHorizontalStrut(14));
            colorRow.add(anyColor);
            add(colorRow, c);
            c.fill = GridBagConstraints.HORIZONTAL;
            c.gridy++;
            c.insets = new Insets(22, 0, 8, 0);
            add(PlayerParts.comic(Assets.Texts.get("player.edit.picture"), 17f, PlayerParts.PURPLE), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            pictures.setOpaque(false);
            // Two rows of pictures. The golden panther is the admin's: only the admin is offered it, in a row of
            // six so the two rows stay even.
            if (admin) {
                ((GridLayout) pictures.getLayout()).setColumns(6);
            }
            for (PlayerAccounts.Picture each : PlayerAccounts.Picture.values()) {
                if (!each.adminOnly() || admin) {
                    pictures.add(new PictureKey(each));
                }
            }
            c.fill = GridBagConstraints.NONE;
            add(pictures, c);
            c.fill = GridBagConstraints.HORIZONTAL;
            c.gridy++;
            c.insets = new Insets(22, 0, 8, 0);
            add(PlayerParts.comic(Assets.Texts.get("player.edit.password"), 17f, PlayerParts.PURPLE), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 10, 0);
            add(Keys.raised(current, new Color(0x60A5FA)), c);
            c.gridy++;
            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setOpaque(false);
            row.add(Keys.raised(next, Theme.Brand.LIGHT_PINK), BorderLayout.CENTER);
            row.add(show, BorderLayout.LINE_END);
            add(row, c);
            c.gridy++;
            c.insets = new Insets(4, 0, 14, 0);
            add(message, c);
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
            keys.setOpaque(false);
            keys.add(close);
            keys.add(save);
            add(keys, c);
            save.addActionListener(e -> {
                char[] now = current.takePassword();
                char[] wanted = next.takePassword();
                if (listener != null) {
                    listener.passwordChangeRequested(this, now, wanted);
                }
            });
            next.addActionListener(e -> save.doClick());
            Assets.Texts.applyOrientation(this);
        }

        /**
         * Says what happened: the password was changed, or why it was not.
         *
         * @param text    what to tell the player
         * @param problem {@code true} for a problem, {@code false} for good news
         */
        public void showMessage(String text, boolean problem) {
            message.setForeground(problem ? Theme.error() : PlayerParts.GREEN);
            message.setText(text);
        }

        /**
         * Shows another color as the chosen one, after the server kept it.
         *
         * @param rgb the color
         */
        public void showColor(int rgb) {
            chosen = rgb;
            colors.repaint();
            pictures.repaint();
        }

        /**
         * Shows another panther picture as the chosen one, after the server kept it.
         *
         * @param kept the picture
         */
        public void showPicture(PlayerAccounts.Picture kept) {
            picture = kept;
            pictures.repaint();
        }

        /**
         * @return the color and the panther picture that are shown as chosen
         */
        String chosenLook() {
            return String.format("%06X", chosen) + " " + picture;
        }

        /**
         * One panther picture as a round key, in the chosen color; the chosen one has an ink ring around it.
         */
        private final class PictureKey extends JButton {

            private final PlayerAccounts.Picture shown;

            PictureKey(PlayerAccounts.Picture shown) {
                this.shown = shown;
                String name = Assets.Texts.get("player.picture." + shown.name());
                setName("picture " + shown.name());
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setPreferredSize(new Dimension(62, 62));
                setToolTipText(name);
                getAccessibleContext().setAccessibleName(name);
                addActionListener(e -> {
                    if (listener != null) {
                        listener.pictureChosen(Pane.this, shown);
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double d = Math.min(getWidth(), getHeight()) - 10;
                double x = (getWidth() - d) / 2;
                double y = (getHeight() - d) / 2;
                ShopArt.paintPicture(g2, shown, new Color(chosen), getWidth() / 2.0, getHeight() / 2.0, d);
                if (shown == picture) {
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(3f));
                    g2.draw(new Ellipse2D.Double(x - 3, y - 3, d + 6, d + 6));
                }
                g2.dispose();
            }
        }

        /**
         * @return what the window says under the fields
         */
        public String message() {
            return message.getText();
        }

        /**
         * One color of the game as a round key; the chosen one has an ink ring around it.
         */
        private final class Swatch extends JButton {

            private final Player.Color color;

            Swatch(Player.Color color) {
                this.color = color;
                setName("color " + color.name());
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setPreferredSize(new Dimension(40, 40));
                setToolTipText(Assets.Texts.color(color));
                getAccessibleContext().setAccessibleName(Assets.Texts.color(color));
                addActionListener(e -> {
                    if (listener != null) {
                        listener.colorChosen(Pane.this, color.rgb());
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double d = Math.min(getWidth(), getHeight()) - 8;
                double x = (getWidth() - d) / 2;
                double y = (getHeight() - d) / 2;
                Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, d, new Color(color.rgb()), 0);
                if (color.rgb() == chosen) {
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(3f));
                    g2.draw(new Ellipse2D.Double(x - 3, y - 3, d + 6, d + 6));
                }
                g2.dispose();
            }
        }
    }

    /**
     * Runs something with the window's pane; used by the controller's tests.
     *
     * @param profile  the profile of the player
     * @param listener receives what the player does
     * @param with     what to do with the pane
     */
    static void withPane(PlayerAccounts.Profile profile, Listener listener, Consumer<Pane> with) {
        with.accept(new Pane(profile, listener, 1f));
    }
}
