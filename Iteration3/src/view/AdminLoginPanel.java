package view;

import model.Security;

import javax.swing.*;
import java.awt.*;
import java.util.List; // java.util.List, not java.awt.List
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Admin login screen (US-11, FR-60). Only the administrator logs in — players never need an account. Shows the
 * generic failure text (NFR-32) and counts down the wait after failed attempts (NFR-33). Passwords are handed to the
 * controller as {@code char[]} and the fields are cleared immediately.
 * <p>On the very first run no administrator account exists yet. The screen then asks for a username and a password
 * and creates the one admin account (FR-61, TD-20); after that it is a normal login screen. Instead of typing the
 * password twice, a Show button lets the admin check what was typed.
 */
public final class AdminLoginPanel extends Widgets.Background {

    /**
     * Receives what happens on the admin login screen. The password arrays should be wiped after use.
     */
    public interface Listener {

        /**
         * Log In was pressed.
         *
         * @param username the typed username
         * @param password the typed password
         */
        void loginRequested(String username, char[] password);

        /**
         * The first admin account should be created.
         *
         * @param username the new admin's username
         * @param password the password
         */
        void accountCreationRequested(String username, char[] password);

        /**
         * Back was pressed.
         */
        void loginCancelled();
    }

    private final Decor.ComicTitle title = new Decor.ComicTitle(upper(Assets.Texts.get("login.title")), 36f);
    private final Decor.InfoBox intro = new Decor.InfoBox(Assets.Texts.get("login.intro"), Theme.Brand.BLUE);
    private final Widgets.TextField username = new Widgets.TextField(18, Assets.Texts.get("login.username"));
    private final Widgets.PasswordField password = new Widgets.PasswordField(18, Assets.Texts.get("login.password"));
    private final AbstractButton showPasswordButton = new Keys.Chip(Assets.Texts.get("login.show"),
            new Color(0x7DD3FC), new Color(0x0284C7));
    private final Widgets.Paragraph message = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.text(), 420);
    private final Widgets.Button login = new Widgets.Button(Assets.Texts.get("login.logIn"), Theme.Brand.PINK, true);
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Timer countdown = new Timer(1000, e -> countdownTick());
    private BiConsumer<String, char[]> onLogin = (u, p) -> { };
    private java.util.function.BiConsumer<String, char[]> onCreate = (u, p) -> { };
    /** {@code true} while the screen creates the first admin account instead of logging in. */
    private boolean creating;
    /** {@code true} while the password is shown in plain text. */
    private boolean revealed;
    private String waitText = "";
    private int waitSeconds;

    /**
     * Builds the screen.
     */
    public AdminLoginPanel() {
        super(new GridBagLayout());
        showPasswordButton.setFocusable(false);
        showPasswordButton.setToolTipText(Assets.Texts.get("login.showTip"));
        showPasswordButton.addActionListener(e -> setRevealed(!revealed));
        message.setFont(Theme.Fonts.BASE);
        build();

        username.addActionListener(e -> password.requestFocusInWindow());
        password.addActionListener(e -> login.doClick());
        login.addActionListener(e -> {
            if (!login.isEnabled()) {
                return;
            }
            if (creating) {
                onCreate.accept(username.getText().strip(), password.takePassword());
            } else {
                onLogin.accept(username.getText().strip(), password.takePassword());
            }
            setRevealed(false);
        });
        setCreating(false);
    }

    /**
     * Arranges the screen: the card in the middle with the logo on its colored band.
     */
    private void build() {
        removeAll();
        buildForComputer();
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    /**
     * The screen on a computer: the card in the middle with the logo on its colored band.
     */
    private void buildForComputer() {
        JPanel card = new Widgets.GlowCard(new GridBagLayout(), 150);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.insets = new Insets(4, 0, 4, 0);
        Widgets.Logo logo = new Widgets.Logo(130);
        card.add(logo, c);
        c.gridy++;
        title.setTitleSize(36f);
        title.setMinimumSize(null);
        card.add(title, c);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        // The words in the box with the (i) sign.
        card.add(intro, c);

        c.insets = new Insets(14, 0, 2, 0);
        c.gridy++;
        card.add(Decor.fieldLabel(createLabel(Assets.Texts.get("login.username"), Theme.text())), c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        card.add(Keys.raised(username, new Color(0x60A5FA)), c);
        c.insets = new Insets(10, 0, 2, 0);
        c.gridy++;
        card.add(Decor.fieldLabel(createLabel(Assets.Texts.get("login.password"), Theme.text())), c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        JPanel passwordRow = new JPanel(new BorderLayout(6, 0));
        passwordRow.setOpaque(false);
        passwordRow.add(Keys.raised(password, Theme.Brand.LIGHT_PINK), BorderLayout.CENTER);
        passwordRow.add(showPasswordButton, BorderLayout.LINE_END);
        card.add(passwordRow, c);
        JLabel line = createLabel(Assets.Texts.get("login.secure"), Theme.textMuted());
        line.setFont(Theme.Fonts.baseFont(13, true));
        c.gridy++;
        card.add(line, c);

        c.insets = new Insets(10, 0, 6, 0);
        c.gridy++;
        card.add(message, c);

        c.gridy++;
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.setOpaque(false);
        buttons.add(login);
        card.add(buttons, c);
        Widgets.PageLayout.centerWithBack(this, back, card);
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        setOnLogin(listener::loginRequested);
        setOnCreate(listener::accountCreationRequested);
        setOnBack(listener::loginCancelled);
    }

    /**
     * @param handler called with username and password when Log In is pressed
     */
    private void setOnLogin(BiConsumer<String, char[]> handler) {
        this.onLogin = handler;
    }

    /**
     * @param handler called when the first admin account is to be created
     */
    private void setOnCreate(java.util.function.BiConsumer<String, char[]> handler) {
        this.onCreate = handler;
    }

    /**
     * @param handler called when Back is pressed
     */
    private void setOnBack(Runnable handler) {
        back.addActionListener(e -> handler.run());
    }

    /**
     * Clears the form for a new login.
     */
    public void reset() {
        countdown.stop();
        username.setText("");
        password.clear();
        setRevealed(false);
        setBusy(false);
        showText(" ", Theme.text());
        username.requestFocusInWindow();
    }

    /**
     * @param text a title
     * @return the title in capital letters, as the comic titles of the game are written
     */
    private static String upper(String text) {
        return text.toUpperCase(Locale.ROOT);
    }

    /**
     * Switches between logging in and creating the first admin account (TD-20).
     *
     * @param create {@code true} when no admin account exists yet
     */
    public void setCreating(boolean create) {
        creating = create;
        title.setText(upper(Assets.Texts.get(create ? "login.createTitle" : "login.title")));
        intro.setText(Assets.Texts.get(create ? "login.createIntro" : "login.intro"));
        login.setText(Assets.Texts.get(create ? "login.create" : "login.logIn"));
        revalidate();
        repaint();
    }

    /**
     * Shows the password in plain text or hides it again.
     */
    private void setRevealed(boolean reveal) {
        revealed = reveal;
        password.setRevealed(reveal);
        showPasswordButton.setText(Assets.Texts.get(reveal ? "login.hide" : "login.show"));
    }

    /**
     * @param busy {@code true} while the password is being checked
     */
    public void setBusy(boolean busy) {
        username.setEnabled(!busy);
        password.setEnabled(!busy);
        showPasswordButton.setEnabled(!busy);
        login.setEnabled(!busy && !countdown.isRunning());
        if (busy) {
            showText(Assets.Texts.get("login.checking"), Theme.textMuted());
        }
    }

    /**
     * Shows the generic failure text (NFR-32) and the seconds before the next attempt (NFR-33).
     *
     * @param waitSeconds seconds before the next attempt
     */
    public void showFailure(int waitSeconds) {
        startWait(Assets.Texts.get("login.failed"), waitSeconds);
        password.requestFocusInWindow();
    }

    /**
     * @param waitSeconds seconds before the next attempt
     */
    public void showLocked(int waitSeconds) {
        startWait(Assets.Texts.get("login.locked"), waitSeconds);
    }

    /**
     * Says that the admin account file was changed outside the game, so no login is accepted.
     */
    public void showTampered() {
        showText(Assets.Texts.get("login.tampered"), Theme.error());
    }

    /**
     * Shows why the new admin account could not be created.
     *
     * @param problems problems from the model
     */
    public void showCreateProblems(List<Security.Problem> problems) {
        StringBuilder text = new StringBuilder();
        problems.forEach(p -> text.append("• ").append(Assets.Texts.get("account.problem." + p.name())).append('\n'));
        showText(text.toString().strip(), Theme.error());
    }

    /**
     * Shows a failure message; if a wait is required (NFR-33) the Log In button stays disabled and a countdown runs.
     */
    private void startWait(String text, int seconds) {
        waitText = text;
        waitSeconds = seconds;
        username.setEnabled(true);
        password.setEnabled(true);
        if (seconds > 0) {
            login.setEnabled(false);
            countdown.restart();
        } else {
            login.setEnabled(true);
        }
        showWait();
    }

    /**
     * Runs once per second during a wait; re-enables Log In when the wait is over.
     */
    private void countdownTick() {
        waitSeconds--;
        if (waitSeconds <= 0) {
            countdown.stop();
            login.setEnabled(true);
        }
        showWait();
    }

    /**
     * Shows the failure message with the seconds still to wait.
     */
    private void showWait() {
        String suffix = waitSeconds > 0 ? Assets.Texts.get("login.wait", waitSeconds) : Assets.Texts.get("login.tryNow");
        showText(waitText + " " + suffix, Theme.error());
    }

    /**
     * Shows a status line in the given color.
     */
    private void showText(String text, Color color) {
        message.setForeground(color);
        message.setText(text);
    }


    /**
     * A label in the normal font.
     */
    private static JLabel createLabel(String value, Color color) {
        JLabel label = new JLabel(value);
        label.setFont(Theme.Fonts.BASE);
        label.setForeground(color);
        return label;
    }
}
