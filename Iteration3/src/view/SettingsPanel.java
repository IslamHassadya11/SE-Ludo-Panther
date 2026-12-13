package view;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Settings screen (FR-01), opened with the gear in the top corner of every screen. The settings are in three comic
 * boxes, each with a colored heading, every setting in the middle of its box and a short note under it:
 * <ul>
 *     <li><b>Look</b>: <b>Appearance</b> dark or light (TD-11); <b>Language</b> English, Hebrew, Arabic or Russian, in
 *         a drop-down (FR-06); the <b>Animated background</b> of the screens;</li>
 *     <li><b>Game</b>: <b>Comic effects</b> on the board, on or off; the <b>Turn timer</b>, on or off (FR-30): when it
 *         is on and a player does nothing for a minute, the computer plays for them until they take back control
 *         (TD-15); <b>Game rules</b>, which opens the Rules window (FR-07);</li>
 *     <li><b>Sound</b>: <b>Sound effects</b> and <b>music</b>, on or off; the music starts or stops at once.</li>
 * </ul>
 * Back is in the top corner where reading starts, like on every other screen. Every choice is remembered between runs
 * by the controller.
 */
public final class SettingsPanel extends Widgets.Background {

    /**
     * Receives every change made on the Settings screen.
     */
    public interface Listener {

        /**
         * @param mode the chosen appearance
         */
        void modeChanged(Theme.Mode mode);

        /**
         * @param language the chosen language
         */
        void languageChanged(Assets.Texts.Language language);

        /**
         * @param on {@code true} if the turn timer is switched on
         */
        void timerChanged(boolean on);

        /**
         * @param on {@code true} if the sound effects are switched on
         */
        void soundChanged(boolean on);

        /**
         * @param on {@code true} if the music is switched on
         */
        void musicChanged(boolean on);

        /**
         * @param backdrop the chosen animated background
         */
        void backdropChanged(Theme.Backdrop backdrop);

        /**
         * @param on {@code true} if the comic effects are switched on
         */
        void effectsChanged(boolean on);

        /**
         * Open Rules was pressed.
         */
        void rulesChosen();

        /**
         * Back was pressed.
         */
        void settingsClosed();
    }

