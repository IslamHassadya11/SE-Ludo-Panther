package view;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

/**
 * The login screen of a player. A player with a profile on the Panther server logs in with a username and a password
 * to keep the level, the coins and the friends; a player without one presses Register in the green row and makes a
 * profile with the same two fields. The password is handed to the controller as {@code char[]} and the field is
 * cleared at once; a Show key lets the player check what was typed.
 */
public final class PlayerLoginPanel extends Widgets.Background {

    /**
     * Receives what happens on the player login screen. The password arrays should be wiped after use.
     */
    public interface Listener {

        /**
         * Log in was pressed.
         *
         * @param username the typed username
         * @param password the typed password
         */
        void playerLoginRequested(String username, char[] password);

        /**
         * Register was pressed while a new profile is being made.
         *
         * @param username the username of the new profile
         * @param password its password
         */
        void playerRegisterRequested(String username, char[] password);

        /**
         * Back was pressed.
         */
        void playerLoginCancelled();
    }

    private static final Color GREEN = new Color(0x16A34A);

    private final Decor.ComicTitle title = new Decor.ComicTitle(upper(Assets.Texts.get("player.login.title")), 36f);
    private final Decor.InfoBox intro = new Decor.InfoBox(Assets.Texts.get("player.login.intro"), Theme.Brand.BLUE);
    private final Widgets.TextField username = new Widgets.TextField(18, Assets.Texts.get("login.username"));
    private final Widgets.PasswordField password = new Widgets.PasswordField(18, Assets.Texts.get("login.password"));
    private final AbstractButton showPasswordButton = new Keys.Chip(Assets.Texts.get("login.show"),
            new Color(0x7DD3FC), new Color(0x0284C7));
    private final Decor.ProblemBox message = new Decor.ProblemBox(" ", Theme.Fonts.BASE, Theme.text(), 420);
    private final Widgets.Button login = new Widgets.Button(Assets.Texts.get("player.login.title"), Theme.Brand.PINK,
            true);
    private final Widgets.Button other = new Widgets.Button(Assets.Texts.get("player.login.register"), GREEN, true);
    private final JLabel question = new JLabel(Assets.Texts.get("player.login.noAccount"));
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /** While a new profile is made the password is typed twice: the second time, and its heading. */
    private final Widgets.PasswordField again = new Widgets.PasswordField(18, Assets.Texts.get("player.register.again"));
    private final JComponent againLabel = Decor.fieldLabel(label(Assets.Texts.get("player.register.againLabel"),
            Theme.text()));
    private final JComponent againField = Keys.raised(again, Theme.Brand.LIGHT_PINK);
    /** The logo: big while logging in, smaller while a new profile is made, so the longer form fits. */
    private final Widgets.Logo bigLogo = new Widgets.Logo(130);
    private final Widgets.Logo smallLogo = new Widgets.Logo(84);
    private Listener listener;
    /** {@code true} while the screen makes a new profile instead of logging in. */
    private boolean registering;
    /** {@code true} while the password is shown in plain text. */
    private boolean revealed;

    /**
     * Builds the screen.
     */
    public PlayerLoginPanel() {
        super(new GridBagLayout());
        showPasswordButton.setFocusable(false);
        showPasswordButton.setToolTipText(Assets.Texts.get("login.showTip"));
        showPasswordButton.addActionListener(e -> setRevealed(!revealed));
        message.setFont(Theme.Fonts.BASE);
        other.setGradient(new Color(0x16A34A), new Color(0x34D399));
        other.setFont(Theme.Fonts.baseFont(15, true));
        other.setBorder(BorderFactory.createEmptyBorder(6, 20, 6, 20));
        other.setName("playerLoginOther");
        login.setName("playerLoginGo");
        build();

        username.addActionListener(e -> password.requestFocusInWindow());
        password.addActionListener(e -> {
            if (registering) {
                again.requestFocusInWindow();
            } else {
                login.doClick();
            }
        });
        again.addActionListener(e -> login.doClick());
        other.addActionListener(e -> setRegistering(!registering));
        login.addActionListener(e -> {
            if (!login.isEnabled() || listener == null) {
                return;
            }
            String name = username.getText().strip();
            char[] typed = password.takePassword();
            setRevealed(false);
            if (registering) {
                // A new password is typed twice, so a slip of the finger does not lock the player out.
                char[] second = again.takePassword();
                boolean same = java.util.Arrays.equals(typed, second);
                java.util.Arrays.fill(second, '\0');
                if (!same) {
                    java.util.Arrays.fill(typed, '\0');
                    showProblem(Assets.Texts.get("player.register.notSame"));
                    return;
                }
                listener.playerRegisterRequested(name, typed);
            } else {
                listener.playerLoginRequested(name, typed);
            }
        });
        back.addActionListener(e -> {
            if (listener != null) {
                listener.playerLoginCancelled();
            }
        });
    }

