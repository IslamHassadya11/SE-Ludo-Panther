package view;

import model.Security;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.List; // java.util.List, not java.awt.List
import java.util.Locale;

/**
 * Edit Profile (FR-62), opened from MANAGE on the main menu by the logged-in admin: the admin can change the username,
 * the password or both. The current password is always needed; a new password is typed twice, and leaving both
 * new-password fields empty keeps the password. Passwords are handed to the controller as {@code char[]} and the
 * fields are cleared at once. The card has the same colored band, logo and comic letters as the login screen, and Back
 * sits in the top corner like on every screen.
 */
public final class ProfilePanel extends Widgets.Background {

    /**
     * Receives what happens on Edit Profile. The password arrays should be wiped after use.
     */
    public interface Listener {

        /**
         * Save was pressed.
         *
         * @param username    the username to have from now on
         * @param current     the current password
         * @param newPassword the new password, or empty to keep the password
         * @param repeat      the new password again
         */
        void profileSaveRequested(String username, char[] current, char[] newPassword, char[] repeat);

        /**
         * Back was pressed.
         */
        void profileClosed();

        /**
         * Create online profile was pressed: the admin wants a profile on the Panther server, to play online like every
         * player.
         */
        default void onlineCreateRequested() {
        }

        /**
         * Log in to my online profile, or Use another online profile, was pressed: the login screen of the players opens.
         */
        default void onlineLoginRequested() {
        }

        /**
         * Edit online profile was pressed: the Edit window every player has opens.
         */
        default void onlineEditRequested() {
        }

        /**
         * Open my profile page was pressed.
         */
        default void onlinePageRequested() {
        }
    }

    private static final Color BLUE = Theme.Brand.BLUE;
    private static final Color PINK = Theme.Brand.PINK;