    /** The chip color of the Sound box. */
    private static final Color SOUND_PINK = Theme.Brand.DEEP_PINK;
    /** The chips of each box: a bright face when chosen, on a side in a deeper shade (Look cyan, Game gold, Sound pink). */
    private static final Color LOOK_FACE = Theme.Brand.CYAN;
    private static final Color LOOK_SIDE = new Color(0x1597C9);
    private static final Color GAME_FACE = Theme.Brand.GOLD;
    private static final Color GAME_SIDE = new Color(0xE09200);
    private static final Color SOUND_FACE = Theme.Brand.LIGHT_PINK;
    private final Keys.Chip dark = new Keys.Chip(Assets.Texts.get("settings.dark"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip light = new Keys.Chip(Assets.Texts.get("settings.light"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip effectsOn = new Keys.Chip(Assets.Texts.get("settings.on"), GAME_FACE, GAME_SIDE);
    private final Keys.Chip effectsOff = new Keys.Chip(Assets.Texts.get("settings.off"), GAME_FACE, GAME_SIDE);
    private final Keys.Chip timerOn = new Keys.Chip(Assets.Texts.get("settings.on"), GAME_FACE, GAME_SIDE);
    private final Keys.Chip timerOff = new Keys.Chip(Assets.Texts.get("settings.off"), GAME_FACE, GAME_SIDE);
    private final Keys.Chip soundOn = new Keys.Chip(Assets.Texts.get("settings.on"), SOUND_FACE, SOUND_PINK);
    private final Keys.Chip soundOff = new Keys.Chip(Assets.Texts.get("settings.off"), SOUND_FACE, SOUND_PINK);
    private final Keys.Chip musicOn = new Keys.Chip(Assets.Texts.get("settings.on"), SOUND_FACE, SOUND_PINK);
    private final Keys.Chip musicOff = new Keys.Chip(Assets.Texts.get("settings.off"), SOUND_FACE, SOUND_PINK);
    /** Open Rules is in the Game box, so its frame is gold like the other choices there. */
    private final Widgets.Button rules = new Widgets.Button(Assets.Texts.get("settings.openRules"), Theme.pantherGold(), false);
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    /** Below this window width the settings are shown in one column. */
    private static final int NARROW_WINDOW = 1250;

    private Consumer<Theme.Mode> onModeChange = m -> { };
    private Consumer<Assets.Texts.Language> onLanguageChange = l -> { };
    private Consumer<Boolean> onTimerChange = b -> { };
    private Consumer<Boolean> onSoundChange = b -> { };
    private Consumer<Boolean> onMusicChange = b -> { };
    private Consumer<Theme.Backdrop> onBackdropChange = b -> { };
    private Consumer<Boolean> onEffectsChange = b -> { };

    /**
     * Builds the screen; the current appearance, language and timer setting are preselected.
     *
     * @param timerEnabled {@code true} if the turn timer is on
     * @param effects      {@code true} if comic effects are on
     */
    public SettingsPanel(boolean timerEnabled, boolean effects) {
        super(new GridBagLayout());
        Widgets.Card card = new Widgets.Card(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.CENTER;
        c.insets = new Insets(2, 0, 14, 0);
        card.add(new Widgets.Title(Assets.Texts.get("settings.title"), 34), c);

        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(columns(lookGroup(), gameGroup(timerEnabled, effects), soundGroup()), c);
        JLabel about = createLabel(Assets.Texts.get("settings.aboutText"), Theme.textMuted(), Theme.Fonts.BASE);
        about.setHorizontalAlignment(SwingConstants.CENTER);
        c.gridy++;
        c.insets = new Insets(14, 0, 0, 0);
        card.add(about, c);
        Widgets.PageLayout.centerWithBack(this, back, card);
    }

    /**
     * @return the LOOK box: appearance, language and the animated background
     */
    private Group lookGroup() {
        Group look = new Group(Assets.Texts.get("settings.groupLook"), Theme.Brand.CYAN, Theme.Brand.BLUE);
        ButtonGroup modes = new ButtonGroup();
        modes.add(dark);
        modes.add(light);
        (Theme.mode() == Theme.Mode.DARK ? dark : light).setSelected(true);
        dark.addActionListener(e -> onModeChange.accept(Theme.Mode.DARK));
        light.addActionListener(e -> onModeChange.accept(Theme.Mode.LIGHT));
        JPanel themes = row();
        themes.add(new JLabel(Theme.iconOf("theme_dark", 32)));
        themes.add(dark);
        themes.add(Box.createHorizontalStrut(6));
        themes.add(new JLabel(Theme.iconOf("theme_light", 32)));
        themes.add(light);
        look.item(Assets.Texts.get("settings.name.appearance"), null, themes, null);
        LanguageBox languages = new LanguageBox();
        languages.addActionListener(e -> {
            if (languages.getSelectedItem() instanceof Assets.Texts.Language chosen
                    && chosen != Assets.Texts.language()) {
                onLanguageChange.accept(chosen);
            }
        });
        look.item(Assets.Texts.get("settings.name.language"), null, centered(languages), null);
        ButtonGroup backdrops = new ButtonGroup();
        JPanel backdropRow = row();
        for (Theme.Backdrop choice : Theme.Backdrop.values()) {
            Keys.Chip chip = new Keys.Chip(Assets.Texts.get("settings.backdrop." + choice.name()), LOOK_FACE, LOOK_SIDE);
            chip.setSelected(choice == Theme.backdrop());
            chip.addActionListener(e -> onBackdropChange.accept(choice));
            backdrops.add(chip);
            backdropRow.add(chip);
        }
        look.item(Assets.Texts.get("settings.name.backdrop"), null, backdropRow, null);
        return look;
    }

    /**
     * @param timerEnabled {@code true} if the turn timer is on
     * @param effects      {@code true} if comic effects are on
     * @return the GAME box: comic effects, the turn timer and the rules
     */
    private Group gameGroup(boolean timerEnabled, boolean effects) {
        Group gameGroup = new Group(Assets.Texts.get("settings.groupGame"), Theme.Brand.GOLD, new Color(0xF59E0B));
        ButtonGroup effectsGroup = new ButtonGroup();
        effectsGroup.add(effectsOn);
        effectsGroup.add(effectsOff);
        (effects ? effectsOn : effectsOff).setSelected(true);
        effectsOn.addActionListener(e -> onEffectsChange.accept(true));
        effectsOff.addActionListener(e -> onEffectsChange.accept(false));
        gameGroup.item(Assets.Texts.get("settings.name.effects"), null, row(effectsOn, effectsOff),
                Assets.Texts.get("settings.effectsHint"));
        ButtonGroup timer = new ButtonGroup();
        timer.add(timerOn);
        timer.add(timerOff);
        (timerEnabled ? timerOn : timerOff).setSelected(true);
        timerOn.addActionListener(e -> onTimerChange.accept(true));
        timerOff.addActionListener(e -> onTimerChange.accept(false));
        gameGroup.item(Assets.Texts.get("settings.name.timer"), new ClockIcon(30), row(timerOn, timerOff),
                Assets.Texts.get("settings.timerHint"));
        // A raised orange key that presses the Rules button.
        Keys.Push rulesKey = new Keys.Push(Assets.Texts.get("settings.openRules").toUpperCase(Locale.ROOT),
                new Color(0xFF9F1C), Theme.Brand.GOLD, new Color(0xB45309), 19f);
        rulesKey.addActionListener(e -> rules.doClick());
        gameGroup.item(Assets.Texts.get("settings.name.rules"), null, row(rulesKey), Assets.Texts.get("settings.rulesHint"));
        return gameGroup;
    }

    /**
     * @return the SOUND box: sound effects and music; the music starts or stops at once
     */
    private Group soundGroup() {
        Group sound = new Group(Assets.Texts.get("settings.soundAndMusic"), Theme.Brand.LIGHT_PINK,
                Theme.Brand.DEEP_PINK);
        ButtonGroup sounds = new ButtonGroup();
        sounds.add(soundOn);
        sounds.add(soundOff);
        (Assets.Sound.isEffectsOn() ? soundOn : soundOff).setSelected(true);
        soundOn.addActionListener(e -> onSoundChange.accept(true));
        soundOff.addActionListener(e -> onSoundChange.accept(false));
        sound.item(Assets.Texts.get("settings.sound"), null, row(soundOn, soundOff),
                Assets.Texts.get("settings.soundNote"));
        ButtonGroup musicGroup = new ButtonGroup();
        musicGroup.add(musicOn);
        musicGroup.add(musicOff);
        (Assets.Sound.isMusicOn() ? musicOn : musicOff).setSelected(true);
        musicOn.addActionListener(e -> onMusicChange.accept(true));
        musicOff.addActionListener(e -> onMusicChange.accept(false));
        sound.item(Assets.Texts.get("settings.music"), null, row(musicOn, musicOff),
                Assets.Texts.get("settings.musicNote"));
        return sound;
    }

    /**
     * @param groups the boxes of the screen
     * @return the boxes side by side; in a narrow window they stand one under the other, so nothing is cut off
     */
    private JPanel columns(Group... groups) {
        JPanel columns = new JPanel(new GridLayout(1, 3, 22, 0));
        // In a narrow window the three boxes stand one under the other, so nothing is cut off.
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                Window window = SwingUtilities.getWindowAncestor(SettingsPanel.this);
                boolean narrow = window != null && window.getWidth() < NARROW_WINDOW;
                boolean stacked = columns.getLayout() instanceof BoxLayout;
                if (narrow != stacked) {
                    columns.setLayout(narrow ? new BoxLayout(columns, BoxLayout.Y_AXIS) : new GridLayout(1, 3, 22, 0));
                    revalidate();
                }
            }
        });
        columns.setOpaque(false);
        for (Group group : groups) {
            group.finish();
            columns.add(group);
        }
        return columns;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        setOnModeChange(listener::modeChanged);
        setOnLanguageChange(listener::languageChanged);
        setOnTimerChange(listener::timerChanged);
        setOnSoundChange(listener::soundChanged);
        setOnMusicChange(listener::musicChanged);
        setOnBackdropChange(listener::backdropChanged);
        setOnEffectsChange(listener::effectsChanged);
        setOnRules(listener::rulesChosen);
        setOnBack(listener::settingsClosed);
    }

    /**
     * @param handler called with the chosen appearance mode
     */
    private void setOnModeChange(Consumer<Theme.Mode> handler) {
        this.onModeChange = handler;
    }

    /**
     * @param handler called with the chosen language
     */
    private void setOnLanguageChange(Consumer<Assets.Texts.Language> handler) {
        this.onLanguageChange = handler;
    }

    /**
     * @param handler called with {@code true} when the turn timer is switched on, {@code false} when off
     */
    private void setOnTimerChange(Consumer<Boolean> handler) {
        this.onTimerChange = handler;
    }

    /**
     * @param handler called with {@code true} when sound effects are switched on, {@code false} when off
     */
    private void setOnSoundChange(Consumer<Boolean> handler) {
        this.onSoundChange = handler;
    }

    /**
     * @param handler called with {@code true} when the music is switched on, {@code false} when off
     */
    private void setOnMusicChange(Consumer<Boolean> handler) {
        this.onMusicChange = handler;
    }

    /**
     * @param handler called with the chosen animated background
     */
    private void setOnBackdropChange(Consumer<Theme.Backdrop> handler) {
        this.onBackdropChange = handler;
    }

    /**
     * @param handler called with {@code true} when comic effects are switched on, {@code false} when off
     */
    private void setOnEffectsChange(Consumer<Boolean> handler) {
        this.onEffectsChange = handler;
    }

    /**
     * @param handler called when "Open Rules" is pressed
     */
    private void setOnRules(Runnable handler) {
        rules.addActionListener(e -> handler.run());
    }

    /**
     * @param handler called when Back is pressed
     */
    private void setOnBack(Runnable handler) {
        back.addActionListener(e -> handler.run());
    }

    /**
     * A row of buttons or chips, side by side.
     */
    private static JPanel row(AbstractButton... buttons) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        panel.setOpaque(false);
        for (AbstractButton button : buttons) {
            panel.add(button);
        }
        return panel;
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

    /**
     * @param component a control
     * @return the control in the middle of its row
     */
    private static JPanel centered(JComponent component) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        panel.setOpaque(false);
        panel.add(component);
        return panel;
    }

    /**
     * One box of settings: a rounded card with a dark frame and a hard shadow, a heading band in two colors with the
     * name of the box in white comic letters, and the settings under it, each in the middle of the box, separated by
     * a short bar in the colors of the heading.
     */
    private static final class Group extends JPanel {

        /** Height of the heading band. */
        private static final int BAND = 46;
        /** How far the hard shadow falls. */
        private static final int SHADOW = 5;

        private final String title;
        private final Color from;
        private final Color to;
        private final GridBagConstraints c = new GridBagConstraints();
        private int items;

        /**
         * @param title the name of the box
         * @param from  the color of the heading band where reading starts
         * @param to    its color at the other end
         */
        Group(String title, Color from, Color to) {
            super(new GridBagLayout());
            this.title = title.toUpperCase(java.util.Locale.ROOT);
            this.from = from;
            this.to = to;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(BAND + 4, 10, 8 + SHADOW, 10 + SHADOW));
            c.gridx = 0;
            c.gridy = 0;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            getAccessibleContext().setAccessibleName(title);
        }

        /**
         * Adds a setting: its name (with an icon if given), its control and a note under it.
         *
         * @param name    the setting's name
         * @param icon    an icon before the name, or {@code null}
         * @param control the chips, drop-down or button
         * @param note    a short note, or {@code null}
         */
        void item(String name, Icon icon, JComponent control, String note) {
            JPanel item = new JPanel(new GridBagLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    if (getClientProperty("first") == null) {
                        // Between two settings: a short bar in the colors of the box's heading, in the middle.
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        double width = getWidth() * 0.44;
                        double x = (getWidth() - width) / 2;
                        java.awt.geom.RoundRectangle2D bar = new java.awt.geom.RoundRectangle2D.Double(x, 0.5, width,
                                5, 5, 5);
                        g2.setPaint(new GradientPaint((float) x, 0, from, (float) (x + width), 0, to));
                        g2.fill(bar);
                        g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.6));
                        g2.setStroke(new BasicStroke(1.2f));
                        g2.draw(bar);
                        g2.dispose();
                    }
                }
            };
            item.setOpaque(false);
            if (items == 0) {
                item.putClientProperty("first", true);
            }
            // Room above and below each setting, so the bar between two settings stands free of both.
            item.setBorder(BorderFactory.createEmptyBorder(items == 0 ? 12 : 20, 6, 18, 6));
            GridBagConstraints ic = new GridBagConstraints();
            ic.gridx = 0;
            ic.gridy = 0;
            ic.weightx = 1;
            ic.anchor = GridBagConstraints.CENTER;
            JLabel label = createLabel(name, Theme.text(), Theme.Fonts.baseFont(17, true));
            label.setIcon(icon);
            label.setIconTextGap(8);
            item.add(label, ic);
            ic.gridy++;
            ic.insets = new Insets(8, 0, 0, 0);
            item.add(control, ic);
            if (note != null) {
                ic.gridy++;
                ic.fill = GridBagConstraints.HORIZONTAL;
                ic.insets = new Insets(10, 2, 0, 2);
                item.add(new Note(note, to), ic);
            }
            add(item, c);
            c.gridy++;
            items++;
        }

        /** The width a box asks for when the window has room; in a narrow window it takes what it gets. */
        private static final int ROOMY_WIDTH = 340;

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(Math.max(ROOMY_WIDTH, size.width), size.height);
        }

        /**
         * Pushes the settings to the top of the box, so boxes with fewer settings have their space at the bottom.
         */
        void finish() {
            c.weighty = 1;
            add(Box.createVerticalGlue(), c);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - SHADOW - 2;
            int h = getHeight() - SHADOW - 2;
            java.awt.geom.RoundRectangle2D box = new java.awt.geom.RoundRectangle2D.Double(1, 1, w, h, 20, 20);
            g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.25));
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(1 + SHADOW, 1 + SHADOW, w, h, 20, 20));
            g2.setColor(Theme.mode() == Theme.Mode.LIGHT ? new Color(0xFBFAFF) : Theme.surfaceHighlight());
            g2.fill(box);
            Shape clip = g2.getClip();
            g2.clip(box);
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setPaint(new GradientPaint(1, 0, ltr ? from : to, 1 + w, 0, ltr ? to : from));
            g2.fillRect(1, 1, w, BAND);
            g2.setColor(Theme.Comic.inkColor());
            g2.fillRect(1, 1 + BAND, w, 3);
            g2.setClip(clip);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(box);
            Font font = Theme.Fonts.comicFont(28f, title);
            FontMetrics fm = g2.getFontMetrics(font);
            Theme.Comic.outlinedText(g2, title, font, 1 + w / 2.0, 1 + (BAND + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 3f);
            g2.dispose();
        }
    }

    /**
     * A short note under a setting: a soft box in the color of its group with a small round "i" where reading starts.
     */
    private static final class Note extends JPanel {

        private final Color color;

        /**
         * @param text  the note
         * @param color the color of the group
         */
        Note(String text, Color color) {
            super(new BorderLayout(8, 0));
            this.color = color;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10));
            JLabel mark = new JLabel("i", SwingConstants.CENTER) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(color);
                    g2.fillOval(1, 1, 17, 17);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(1.3f));
                    g2.drawOval(1, 1, 17, 17);
                    g2.dispose();
                    super.paintComponent(g);
                }
            };
            mark.setFont(Theme.Fonts.baseFont(12, true));
            mark.setForeground(Color.WHITE);
            mark.setPreferredSize(new Dimension(20, 20));
            mark.setVerticalAlignment(SwingConstants.CENTER);
            JPanel markBox = new JPanel(new BorderLayout());
            markBox.setOpaque(false);
            markBox.add(mark, BorderLayout.NORTH);
            add(markBox, BorderLayout.LINE_START);
            // The note wraps at the width of its box, so in a narrow window the setting above it is never squeezed.
            add(new Widgets.Paragraph(text, Theme.Fonts.baseFont(14, false), Theme.textMuted(), 270).setFlexible(true),
                    BorderLayout.CENTER);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.alpha(color, 0.12));
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 12, 12));
            g2.dispose();
        }
    }

    /**
     * A round clock in the style of the game's icons: a navy face with a rim from cyan to pink, an ink outline, white
     * and pink hands, a gold middle and a pink button on top.
     */
    private static final class ClockIcon implements Icon {

        private final int size;

        /**
         * @param size width and height in pixels
         */
        ClockIcon(int size) {
            this.size = size;
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.scale(size / 64.0, size / 64.0);
            Color ink = Theme.Brand.INK;
            g2.setColor(ink);
            g2.fillOval(5, 8, 54, 54);
            g2.setColor(new Color(0x1B1442));
            g2.fillOval(6, 6, 52, 52);
            g2.setPaint(new GradientPaint(6, 6, Theme.Brand.CYAN, 58, 58, Theme.Brand.PINK));
            g2.setStroke(new BasicStroke(6f));
            g2.drawOval(9, 9, 46, 46);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.drawOval(6, 6, 52, 52);
            g2.setColor(new Color(0x9FEFFF));
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(32, 15, 32, 19);
            g2.drawLine(49, 32, 45, 32);
            g2.drawLine(32, 49, 32, 45);
            g2.drawLine(15, 32, 19, 32);
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Color.WHITE);
            g2.drawLine(32, 32, 32, 20);
            g2.setColor(new Color(0xFF7AC0));
            g2.drawLine(32, 32, 41, 37);
            g2.setColor(Theme.Brand.GOLD);
            g2.fillOval(28, 28, 8, 8);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawOval(28, 28, 8, 8);
            g2.setColor(new Color(0xFF7AC0));
            g2.fillRoundRect(27, 0, 10, 6, 3, 3);
            g2.setColor(ink);
            g2.drawRoundRect(27, 0, 10, 6, 3, 3);
            g2.dispose();
        }
    }

    /**
     * The language drop-down: a round pill in the comic style of the other drop-downs, raised on a cyan side, with a
     * globe where reading starts, every language written in its own script in the middle, and a tinted arrow box at
     * the other end. The open list has roomy rows: a check mark at the language in use, and the row under the mouse in
     * bright cyan. The face is white with a dark outline, or dark with a bright cyan outline in the dark appearance.
     */
    private static final class LanguageBox extends JComboBox<Assets.Texts.Language> {

        /** Width of the arrow box. */
        private static final int ARROW = 40;
        /** Room for the globe where reading starts. */
        private static final int GLOBE = 38;
        /** Height of the cyan side under the pill, which makes it look raised. */
        private static final int DEPTH = 5;

        /** {@code true} in the dark appearance. */
        private final boolean dark = Theme.mode() == Theme.Mode.DARK;
        /** The raised side under the pill and the globe. */
        private final Color side = new Color(0x1597C9);
        /** The outline: dark ink, or bright cyan in the dark appearance. */
        private final Color frame = dark ? Theme.Brand.CYAN : Theme.Comic.inkColor();
        /** The color of the language names: dark ink on the white face, or light letters on the dark face. */
        private final Color ink = dark ? Theme.text() : new Color(0x1A1530);
        /** The face of the pill and the list: white, or dark in the dark appearance. */
        private final Color face = dark ? Theme.surfaceHighlight() : Color.WHITE;
        /** The arrow box and the row of the language in use: light cyan, or deep cyan in the dark appearance. */
        private final Color tint = dark ? new Color(0x0F4C5C) : new Color(0xE0F6FD);
        /** The row under the mouse. */
        private final Color hover = Theme.Brand.CYAN;

        /**
         * Creates the drop-down with the current language chosen.
         */
        LanguageBox() {
            super(Assets.Texts.Language.values());
            setSelectedItem(Assets.Texts.language());
            setFocusable(false);
            setFont(Theme.Fonts.baseFont(17, true));
            setPreferredSize(new Dimension(240, 42 + DEPTH));
            setBorder(BorderFactory.createEmptyBorder(0, GLOBE, DEPTH, 0));
            setOpaque(false);
            setRenderer(new DefaultListCellRenderer() {
                /** {@code true} while drawing the row of the language in use, which gets a check mark. */
                private boolean check;

                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                              boolean selected, boolean focus) {
                    String name = value instanceof Assets.Texts.Language l ? l.nativeName() : String.valueOf(value);
                    boolean current = index >= 0 && value == Assets.Texts.language();
                    super.getListCellRendererComponent(list, name, index, selected, false);
                    boolean ltr = list.getComponentOrientation().isLeftToRight();
                    setHorizontalAlignment(index < 0 ? CENTER : ltr ? LEFT : RIGHT);
                    setFont(Theme.Fonts.baseFont(index < 0 ? 17 : 16, true));
                    setForeground(index >= 0 && selected ? new Color(0x07051A) : ink);
                    setOpaque(index >= 0);
                    setBackground(selected ? hover : current ? tint : face);
                    // The rows of the open list keep room for the check mark where reading starts.
                    setBorder(index < 0 ? BorderFactory.createEmptyBorder()
                            : BorderFactory.createEmptyBorder(9, ltr ? 40 : 16, 9, ltr ? 16 : 40));
                    check = current;
                    return this;
                }

                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (check) {
                        // A check mark at the language in use.
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        double x = getComponentOrientation().isLeftToRight() ? 16 : getWidth() - 30;
                        double y = getHeight() / 2.0;
                        java.awt.geom.Path2D mark = new java.awt.geom.Path2D.Double();
                        mark.moveTo(x, y);
                        mark.lineTo(x + 5, y + 5);
                        mark.lineTo(x + 14, y - 5);
                        g2.setColor(getForeground());
                        g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g2.draw(mark);
                        g2.dispose();
                    }
                }
            });
            setUI(new Keys.DropDownLook(() -> Keys.arrowButton(ARROW, 40, (g2, arrow) -> Keys.paintLargeChevron(g2,
                    arrow.getWidth() / 2.0, arrow.getHeight() / 2.0, dark ? Color.WHITE : Theme.Comic.inkColor())),
                    frame));
            // The closed field shows the chosen language in the combo's own colors; they are set here, after the look
            // is set.
            setForeground(ink);
            setBackground(face);
        }

        /**
         * Keeps the room for the globe on the reading side, also in Hebrew and Arabic.
         */
        @Override
        public void setComponentOrientation(ComponentOrientation o) {
            super.setComponentOrientation(o);
            setBorder(o.isLeftToRight() ? BorderFactory.createEmptyBorder(0, GLOBE, DEPTH, 0)
                    : BorderFactory.createEmptyBorder(0, 0, DEPTH, GLOBE));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double w = getWidth() - 3;
            double h = getHeight() - DEPTH - 3;
            // The raised side under the pill, then the pill itself.
            java.awt.geom.RoundRectangle2D under = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5 + DEPTH, w, h, h, h);
            g2.setColor(side);
            g2.fill(under);
            g2.setColor(frame);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(under);
            java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
            g2.setColor(face);
            g2.fill(pill);
            Shape clip = g2.getClip();
            g2.clip(pill);
            boolean ltr = getComponentOrientation().isLeftToRight();
            // The tinted arrow box at the end where reading ends, wherever the arrow button really is.
            double arrowFrom = ltr ? getWidth() - ARROW : 0;
            double arrowTo = ltr ? getWidth() : ARROW;
            for (Component part : getComponents()) {
                if (part instanceof JButton arrow) {
                    arrowFrom = ltr ? arrow.getX() : 0;
                    arrowTo = ltr ? getWidth() : arrow.getX() + arrow.getWidth();
                }
            }
            g2.setColor(tint);
            g2.fill(new java.awt.geom.Rectangle2D.Double(arrowFrom, 0, arrowTo - arrowFrom, h + 2));
            g2.setColor(frame);
            g2.fill(new java.awt.geom.Rectangle2D.Double(ltr ? arrowFrom : arrowTo - 2, 0, 2, h + 2));
            g2.setClip(clip);
            g2.setColor(frame);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(pill);
            paintGlobe(g2, ltr ? 1.5 + GLOBE / 2.0 + 4 : 1.5 + w - GLOBE / 2.0 - 4, 1.5 + h / 2.0);
            g2.dispose();
            super.paintComponent(g);
        }

        /**
         * Draws a small globe: a circle with its equator, two lines of latitude and a meridian.
         *
         * @param g2 the graphics
         * @param cx the middle of the globe
         * @param cy the middle of the globe
         */
        private void paintGlobe(Graphics2D g2, double cx, double cy) {
            double r = 10;
            g2.setColor(dark ? Theme.Brand.CYAN : side);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(cx - r * 0.45, cy - r, r * 0.9, 2 * r));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r, cy, cx + r, cy));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r * 0.85, cy - r * 0.5, cx + r * 0.85, cy - r * 0.5));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r * 0.85, cy + r * 0.5, cx + r * 0.85, cy + r * 0.5));
        }
    }
}
