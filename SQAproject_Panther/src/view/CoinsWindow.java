package view;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Locale;
import java.util.OptionalInt;

/**
 * The window in which the admin of the game sets the panther coins of the admin's own profile, to try out the
 * Panther Shop: the Panther coin and the number of coins between a minus and a plus key, the step the keys take,
 * a field for an exact number with Set, and Save. The window only returns the number; the controller sends it to
 * the Panther server, which keeps the coins.
 */
public final class CoinsWindow {

    /** The most coins a profile can be given here. */
    public static final int MOST = 999_999;
    private static final int[] STEPS = {10, 100, 1000};

    /** The silver of the Panther coin: of the ribbon, of the step keys, of the line and of the field. */
    private static final Color SILVER = new Color(0x64748B);
    private static final Color SILVER_RIBBON = new Color(0x8D95A8);
    private static final Color MID_SILVER = new Color(0x9AA1B2);
    private static final Color LIGHT_SILVER = new Color(0xDDE1EA);

    private CoinsWindow() {
    }

    /**
     * Reads a typed number of coins: digits, with or without the commas or dots that group thousands. More than a
     * profile can be given counts as the most it can be given.
     *
     * @param text what was typed
     * @return the number of coins, or empty when the text is no number
     */
    static OptionalInt typedNumber(String text) {
        String digits = text == null ? "" : text.strip().replaceAll("[,.\\s\u00A0]", "");
        if (digits.isEmpty() || digits.length() > 12 || !digits.chars().allMatch(ch -> ch >= '0' && ch <= '9')) {
            return OptionalInt.empty();
        }
        return OptionalInt.of((int) Math.min(MOST, Long.parseLong(digits)));
    }