    private final Widgets.TextField username = new Widgets.TextField(20, Assets.Texts.get("login.username"));
    private final Widgets.PasswordField current = new Widgets.PasswordField(20, Assets.Texts.get("profile.current"));
    private final Widgets.PasswordField newPassword = new Widgets.PasswordField(20, Assets.Texts.get("profile.new"));
    private final Widgets.PasswordField repeat = new Widgets.PasswordField(20, Assets.Texts.get("profile.repeat"));
    private final AbstractButton showPasswordButton = new Keys.Chip(Assets.Texts.get("login.show"),
            new Color(0x7DD3FC), new Color(0x0284C7));
    private final Widgets.Paragraph message = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.text(), 440);
    private final Widgets.Button save = new Widgets.Button(Assets.Texts.get("profile.save"), PINK, true);
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /** {@code true} while the passwords are shown in plain text. */
    private boolean revealed;

    private static final String ADMIN = "ADMIN";
    private static final String ONLINE = "ONLINE";
    private static final Color TAB_FACE = new Color(0xF472B6);
    private static final Color TAB_SIDE = new Color(0x9D174D);
    /** The switch between the two profiles of the admin. */
    private final Keys.Chip adminTab = new Keys.Chip(Assets.Texts.get("profile.tab.admin"), TAB_FACE, TAB_SIDE);
    private final Keys.Chip onlineTab = new Keys.Chip(Assets.Texts.get("profile.tab.online"), TAB_FACE, TAB_SIDE);
    /** Holds the form of the admin profile and the page of the online profile; one of them shows. */
    private final JPanel body = new JPanel(new java.awt.CardLayout());
    /** The page of the online profile; filled by {@link #showOnline}. */
    private final JPanel online = new JPanel(new GridBagLayout());
    private Listener heard = new Listener() {
        @Override
        public void profileSaveRequested(String username, char[] current, char[] newPassword, char[] repeat) {
        }

        @Override
        public void profileClosed() {
        }
    };

    /**
     * Builds the screen.
     */
    public ProfilePanel() {
        super(new GridBagLayout());
        showPasswordButton.setFocusable(false);
        showPasswordButton.setToolTipText(Assets.Texts.get("login.showTip"));
        showPasswordButton.addActionListener(e -> setRevealed(!revealed));
        message.setFont(Theme.Fonts.BASE);
        body.setOpaque(false);
        online.setOpaque(false);
        javax.swing.ButtonGroup tabs = new javax.swing.ButtonGroup();
        tabs.add(adminTab);
        tabs.add(onlineTab);
        adminTab.setName("profileTabAdmin");
        onlineTab.setName("profileTabOnline");
        adminTab.setSelected(true);
        adminTab.addActionListener(e -> showTab(false));
        onlineTab.addActionListener(e -> showTab(true));
        showOnline(null, false, null);
        arrange();
        username.addActionListener(e -> current.requestFocusInWindow());
        current.addActionListener(e -> newPassword.requestFocusInWindow());
        newPassword.addActionListener(e -> repeat.requestFocusInWindow());
        repeat.addActionListener(e -> save.doClick());
        Assets.Texts.applyOrientation(this);
    }

    /**
     * Arranges the screen: the card in the middle.
     */
    private void arrange() {
        removeAll();
        for (javax.swing.text.JTextComponent field : List.of(username, current, newPassword, repeat)) {
            ((JTextField) field).setColumns(20);
        }
        message.setFlexible(false);
        buildForComputer();
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    /**
     * The screen on a computer: one card in the middle with the back key in the corner.
     */
    private void buildForComputer() {
        setBorder(null);
        JPanel card = new Widgets.GlowCard(new GridBagLayout(), 112);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.insets = new Insets(4, 0, 4, 0);
        card.add(new Widgets.Logo(86), c);
        c.gridy++;
        card.add(new Decor.ComicTitle(Assets.Texts.get("profile.title").toUpperCase(Locale.ROOT), 36f), c);
        // The admin has two profiles: the one of the admin at this computer, and an online profile to play with.
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        tabs.setOpaque(false);
        tabs.add(adminTab);
        tabs.add(onlineTab);
        c.gridy++;
        card.add(tabs, c);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(body, c);
        JPanel whole = card;
        card = new JPanel(new GridBagLayout());
        card.setOpaque(false);
        body.removeAll();
        body.add(card, ADMIN);
        body.add(online, ONLINE);
        c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.insets = new Insets(4, 0, 4, 0);
        c.fill = GridBagConstraints.HORIZONTAL;
        card.add(new Decor.InfoBox(Assets.Texts.get("profile.intro"), PINK), c);

        addField(card, c, Assets.Texts.get("profile.usernameCaption"), BLUE, username, 8);
        JPanel currentRow = new JPanel(new BorderLayout(6, 0));
        currentRow.setOpaque(false);
        currentRow.add(Keys.raised(current, Theme.Brand.LIGHT_PINK), BorderLayout.CENTER);
        currentRow.add(showPasswordButton, BorderLayout.LINE_END);
        addField(card, c, Assets.Texts.get("profile.currentCaption"), PINK, currentRow, 6);
        addField(card, c, Assets.Texts.get("profile.newCaption"), PINK, newPassword, 6);
        addField(card, c, Assets.Texts.get("profile.repeatCaption"), PINK, repeat, 4);
        Widgets.Paragraph rules = new Widgets.Paragraph(Assets.Texts.get("profile.rules", Security.PASSWORD_MIN,
                Security.USERNAME_MIN, Security.USERNAME_MAX), Theme.Fonts.baseFont(13, true), Theme.textMuted(), 440);
        c.gridy++;
        c.insets = new Insets(4, 0, 2, 0);
        card.add(rules, c);

        c.insets = new Insets(6, 0, 4, 0);
        c.gridy++;
        card.add(message, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.setOpaque(false);
        buttons.add(save);
        c.gridy++;
        card.add(buttons, c);
        Widgets.PageLayout.centerWithBack(this, back, whole);
        showTab(onlineTab.isSelected());
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        heard = listener;
        save.addActionListener(e -> {
            if (save.isEnabled()) {
                listener.profileSaveRequested(username.getText().strip(), current.takePassword(),
                        newPassword.takePassword(), repeat.takePassword());
                setRevealed(false);
            }
        });
        back.addActionListener(e -> listener.profileClosed());
    }

    /**
     * Opens the form for the logged-in admin: the username filled in, every password field empty.
     *
     * @param name the admin's current username
     */
    public void reset(String name) {
        username.setText(name);
        current.clear();
        newPassword.clear();
        repeat.clear();
        setRevealed(false);
        setBusy(false);
        showText(" ", Theme.text());
        current.requestFocusInWindow();
    }

    /**
     * @param busy {@code true} while the new password is being hashed
     */
    public void setBusy(boolean busy) {
        for (JComponent field : new JComponent[]{username, current, newPassword, repeat, showPasswordButton, save, back}) {
            field.setEnabled(!busy);
        }
        if (busy) {
            showText(Assets.Texts.get("admin.saving"), Theme.textMuted());
        }
    }

    /**
     * Shows the result of Save.
     *
     * @param problems problems from the model; empty means the profile was saved
     * @param name     the username now in use
     */
    public void showResult(List<Security.Problem> problems, String name) {
        if (problems.isEmpty()) {
            username.setText(name);
            showText(Assets.Texts.get("profile.saved"), Theme.success());
        } else {
            StringBuilder text = new StringBuilder();
            problems.forEach(p -> text.append("• ").append(Assets.Texts.get("account.problem." + p.name())).append('\n'));
            showText(text.toString().strip(), Theme.error());
        }
    }

    /**
     * Shows the passwords in plain text or hides them again.
     */
    private void setRevealed(boolean reveal) {
        revealed = reveal;
        for (Widgets.PasswordField field : Arrays.asList(current, newPassword, repeat)) {
            field.setRevealed(reveal);
        }
        showPasswordButton.setText(Assets.Texts.get(reveal ? "login.hide" : "login.show"));
    }

    /**
     * Shows one of the two profiles of the admin.
     *
     * @param onlineShown {@code true} for the online profile, {@code false} for the admin profile
     */
    private void showTab(boolean onlineShown) {
        (onlineShown ? onlineTab : adminTab).setSelected(true);
        ((java.awt.CardLayout) body.getLayout()).show(body, onlineShown ? ONLINE : ADMIN);
        revalidate();
        repaint();
    }

    /**
     * Opens the page on the online profile.
     */
    public void openOnline() {
        showTab(true);
    }

    /**
     * Fills the page of the online profile of the admin.
     *
     * @param profile the online profile the admin is logged in to, or {@code null} without one
     * @param busy    {@code true} while the Panther server is asked: the keys wait
     * @param problem what went wrong, shown in red, or {@code null}
     */
    public void showOnline(model.PlayerAccounts.Profile profile, boolean busy, String problem) {
        online.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(8, 0, 6, 0);
        if (profile != null) {
            JPanel who = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
            who.setOpaque(false);
            who.add(new PlayerParts.Avatar(new Color(profile.color()), 64, true));
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new javax.swing.BoxLayout(words, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel name = createLabel(profile.name(), Theme.text(), Theme.Fonts.comicFont(30f, profile.name()));
            javax.swing.JLabel facts = createLabel(Assets.Texts.get("profile.online.facts", profile.level(),
                    profile.coins(), profile.friends().size()), Theme.textMuted(), Theme.Fonts.baseFont(14, true));
            words.add(name);
            words.add(facts);
            who.add(words);
            online.add(who, c);
            c.gridy++;
        }
        online.add(new Decor.InfoBox(Assets.Texts.get(profile == null ? "profile.online.none" : "profile.online.has"),
                BLUE), c);
        // The same letters as the switch above, and a soft color of its own for every key.
        Color[][] looks = {{new Color(0xA7F3D0), new Color(0x6EE7B7)}, {new Color(0xBFDBFE), new Color(0x93C5FD)},
                {new Color(0xFDE68A), new Color(0xFCD34D)}};
        String[] texts = profile == null ? new String[]{"profile.online.create", "profile.online.login"}
                : new String[]{"profile.online.edit", "profile.online.page", "profile.online.other"};
        Runnable[] does = profile == null
                ? new Runnable[]{() -> heard.onlineCreateRequested(), () -> heard.onlineLoginRequested()}
                : new Runnable[]{() -> heard.onlineEditRequested(), () -> heard.onlinePageRequested(),
                        () -> heard.onlineLoginRequested()};
        JPanel keys = new JPanel(new java.awt.GridLayout(0, 1, 0, 10));
        keys.setOpaque(false);
        for (int i = 0; i < texts.length; i++) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.get(texts[i]), looks[i][0], looks[i][1]);
            key.setName(texts[i]);
            key.setSelected(true);
            key.setEnabled(!busy);
            Runnable action = does[i];
            key.addActionListener(e -> {
                // The key stays filled: it is a key to press, not a choice.
                key.setSelected(true);
                action.run();
            });
            JPanel one = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            one.setOpaque(false);
            one.add(key);
            keys.add(one);
        }
        c.gridy++;
        c.insets = new Insets(10, 40, 10, 40);
        online.add(keys, c);
        c.gridy++;
        c.insets = new Insets(4, 0, 8, 0);
        if (problem != null) {
            Widgets.Paragraph wrong = new Widgets.Paragraph(problem, Theme.Fonts.baseFont(14, true), Theme.error(), 440);
            wrong.setName("profileOnlineProblem");
            online.add(wrong, c);
        } else {
            online.add(new Widgets.Paragraph(Assets.Texts.get(busy ? "profile.online.wait"
                    : profile == null ? "profile.online.noneNote" : "profile.online.hasNote"),
                    Theme.Fonts.baseFont(13, true), Theme.textMuted(), 440), c);
        }
        // What the page holds stands at the top of its room.
        c.gridy++;
        c.weighty = 1;
        online.add(javax.swing.Box.createGlue(), c);
        Assets.Texts.applyOrientation(online);
        online.revalidate();
        online.repaint();
    }

    /**
     * Adds a caption and its field to the card. A text field sits on a raised key in light blue for the username, or
     * in light pink for the passwords.
     */
    private static void addField(JPanel card, GridBagConstraints c, String caption, Color color, JComponent field,
                                 int gap) {
        c.insets = new Insets(gap, 0, 2, 0);
        c.gridy++;
        card.add(Decor.fieldLabel(createLabel(caption, Theme.text(), Theme.Fonts.BOLD)), c);
        c.insets = new Insets(2, 0, 2, 0);
        c.gridy++;
        Color key = color == PINK ? Theme.Brand.LIGHT_PINK : new Color(0x60A5FA);
        card.add(field instanceof javax.swing.text.JTextComponent ? Keys.raised(field, key) : field, c);
    }

    /**
     * Shows a status line in the given color.
     */
    private void showText(String text, Color color) {
        message.setForeground(color);
        message.setText(text);
    }

    /**
     * A label in the given color and font.
     */
    private static JLabel createLabel(String value, Color color, Font font) {
        JLabel label = new JLabel(value);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }
}
