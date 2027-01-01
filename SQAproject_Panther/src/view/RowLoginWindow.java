package view;

import javax.swing.*;
import java.awt.*;

/**
 * The small login window of one row of New Game: the player of that row logs in to a profile on the Panther server,
 * so the game counts for it. It asks for the username and the password; a Show key lets the player check what was
 * typed. The password is handed to the controller as {@code char[]} and the field is cleared at once.
 */
public final class RowLoginWindow {

    /**
     * Receives what the player does in the window.
     */
    public interface Listener {

        /**
         * Log in was pressed. The array should be wiped after use.
         *
         * @param pane     the window, to say what happened or to close it
         * @param username the typed username
         * @param password the typed password
         */
        void rowLoginRequested(Pane pane, String username, char[] password);
    }

    private RowLoginWindow() {
    }

    /**
     * Shows the window over the dimmed screen until the player is logged in, or Close or Esc is pressed.
     *
     * @param parent   the screen behind the window
     * @param player   the number of the player, from 1
     * @param listener receives what the player does
     */
    public static void show(Component parent, int player, Listener listener) {
        show(parent, player, "", listener);
    }

    /**
     * Shows the window with a username written in it already.
     *
     * @param parent   the screen behind the window
     * @param player   the number of the player, from 1
     * @param typed    the name the player typed in the row of New Game, or an empty text
     * @param listener receives what the player does
     */
    public static void show(Component parent, int player, String typed, Listener listener) {
        String title = Assets.Texts.get("setup.login.title", player);
        JDialog dialog = SaveWindows.dialog(parent, title);
        Pane pane = new Pane(title, listener, SaveWindows.scale(parent));
        if (typed != null && !typed.isBlank()) {
            pane.username.setText(typed.trim());
            // The name is there: the password is the next thing to type.
            javax.swing.SwingUtilities.invokeLater(pane.password::requestFocusInWindow);
        }
        pane.onClose = dialog::dispose;
        SaveWindows.show(dialog, parent, pane, pane.close, () -> { }, title);
    }

    /**
     * The card of the window with everything on it.
     */
    public static final class Pane extends Keys.StripedCard {

        private final Widgets.TextField username = new Widgets.TextField(16, Assets.Texts.get("login.username"));
        private final Widgets.PasswordField password = new Widgets.PasswordField(16,
                Assets.Texts.get("login.password"));
        private final AbstractButton show = new Keys.Chip(Assets.Texts.get("login.show"), new Color(0x7DD3FC),
                new Color(0x0284C7));
        private final Decor.ProblemBox message = new Decor.ProblemBox(" ", Theme.Fonts.baseFont(13f, true),
                Theme.textMuted(), 320);
        private final Widgets.Button login = PlayerParts.key(Assets.Texts.get("player.login.title"),
                new Color(0xE83E8C), new Color(0xFF8FC8), 15f);
        final PlayerParts.WhiteKey close = new PlayerParts.WhiteKey(Assets.Texts.get("common.close"));
        private Runnable onClose = () -> { };
        private boolean revealed;

        /**
         * @param title    the title of the window
         * @param listener receives what the player does
         * @param s        how large the window is drawn
         */
        public Pane(String title, Listener listener, float s) {
            super(new GridBagLayout(), true, false, new Insets(Math.round(18 * s), Math.round(28 * s),
                    Math.round(22 * s), Math.round(28 * s)));
            login.setName("rowLoginGo");
            close.setName("rowLoginClose");
            show.setFocusable(false);
            show.addActionListener(e -> {
                revealed = !revealed;
                password.setRevealed(revealed);
                show.setText(Assets.Texts.get(revealed ? "login.hide" : "login.show"));
            });
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            add(SaveWindows.ribbon(title, new Color(0x8B5CF6), Theme.Brand.CYAN, s), c);
            c.gridy++;
            c.insets = new Insets(8, 0, 8, 0);
            add(PlayerParts.label(Assets.Texts.get("setup.login.line"), 13.5f, true, PlayerParts.words()), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 6, 0);
            add(Keys.raised(username, new Color(0x60A5FA)), c);
            c.gridy++;
            JPanel row = new JPanel(new BorderLayout(6, 0));
            row.setOpaque(false);
            row.add(Keys.raised(password, Theme.Brand.LIGHT_PINK), BorderLayout.CENTER);
            row.add(show, BorderLayout.LINE_END);
            add(row, c);
            c.gridy++;
            c.insets = new Insets(2, 0, 8, 0);
            add(message, c);
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
            keys.setOpaque(false);
            keys.add(close);
            keys.add(login);
            add(keys, c);
            close.addActionListener(e -> onClose.run());
            username.addActionListener(e -> password.requestFocusInWindow());
            password.addActionListener(e -> login.doClick());
            login.addActionListener(e -> {
                if (!login.isEnabled() || listener == null) {
                    return;
                }
                String name = username.getText().strip();
                char[] typed = password.takePassword();
                setBusy(true);
                listener.rowLoginRequested(this, name, typed);
            });
            Assets.Texts.applyOrientation(this);
        }

        private void setBusy(boolean busy) {
            login.setEnabled(!busy);
            username.setEnabled(!busy);
            password.setEnabled(!busy);
            if (busy) {
                message.setForeground(Theme.textMuted());
                message.setText(Assets.Texts.get("login.checking"));
            }
        }

        /**
         * Says why the player could not be logged in; the window stays open for another try.
         *
         * @param text what to tell the player
         */
        public void showProblem(String text) {
            setBusy(false);
            message.setForeground(Theme.error());
            message.setText(text);
        }

        /**
         * Closes the window: the player is logged in.
         */
        public void close() {
            onClose.run();
        }

        /**
         * @return what the window says under the fields
         */
        public String message() {
            return message.getText();
        }
    }
}