    /**
     * Arranges the screen: the card in the middle with the logo on its colored band.
     */
    private void build() {
        JPanel card = new Widgets.GlowCard(new GridBagLayout(), 150);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.insets = new Insets(4, 0, 4, 0);
        card.add(bigLogo, c);
        card.add(smallLogo, c);
        smallLogo.setVisible(false);
        c.gridy++;
        title.setMinimumSize(null);
        card.add(title, c);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(intro, c);

        c.insets = new Insets(14, 0, 2, 0);
        c.gridy++;
        card.add(Decor.fieldLabel(label(Assets.Texts.get("login.username"), Theme.text())), c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        card.add(Keys.raised(username, new Color(0x60A5FA)), c);
        c.insets = new Insets(10, 0, 2, 0);
        c.gridy++;
        card.add(Decor.fieldLabel(label(Assets.Texts.get("login.password"), Theme.text())), c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        JPanel passwordRow = new JPanel(new BorderLayout(6, 0));
        passwordRow.setOpaque(false);
        passwordRow.add(Keys.raised(password, Theme.Brand.LIGHT_PINK), BorderLayout.CENTER);
        passwordRow.add(showPasswordButton, BorderLayout.LINE_END);
        card.add(passwordRow, c);
        c.insets = new Insets(10, 0, 2, 0);
        c.gridy++;
        card.add(againLabel, c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        card.add(againField, c);
        againLabel.setVisible(false);
        againField.setVisible(false);
        JLabel line = label(Assets.Texts.get("player.login.server"), Theme.textMuted());
        line.setFont(Theme.Fonts.baseFont(13, true));
        c.gridy++;
        card.add(line, c);

        // What went wrong stands right under the fields, above the offer to register.
        c.insets = new Insets(8, 0, 2, 0);
        c.gridy++;
        card.add(message, c);

        c.insets = new Insets(6, 0, 6, 0);
        c.gridy++;
        card.add(new OtherRow(), c);

        c.gridy++;
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.setOpaque(false);
        buttons.add(login);
        card.add(buttons, c);
        Widgets.PageLayout.centerWithBack(this, back, card);
        Assets.Texts.applyOrientation(this);
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the player does on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Clears the form for a new login.
     */
    public void reset() {
        username.setText("");
        password.clear();
        again.clear();
        setRevealed(false);
        setRegistering(false);
        setBusy(false);
        showMessage(" ", false);
        username.requestFocusInWindow();
    }

    /**
     * Switches between logging in and making a new profile.
     *
     * @param register {@code true} to make a new profile
     */
    public void setRegistering(boolean register) {
        registering = register;
        title.setText(upper(Assets.Texts.get(register ? "player.register.title" : "player.login.title")));
        intro.setText(Assets.Texts.get(register ? "player.register.intro" : "player.login.intro"));
        login.setText(Assets.Texts.get(register ? "player.login.register" : "player.login.title"));
        question.setText(Assets.Texts.get(register ? "player.register.haveAccount" : "player.login.noAccount"));
        other.setText(Assets.Texts.get(register ? "player.login.title" : "player.login.register"));
        again.clear();
        againLabel.setVisible(register);
        againField.setVisible(register);
        bigLogo.setVisible(!register);
        smallLogo.setVisible(register);
        showMessage(" ", false);
        revalidate();
        repaint();
    }

    /**
     * @return {@code true} while the screen makes a new profile
     */
    public boolean isRegistering() {
        return registering;
    }

    /**
     * @param busy {@code true} while the server is asked
     */
    public void setBusy(boolean busy) {
        username.setEnabled(!busy);
        password.setEnabled(!busy);
        again.setEnabled(!busy);
        showPasswordButton.setEnabled(!busy);
        login.setEnabled(!busy);
        other.setEnabled(!busy);
        if (busy) {
            showMessage(Assets.Texts.get("login.checking"), false);
        }
    }

    /**
     * Says why the server refused, or that it could not be reached.
     *
     * @param text what to tell the player
     */
    public void showProblem(String text) {
        setBusy(false);
        showMessage(text, true);
        password.requestFocusInWindow();
    }

    private void showMessage(String text, boolean problem) {
        message.setForeground(problem ? Theme.error() : Theme.textMuted());
        message.setText(text);
    }

    private void setRevealed(boolean reveal) {
        revealed = reveal;
        password.setRevealed(reveal);
        again.setRevealed(reveal);
        showPasswordButton.setText(Assets.Texts.get(reveal ? "login.hide" : "login.show"));
    }

    private static String upper(String text) {
        return text.toUpperCase(Locale.ROOT);
    }

    private static JLabel label(String value, Color color) {
        JLabel label = new JLabel(value);
        label.setFont(Theme.Fonts.BASE);
        label.setForeground(color);
        return label;
    }

    /**
     * The green row under the fields: the green panther, the question, and the key that switches between logging in
     * and making a new profile.
     */
    private final class OtherRow extends JPanel {

        OtherRow() {
            super(new BorderLayout(12, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
            JComponent panther = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, getHeight() - 2,
                            new Color(0x2EE66B), 0);
                    g2.dispose();
                }
            };
            panther.setPreferredSize(new Dimension(40, 40));
            question.setFont(Theme.Fonts.baseFont(15, true));
            question.setForeground(Theme.text());
            add(panther, BorderLayout.LINE_START);
            add(question, BorderLayout.CENTER);
            add(other, BorderLayout.LINE_END);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 3, 18, 18);
            g2.setColor(Theme.mix(GREEN, Decor.face(), 0.14));
            g2.fill(box);
            g2.setColor(GREEN);
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(box);
            g2.dispose();
        }
    }
}