    /**
     * Shows the window and waits until it is closed.
     *
     * @param parent a component of the screen the window stands over
     * @param name   the name of the profile
     * @param coins  the coins the profile has now
     * @return the new number of coins after Save, or empty after Close
     */
    public static OptionalInt ask(Component parent, String name, int coins) {
        String title = Assets.Texts.get("coins.title");
        JDialog dialog = SaveWindows.dialog(parent, title);
        float s = SaveWindows.scale(parent);
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(Math.round(22 * s),
                Math.round(40 * s), Math.round(26 * s), Math.round(40 * s)));
        int[] now = {Math.max(0, Math.min(MOST, coins))};
        int[] step = {STEPS[1]};
        boolean[] saved = {false};
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.fill = GridBagConstraints.NONE;
        // Silver, as the Panther coin itself.
        card.add(SaveWindows.ribbon(title, SILVER_RIBBON, LIGHT_SILVER, s), c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridy++;
        c.insets = new Insets(18, 0, 6, 0);
        JLabel line = new JLabel(Assets.Texts.get("coins.line", name), SwingConstants.CENTER);
        line.setFont(Theme.Fonts.BASE);
        line.setForeground(Keys.text());
        card.add(line, c);
        // The number between minus and plus.
        JLabel number = PlayerParts.comic(" ", 48f, Keys.dark() ? new Color(0xE6E9F2) : new Color(0x475569));
        number.setHorizontalAlignment(SwingConstants.CENTER);
        // The Panther coin stands before the number.
        number.setIcon(Theme.iconOf("panther_coin", 46));
        number.setIconTextGap(12);
        Widgets.Button minus = PlayerParts.key("\u2212", new Color(0xE83E8C), new Color(0xFF8FC8), 26f);
        Widgets.Button plus = PlayerParts.key("+", new Color(0x16A34A), new Color(0x34D399), 26f);
        minus.setName("coinsMinus");
        plus.setName("coinsPlus");
        minus.getAccessibleContext().setAccessibleName(Assets.Texts.get("coins.less"));
        plus.getAccessibleContext().setAccessibleName(Assets.Texts.get("coins.more"));
        Runnable show = () -> {
            number.setText(String.format(Locale.ROOT, "%,d", now[0]));
            minus.setEnabled(now[0] > 0);
            plus.setEnabled(now[0] < MOST);
        };
        minus.addActionListener(e -> {
            now[0] = Math.max(0, now[0] - step[0]);
            show.run();
        });
        plus.addActionListener(e -> {
            now[0] = Math.min(MOST, now[0] + step[0]);
            show.run();
        });
        // The row keeps its order in every language: less on the left, more on the right, as a number line.
        JPanel row = new JPanel(new GridBagLayout()) {
            @Override
            public void setComponentOrientation(java.awt.ComponentOrientation direction) {
                super.setComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
            }

            @Override
            public void applyComponentOrientation(java.awt.ComponentOrientation direction) {
                super.applyComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);
            }
        };
        row.setOpaque(false);
        GridBagConstraints r = new GridBagConstraints();
        r.gridy = 0;
        r.gridx = 0;
        row.add(minus, r);
        r.gridx = 1;
        // Minus and plus stand beside the number, the three in the middle of the card.
        r.insets = new Insets(0, 22, 0, 22);
        row.add(number, r);
        r.gridx = 2;
        r.insets = new Insets(0, 0, 0, 0);
        row.add(plus, r);
        c.gridy++;
        c.insets = new Insets(16, 0, 14, 0);
        card.add(row, c);
        // How much one press of minus or plus takes or gives.
        JPanel steps = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        steps.setOpaque(false);
        JLabel by = new JLabel(Assets.Texts.get("coins.step"));
        by.setFont(Theme.Fonts.SMALL);
        by.setForeground(Theme.textMuted());
        steps.add(by);
        ButtonGroup one = new ButtonGroup();
        for (int each : STEPS) {
            Keys.Chip chip = new Keys.Chip(String.format(Locale.ROOT, "%,d", each), LIGHT_SILVER, SILVER);
            chip.setSelected(each == step[0]);
            chip.addActionListener(e -> step[0] = each);
            one.add(chip);
            steps.add(chip);
        }
        c.gridy++;
        c.insets = new Insets(0, 0, 20, 0);
        card.add(steps, c);
        // A part of its own under a thin silver line: an exact number is typed, and Set (or Enter) puts it between
        // minus and plus. Save still decides whether the profile gets it.
        JPanel divider = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new GradientPaint(0, 0, Theme.alpha(MID_SILVER, 0f), getWidth() / 2f, 0, MID_SILVER, true));
                g2.fillRoundRect(0, 0, getWidth(), 3, 3, 3);
                g2.dispose();
            }
        };
        divider.setOpaque(false);
        divider.setPreferredSize(new Dimension(10, 3));
        c.gridy++;
        c.insets = new Insets(0, 30, 16, 30);
        card.add(divider, c);
        JLabel exactName = PlayerParts.comic(Assets.Texts.get("coins.exact").toUpperCase(Locale.ROOT), 17f,
                Keys.dark() ? new Color(0xC6CAD6) : SILVER);
        exactName.setHorizontalAlignment(SwingConstants.CENTER);
        c.gridy++;
        c.insets = new Insets(0, 0, 10, 0);
        card.add(exactName, c);
        Widgets.TextField typed = new Widgets.TextField(9, String.format(Locale.ROOT, "%,d", 2500));
        typed.setName("coinsTyped");
        typed.setFont(Theme.Fonts.baseFont(19, true));
        typed.getAccessibleContext().setAccessibleName(Assets.Texts.get("coins.exact"));
        Widgets.Button set = PlayerParts.key(Assets.Texts.get("coins.set"), new Color(0x0891B2), new Color(0x67E8F9), 18f);
        set.setName("coinsSet");
        Runnable take = () -> {
            OptionalInt wanted = typedNumber(typed.getText());
            typed.setInvalid(wanted.isEmpty());
            if (wanted.isPresent()) {
                now[0] = wanted.getAsInt();
                typed.setText("");
                show.run();
            }
        };
        set.addActionListener(e -> take.run());
        typed.addActionListener(e -> take.run());
        JPanel exact = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        exact.setOpaque(false);
        exact.add(Keys.raised(typed, MID_SILVER));
        exact.add(set);
        c.gridy++;
        c.insets = new Insets(0, 0, 26, 0);
        card.add(exact, c);
        Widgets.Button close = PlayerParts.key(Assets.Texts.get("common.close"), new Color(0x64748B),
                new Color(0x94A3B8), 15f);
        Widgets.Button save = PlayerParts.key(Assets.Texts.get("coins.save"), new Color(0x7C3AED),
                new Color(0xC4B5FD), 15f);
        save.setName("coinsSave");
        close.addActionListener(e -> dialog.dispose());
        save.addActionListener(e -> {
            saved[0] = true;
            dialog.dispose();
        });
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
        keys.setOpaque(false);
        keys.add(close);
        keys.add(save);
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(keys, c);
        card.setBorder(BorderFactory.createEmptyBorder());
        show.run();
        SaveWindows.show(dialog, parent, card, save, () -> { }, title);
        return saved[0] ? OptionalInt.of(now[0]) : OptionalInt.empty();
    }
}
