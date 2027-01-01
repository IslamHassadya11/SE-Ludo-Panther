package view;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List; // java.util.List, not java.awt.List
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The Settings screen (FR-01), opened with the gear in the top corner of every screen. The settings are in four comic
 * boxes, each with a colored heading, every setting in the middle of its box and a short note under it:
 * <ul>
 *     <li><b>Look</b>: <b>Appearance</b> dark or light (TD-11); the <b>Animated background</b> of the screens; the
 *         <b>Color-blind mode</b>, which adds symbols to the colors of the players and dots to the question squares;</li>
 *     <li><b>Game</b>: <b>Comic effects</b> on the board, on or off; the <b>Turn timer</b>, on or off (FR-30): when it
 *         is on and a player does nothing for a minute, the computer plays for them until they take back control
 *         (TD-15); <b>Game rules</b>, which opens the Rules window (FR-07);</li>
 *     <li><b>Sound</b>: <b>Sound effects</b> and <b>music</b>, on or off; the music starts or stops at once;</li>
 *     <li><b>Language &amp; Voice</b>, in green under Sound: <b>Language</b> English, Hebrew, Arabic, Russian or
 *         Spanish, in a drop-down (FR-06); <b>Read aloud</b>, which reads what the mouse points at and the game to
 *         players who cannot see it ({@link Speech}, {@link HoverReader}), and its speed.</li>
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
         * Report a bug was pressed.
         */
        default void bugReportChosen() {
        }

        /**
         * @param on {@code true} if the color-blind mode is switched on
         */
        default void colorHelpChanged(boolean on) {
        }

        /**
         * @param on {@code true} if reading aloud is switched on
         */
        default void readAloudChanged(boolean on) {
        }

        /**
         * @param speed how fast the game is read aloud from now on
         */
        default void effectsVolumeChanged(double volume) {
        }

        /**
         * A source of music was chosen in the Sound window.
         *
         * @param source the soundtrack, the themes, both or nothing
         */
        default void musicSourceChanged(Assets.Sound.Source source) {
        }

        /**
         * A song of the Sound window was chosen.
         *
         * @param index its place in the list
         */
        default void trackChosen(int index) {
        }

        /**
         * The song that plays was paused, or goes on.
         */
        default void musicPauseChosen() {
        }

        /**
         * Shuffle was switched.
         *
         * @param on {@code true} for a random order
         */
        default void shuffleChanged(boolean on) {
        }

        /**
         * Repeat was switched.
         *
         * @param on {@code true} to play a song again and again
         */
        default void repeatChanged(boolean on) {
        }

        /**
         * The music slider was moved; 0 switches the music off.
         *
         * @param volume 0 to 1
         */
        default void musicVolumeChanged(double volume) {
        }

        /**
         * Animation speed was moved.
         *
         * @param speed 0.5 slow to 1.5 fast
         */
        default void animationSpeedChanged(double speed) {
        }

        /**
         * Screen shake was switched on or off.
         *
         * @param on {@code true} to let the board shake a little
         */
        default void screenShakeChanged(boolean on) {
        }

        /**
         * The reading speed slider was moved.
         *
         * @param speed the reading speed
         */
        default void readSpeedChanged(double speed) {
        }

        /**
         * @param look the look of the board from now on
         */
        default void boardLookChanged(BoardPanel.BoardLook look) {
        }

        /**
         * @param style the look of the small map of the 3D view from now on
         */
        default void minimapChanged(BoardPanel.MinimapStyle style) {
        }

        /**
         * @param on {@code true} if the worlds are switched on from now on
         */
        default void worldsSwitched(boolean on) {
        }

        /**
         * @param world the world of the boards from now on
         */
        default void worldChosen(Worlds.World world) {
        }

        /**
         * @param weather the weather over the worlds from now on
         */
        default void weatherChanged(Worlds.Weather weather) {
        }

        /**
         * Back was pressed.
         */
        void settingsClosed();
    }

    /** The chip color of the Sound box. */
    private static final Color SOUND_PINK = Theme.Brand.DEEP_PINK;
    /**
     * The chips of each box: a bright face when chosen, on a side in a deeper shade (Look cyan, Game purple, Sound pink).
     * The Game box is purple (F17).
     */
    private static final Color LOOK_FACE = Theme.Brand.CYAN;
    private static final Color LOOK_SIDE = new Color(0x1597C9);
    private final Color gameFace = new Color(0xC4A8FF);
    private final Color gameSide = Theme.Brand.PURPLE;
    private static final Color SOUND_FACE = Theme.Brand.LIGHT_PINK;
    /** The green of the Language &amp; Voice box: the face of its chips and slider, and their deeper side. */
    private static final Color VOICE_FACE = new Color(0x34D399);
    private static final Color VOICE_SIDE = new Color(0x16A34A);
    private final Keys.Chip dark = new Keys.Chip(Assets.Texts.get("settings.dark"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip light = new Keys.Chip(Assets.Texts.get("settings.light"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip effectsOn = new Keys.Chip(Assets.Texts.get("settings.on"), gameFace, gameSide);
    private final Keys.Chip effectsOff = new Keys.Chip(Assets.Texts.get("settings.off"), gameFace, gameSide);
    private final Keys.Chip timerOn = new Keys.Chip(Assets.Texts.get("settings.on"), gameFace, gameSide);
    private final Keys.Chip timerOff = new Keys.Chip(Assets.Texts.get("settings.off"), gameFace, gameSide);
    private final Keys.Chip colorHelpOn = new Keys.Chip(Assets.Texts.get("settings.on"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip colorHelpOff = new Keys.Chip(Assets.Texts.get("settings.off"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip readOn = new Keys.Chip(Assets.Texts.get("settings.on"), VOICE_FACE, VOICE_SIDE);
    private final Keys.Chip readOff = new Keys.Chip(Assets.Texts.get("settings.off"), VOICE_FACE, VOICE_SIDE);
    /** How fast the game is read aloud; shown only while reading aloud is on. */
    private final SpeedSlider readSpeed = new SpeedSlider(VOICE_FACE, VOICE_SIDE);
    /** Receives the choices of the Sound window. */
    private Listener soundListener = new Listener() {
        @Override
        public void modeChanged(Theme.Mode mode) {
        }

        @Override
        public void languageChanged(Assets.Texts.Language language) {
        }

        @Override
        public void timerChanged(boolean on) {
        }

        @Override
        public void soundChanged(boolean on) {
        }

        @Override
        public void musicChanged(boolean on) {
        }

        @Override
        public void backdropChanged(Theme.Backdrop backdrop) {
        }

        @Override
        public void effectsChanged(boolean on) {
        }

        @Override
        public void rulesChosen() {
        }

        @Override
        public void settingsClosed() {
        }
    };
    /** How loud the sound effects and the music are, 0 to 100%. */
    private final SpeedSlider effectsVolume = SpeedSlider.percent(SOUND_FACE, SOUND_PINK, "settings.sound");
    private final SpeedSlider musicVolume = SpeedSlider.percent(SOUND_FACE, SOUND_PINK, "settings.music");
    /** How fast the panthers and the effects move: Slow, Normal, Fast. */
    private final SpeedSlider animationSpeed = SpeedSlider.motion(new Color(0xC4A8FF), Theme.Brand.PURPLE);
    private final Keys.Chip shakeOn = new Keys.Chip(Assets.Texts.get("settings.on"), gameFace, gameSide);
    private final Keys.Chip shakeOff = new Keys.Chip(Assets.Texts.get("settings.off"), gameFace, gameSide);
    /** {@code true} while the screen shows reading aloud as switched on. */
    private boolean readingAloud = Speech.isOn();
    /** How to add a voice, shown while this computer has none for the language of the screen. */
    private final Note voiceNote = new Note(Assets.Texts.get(voiceNoteKey(System.getProperty("os.name"))), SOUND_PINK);
    private JComponent readSpeedItem;
    /** The keys of the look of the board. */
    private final java.util.Map<BoardPanel.BoardLook, Keys.Chip> boardKeys =
            new java.util.EnumMap<>(BoardPanel.BoardLook.class);
    /** The keys of the look of the small map. */
    /** The switch of the worlds, the picker of the world and the keys of the weather. */
    private final Keys.Chip worldsOn = new Keys.Chip(Assets.Texts.get("settings.on"), LOOK_FACE, LOOK_SIDE);
    private final Keys.Chip worldsOff = new Keys.Chip(Assets.Texts.get("settings.off"), LOOK_FACE, LOOK_SIDE);
    /** The keys at the foot of the Look box that turn its pages: the look of the game, then the worlds. */
    private final PlayerParts.Pager lookPager = new PlayerParts.Pager();
    private final WorldPicker worldPicker = new WorldPicker(LOOK_FACE, LOOK_SIDE, Worlds.chosen());
    private final java.util.Map<Worlds.Weather, Keys.Chip> weatherKeys = new java.util.EnumMap<>(Worlds.Weather.class);
    private final java.util.Map<BoardPanel.MinimapStyle, Keys.Chip> minimapKeys =
            new java.util.EnumMap<>(BoardPanel.MinimapStyle.class);
    /** Open Rules is in the Game box, so its frame is gold like the other choices there. */
    private final Widgets.Button rules = new Widgets.Button(Assets.Texts.get("settings.openRules"), Theme.pantherGold(), false);
    /** Run when Report a bug is pressed; set with the listener. */
    private Runnable onBugReport = () -> { };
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
        groups = List.of(lookGroup(), gameGroup(timerEnabled, effects), soundGroup());
        voiceGroup = voiceGroup();
        arrange();
    }

    /** The list of the languages. */
    private JComponent languageBox;
    /** The list of the languages in its row, for the Language &amp; Voice box. */
    private JPanel languageRow;
    /** The LANGUAGE &amp; VOICE box, under the Sound box. */
    private Group voiceGroup;
    /** The three boxes of settings: LOOK, GAME and SOUND. */
    private final List<Group> groups;
    /**
     * The line about the game under the boxes: the game and the team on one ribbon, then every name on a sticker of
     * its own.
     *
     * @return the line
     */
    static JComponent aboutStrip() {
        String[] parts = Assets.Texts.get("settings.aboutText").split("\\|");
        JPanel strip = new JPanel(new Widgets.WrapLayout(FlowLayout.CENTER, 8, 1));
        strip.setOpaque(false);
        strip.getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.aboutText"));
        // The game and the team on one ribbon, as the ribbon of the main menu, and then our names.
        String team = parts.length > 2 ? parts[2].strip() : "";
        int colon = team.indexOf(':');
        String teamName = colon < 0 ? team : team.substring(0, colon).strip();
        String words = parts[0].strip() + (teamName.isEmpty() ? "" : " - " + teamName);
        Decor.Ribbon ribbon = new Decor.Ribbon(words.toUpperCase(Locale.ROOT), 15f);
        strip.add(ribbon);
        if (colon >= 0) {
            // Each name on a sticker of a color of the game, with the panther of that color and a star (Round 11):
            // Islam blue, Fahid green, Rami pink, Ghazal purple. Fahid's green is the green of Language & Voice.
            String[] colors = {"Blue", "Green", "Pink", "Purple"};
            String[] panthers = {"avatar_blue", "avatar_green", "avatar_pink", "avatar_purple"};
            String[] names = team.substring(colon + 1).split("[,\u060C]");
            for (int i = 0; i < names.length; i++) {
                String color = colors[i % colors.length];
                Color face = "Green".equals(color) ? VOICE_FACE : model.Player.Color.PRESETS.stream()
                        .filter(c -> c.name().equals(color)).findFirst().map(Theme::colorOf).orElse(Theme.Brand.PURPLE);
                strip.add(new NameSticker(names[i].strip(), face, panthers[i % panthers.length], i));
            }
        }
        return strip;
    }

    /**
     * A name of the team on a sticker under the boxes: the sticker in the color, a little turned, with an ink line and
     * a hard shadow; the panther of that color in a white circle at its start, the name in white comic letters and a
     * yellow star on its corner.
     */
    static final class NameSticker extends JComponent {

        private final String name;
        private final Color color;
        private final String panther;
        private final int index;
        private final float scale;

        /**
         * @param name    the name
         * @param color   the color of the sticker
         * @param panther the picture of the panther of that color
         * @param index   its place in the line: every other sticker is turned the other way
         */
        NameSticker(String name, Color color, String panther, int index) {
            this.name = name;
            this.color = color;
            this.panther = panther;
            this.index = index;
            this.scale = 1f;
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            // A plain drawn part has no name for screen readers until it is given one; read as a label.
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        private Font font() {
            return Theme.Fonts.comicFont(19f * scale, name);
        }

        @Override
        public Dimension getPreferredSize() {
            String text = name.toUpperCase(Locale.ROOT);
            return new Dimension(Math.round(getFontMetrics(font()).stringWidth(text) + 78 * scale), Math.round(44 * scale));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            String text = name.toUpperCase(Locale.ROOT);
            Font font = font();
            FontMetrics fm = g2.getFontMetrics(font);
            double sw = fm.stringWidth(text) + 58 * scale;
            double sh = 28 * scale;
            g2.translate(getWidth() / 2.0, getHeight() / 2.0 + 2 * scale);
            g2.rotate(index % 2 == 0 ? -0.05 : 0.05);
            Color ink = Theme.Comic.inkColor();
            java.awt.geom.RoundRectangle2D tag = new java.awt.geom.RoundRectangle2D.Double(-sw / 2, -sh / 2, sw, sh,
                    9 * scale, 9 * scale);
            g2.setColor(ink);
            g2.fill(java.awt.geom.AffineTransform.getTranslateInstance(3 * scale, 3 * scale).createTransformedShape(tag));
            g2.setPaint(new GradientPaint(0, (float) (-sh / 2), Theme.mix(color, Color.WHITE, 0.75), 0,
                    (float) (sh / 2), color));
            g2.fill(tag);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(tag);
            // The panther of that color in a white circle at the start of the sticker.
            double r = 15 * scale;
            double ax = -sw / 2 + 4 * scale;
            java.awt.geom.Ellipse2D ring = new java.awt.geom.Ellipse2D.Double(ax - 4 * scale, -r - 1, 2 * r + 2,
                    2 * r + 2);
            g2.setColor(Color.WHITE);
            g2.fill(ring);
            java.awt.image.BufferedImage picture = Assets.Images.get("images/panthers/" + panther + ".png");
            if (picture != null) {
                Graphics2D p = (Graphics2D) g2.create();
                p.clip(new java.awt.geom.Ellipse2D.Double(ax - 3 * scale, -r, 2 * r, 2 * r));
                p.drawImage(picture, (int) Math.round(ax - 3 * scale), (int) Math.round(-r), (int) Math.round(2 * r),
                        (int) Math.round(2 * r), null);
                p.dispose();
            }
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(ring);
            Theme.Comic.outlinedText(g2, text, font, ax + 2 * r + 4 * scale + fm.stringWidth(text) / 2.0,
                    (fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE, 2.6f * scale);
            paintStar(g2, sw / 2 - 4 * scale, -sh / 2 + 2 * scale, 8 * scale);
            g2.dispose();
        }

        /**
         * A small yellow star with an ink line.
         */
        private static void paintStar(Graphics2D g2, double cx, double cy, double r) {
            java.awt.geom.Path2D star = new java.awt.geom.Path2D.Double();
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                double rr = i % 2 == 0 ? r : r * 0.45;
                if (i == 0) {
                    star.moveTo(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr);
                } else {
                    star.lineTo(cx + Math.cos(a) * rr, cy + Math.sin(a) * rr);
                }
            }
            star.closePath();
            g2.setColor(new Color(0xFFD23F));
            g2.fill(star);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.3f));
            g2.draw(star);
        }
    }

    /**
     * A word on a soft pill with a thin ink line, for the line about the game.
     */
    private static final class AboutPill extends JLabel {

        private final Color face;

        AboutPill(String text, Color face, boolean small) {
            super(Assets.Texts.directional(text));
            this.face = face;
            setFont(Theme.Fonts.baseFont(small ? 12 : 14, true));
            setForeground(Theme.Brand.INK);
            setBorder(BorderFactory.createEmptyBorder(3, 11, 3, 11));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1, 1, getWidth() - 2,
                    getHeight() - 2, getHeight() - 2, getHeight() - 2);
            g2.setColor(face);
            g2.fill(pill);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(pill);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * Arranges the screen: the card with the title and the three boxes side by side.
     */
    private void arrange() {
        removeAll();
        // The list keeps its own size; it is never made smaller than that.
        languageBox.setMinimumSize(languageBox.getPreferredSize());
        for (int i = 0; i < groups.size(); i++) {
            groups.get(i).arrangeSettings();
        }
        voiceGroup.arrangeSettings();
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.CENTER;
        setBorder(null);
        // The card with the pink-purple-cyan stripe along its top (F17).
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false,
                    new Insets(8, 24, 8, 24));
        c.insets = new Insets(0, 0, 0, 0);
        // The title in white letters on its ribbon, as the other titles of the screens.
        card.add(new Decor.RibbonTitle(Assets.Texts.get("settings.title"), 30f, null), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(columns(groups.toArray(new Group[0])), c);
        c.gridy++;
        c.insets = new Insets(4, 0, 0, 0);
        card.add(aboutStrip(), c);
        // BACK in the corner, as on the other screens; the card under it, never over it.
        GridBagConstraints b = new GridBagConstraints();
        b.gridx = 0;
        b.gridy = 0;
        b.weightx = 1;
        b.anchor = GridBagConstraints.LINE_START;
        b.insets = new Insets(26, 26, 0, 26);
        add(back, b);
        b.gridy = 1;
        b.weighty = 1;
        b.anchor = GridBagConstraints.CENTER;
        b.insets = new Insets(4, 0, 6, 0);
        add(card, b);
        Assets.Texts.applyOrientation(this);
        revalidate();
        repaint();
    }

    /**
     * @return the LOOK box: appearance, the animated background, the color-blind mode and the board
     */
    private Group lookGroup() {
        Group look = new Group(Assets.Texts.get("settings.groupLook"), Theme.Brand.CYAN, Theme.Brand.BLUE);
        // The settings of the look fill the whole card: each takes an equal share of its height.
        look.spread = true;
        look.evenGaps = true;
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
        languageBox = languages;
        languages.addActionListener(e -> {
            if (languages.getSelectedItem() instanceof Assets.Texts.Language chosen
                    && chosen != Assets.Texts.language()) {
                onLanguageChange.accept(chosen);
            }
        });
        languageRow = centered(languages);
        languageRow.putClientProperty("under", Boolean.TRUE);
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
        ButtonGroup colorHelp = new ButtonGroup();
        colorHelp.add(colorHelpOn);
        colorHelp.add(colorHelpOff);
        (Theme.colorHelp() ? colorHelpOn : colorHelpOff).setSelected(true);
        look.item(Assets.Texts.get("settings.name.colorHelp"), null, row(colorHelpOn, colorHelpOff),
                Assets.Texts.get("settings.colorHelpNote"));
        // The board itself, light or black: how the board looks, so in this box.
        ButtonGroup boardLooks = new ButtonGroup();
        JPanel boardRow = row();
        for (BoardPanel.BoardLook each : BoardPanel.BoardLook.values()) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.get("settings.board." + each.name()), LOOK_FACE, LOOK_SIDE);
            key.getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.name.board") + ": " + key.getText());
            key.setSelected(each == BoardPanel.boardLook());
            boardLooks.add(key);
            boardRow.add(key);
            boardKeys.put(each, key);
        }
        // The board has no setting of its own: it follows the appearance, light in the light one and dark in the dark one.
        // The small map of the 3D view, flat or round: how the board is shown, so in this box too.
        ButtonGroup maps = new ButtonGroup();
        JPanel mapRow = row();
        for (BoardPanel.MinimapStyle each : BoardPanel.MinimapStyle.values()) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.get("settings.minimap." + each.name()), LOOK_FACE, LOOK_SIDE);
            key.getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.name.minimap") + ": " + key.getText());
            key.setSelected(each == BoardPanel.minimap());
            maps.add(key);
            mapRow.add(key);
            minimapKeys.put(each, key);
        }
        look.item(Assets.Texts.get("settings.name.minimap"), null, mapRow, null);
        // The worlds have the second page of the box, turned to with the page keys at its foot: the switch, the
        // picker of the world with two worlds on a page, and the weather over the world. While the switch is off
        // the picker and the weather cannot be pressed.
        look.newPage();
        ButtonGroup worldsSwitch = new ButtonGroup();
        worldsSwitch.add(worldsOn);
        worldsSwitch.add(worldsOff);
        worldsOn.setName("worldsOn");
        worldsOff.setName("worldsOff");
        nameChips("settings.name.worlds", worldsOn, worldsOff);
        (Worlds.isOn() ? worldsOn : worldsOff).setSelected(true);
        // The worlds have no switch: they can be chosen at any time.
        look.item(Assets.Texts.get("settings.name.world"), null, worldPicker, null);
        ButtonGroup weathers = new ButtonGroup();
        JPanel weatherRow = new JPanel(new GridLayout(2, 2, 8, 6));
        weatherRow.setOpaque(false);
        for (Worlds.Weather each : Worlds.Weather.values()) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.get("settings.weather." + each.name()), LOOK_FACE, LOOK_SIDE,
                    false);
            key.setName("weather" + each.name());
            key.getAccessibleContext().setAccessibleName(Assets.Texts.get("settings.name.weather") + ": " + key.getText());
            key.setSelected(each == Worlds.chosenWeather());
            weathers.add(key);
            weatherRow.add(key);
            weatherKeys.put(each, key);
        }
        weatherRow.setMinimumSize(weatherRow.getPreferredSize());
        look.item(Assets.Texts.get("settings.name.weather"), null, weatherRow, null);
        lookPager.setName("lookPager");
        // The keys that turn the pages in the blue of the Look box.
        lookPager.tint(new Color(0x38BDF8), new Color(0x38BDF8), Keys.dark() ? Color.WHITE : Theme.Brand.INK);
        lookPager.setPages(look.pages());
        lookPager.setOnTurn(() -> look.showPage(lookPager.page()));
        if (look.pages() > 1) {
            look.foot(lookPager);
        }
        look.showPage(0);
        showWorldsOn(true);
        showFittingWeather();
        return look;
    }

    /**
     * @param timerEnabled {@code true} if the turn timer is on
     * @param effects      {@code true} if comic effects are on
     * @return the GAME box: comic effects, the turn timer and the rules
     */
    private Group gameGroup(boolean timerEnabled, boolean effects) {
        Group gameGroup = new Group(Assets.Texts.get("settings.groupGame"), new Color(0xA78BFA), new Color(0x7C3AED));
        ButtonGroup effectsGroup = new ButtonGroup();
        effectsGroup.add(effectsOn);
        effectsGroup.add(effectsOff);
        (effects ? effectsOn : effectsOff).setSelected(true);
        effectsOn.addActionListener(e -> onEffectsChange.accept(true));
        effectsOff.addActionListener(e -> onEffectsChange.accept(false));
        gameGroup.item(Assets.Texts.get("settings.name.effects"), null, row(effectsOn, effectsOff),
                Assets.Texts.get("settings.effectsHint"));
        // F17: how fast things move (Off, Slow, Normal, Fast) and whether the board may shake, under Comic effects.
        animationSpeed.show(Theme.Motion.speed());
        gameGroup.item(Assets.Texts.get("settings.name.animationSpeed"), null, animationSpeed, null);
        ButtonGroup shakeGroup = new ButtonGroup();
        shakeGroup.add(shakeOn);
        shakeGroup.add(shakeOff);
        (Theme.Motion.shake() ? shakeOn : shakeOff).setSelected(true);
        gameGroup.item(Assets.Texts.get("settings.name.screenShake"), null, row(shakeOn, shakeOff), null);
        nameChips("settings.name.screenShake", shakeOn, shakeOff);
        ButtonGroup timer = new ButtonGroup();
        timer.add(timerOn);
        timer.add(timerOff);
        (timerEnabled ? timerOn : timerOff).setSelected(true);
        timerOn.addActionListener(e -> onTimerChange.accept(true));
        timerOff.addActionListener(e -> onTimerChange.accept(false));
        gameGroup.item(Assets.Texts.get("settings.name.timer"), new ClockIcon(30), row(timerOn, timerOff),
                Assets.Texts.get("settings.timerHint"));
        // A raised purple key that presses the Rules button, like its box.
        Keys.Push rulesKey = new Keys.Push(Assets.Texts.get("settings.openRules").toUpperCase(Locale.ROOT),
                Theme.Brand.PURPLE, new Color(0xC4A8FF), new Color(0x5B21B6), 19f);
        rulesKey.addActionListener(e -> rules.doClick());
        // Report a bug stands beside it, in the blue of its card, so it is in reach from every screen.
        Keys.Push bugKey = new Keys.Push(Assets.Texts.get("settings.reportBug").toUpperCase(Locale.ROOT),
                Theme.Brand.PURPLE, new Color(0xC4A8FF), new Color(0x5B21B6), 19f);
        bugKey.glitter(2);
        bugKey.setName("settingsReportBug");
        bugKey.addActionListener(e -> onBugReport.run());
        gameGroup.item(Assets.Texts.get("settings.name.rules"), null, twoWide(rulesKey, bugKey),
                Assets.Texts.get("settings.rulesHint"));
        return gameGroup;
    }

    /**
     * @return the SOUND box: sound effects and music; the music starts or stops at once
     */
    private Group soundGroup() {
        Group sound = new Group(Assets.Texts.get("settings.soundAndMusic"), Theme.Brand.LIGHT_PINK,
                Theme.Brand.DEEP_PINK);
        sound.spread = true;
        // Sound effects and music as sliders; all the way down is off.
        effectsVolume.show(Assets.Sound.isEffectsOn() ? Assets.Sound.effectsVolume() : 0);
        sound.item(Assets.Texts.get("settings.sound"), null, effectsVolume, Assets.Texts.get("settings.soundNote"));
        musicVolume.show(Assets.Sound.isMusicOn() ? Assets.Sound.musicVolume() : 0);
        // The Songs key opens the song list (F18).
        Keys.Chip songs = new Keys.Chip("\u266B " + Assets.Texts.get("settings.chooseSongs") + " \u203A", SOUND_FACE,
                SOUND_PINK);
        songs.setName("chooseSongs");
        songs.setModel(new DefaultButtonModel());
        songs.addActionListener(e -> {
            SongList.show(this, soundListener);
            // The Sound window has its own Music and Sound effects sliders, so the sliders here show what was chosen there.
            musicVolume.show(Assets.Sound.isMusicOn() ? Assets.Sound.musicVolume() : 0);
            effectsVolume.show(Assets.Sound.isEffectsOn() ? Assets.Sound.effectsVolume() : 0);
        });
        JComponent musicItem = sound.item(Assets.Texts.get("settings.music"), null, musicVolume, musicNote());
        // Choose songs under the note of the music (F17).
        GridBagConstraints songsPlace = new GridBagConstraints();
        songsPlace.gridx = 0;
        songsPlace.gridy = 3;
        // Some room between the note of the music and Choose songs.
        songsPlace.insets = new Insets(22, 0, 0, 0);
        musicItem.add(row(songs), songsPlace);
        nameChips("settings.name.effects", effectsOn, effectsOff);
        nameChips("settings.name.timer", timerOn, timerOff);
        nameChips("settings.name.colorHelp", colorHelpOn, colorHelpOff);
        return sound;
    }

    /**
     * @return the LANGUAGE &amp; VOICE box, in green: the language, Read aloud and its speed
     */
    private Group voiceGroup() {
        Group voice = new Group(Assets.Texts.get("settings.groupLanguage"), VOICE_FACE, new Color(0x0F9488));
        voice.spread = true;
        voice.item(Assets.Texts.get("settings.name.language"), null, languageRow, null);
        ButtonGroup reading = new ButtonGroup();
        reading.add(readOn);
        reading.add(readOff);
        (Speech.isOn() ? readOn : readOff).setSelected(true);
        JComponent readItem = voice.item(Assets.Texts.get("settings.name.readAloud"), null, row(readOn, readOff), null);
        // Under it, only while this computer has no voice for the language of the screen: how to add one.
        GridBagConstraints under = new GridBagConstraints();
        under.gridx = 0;
        under.gridy = 3;
        under.weightx = 1;
        under.fill = GridBagConstraints.HORIZONTAL;
        under.insets = new Insets(8, 2, 0, 2);
        readItem.add(voiceNote, under);
        Speech.whenVoicesKnown(this::showVoiceNote);
        showVoiceNote();
        readSpeed.show(Speech.rate());
        readSpeedItem = voice.item(Assets.Texts.get("settings.name.readSpeed"), null, readSpeed, null);
        readSpeedItem.setVisible(Speech.isOn());
        // Every On and Off says what it switches when it is read aloud or used with a screen reader.
        nameChips("settings.name.readAloud", readOn, readOff);
        return voice;
    }

    /**
     * @return what the note under Music says: where the music comes from, and how many songs (F17)
     */
    private static String musicNote() {
        Assets.Sound.Source source = Assets.Sound.source();
        int songs = (int) Assets.Sound.tracks().stream().filter(t -> t.song() != null).count();
        return switch (source) {
            case SOUNDTRACK -> Assets.Texts.get("settings.musicNote.soundtrack", songs);
            case BOTH -> Assets.Texts.get("settings.musicNote.both", songs);
            case OFF -> Assets.Texts.get("settings.source.OFF");
            default -> Assets.Texts.get("settings.musicNote");
        };
    }

    /**
     * @param groups the boxes of the screen
     * @return the boxes side by side; in a narrow window they stand one under the other, so nothing is cut off
     */
    private JPanel columns(Group... groups) {
        // Three columns side by side: Look, Game, and Sound with Language & Voice under it. They never stand one under
        // the other on a computer: in a small window the whole screen is drawn smaller, so nothing scrolls.
        JPanel columns = new JPanel(new GridLayout(1, 3, 22, 0));
        columns.setOpaque(false);
        for (Group group : groups) {
            group.finish();
            if (group == groups[groups.length - 1]) {
                // Language & Voice under Sound, in the last column.
                JPanel stack = new JPanel(new BorderLayout(0, 14));
                stack.setOpaque(false);
                stack.add(group, BorderLayout.CENTER);
                stack.add(voiceGroup, BorderLayout.SOUTH);
                columns.add(stack);
            } else {
                columns.add(group);
            }
        }
        return columns;
    }

    /**
     * Names an On and an Off chip after their setting, such as "Music: On".
     */
    private static void nameChips(String setting, Keys.Chip... chips) {
        for (Keys.Chip chip : chips) {
            chip.getAccessibleContext().setAccessibleName(Assets.Texts.get(setting) + ": " + chip.getText());
        }
    }

    /**
     * Shows whether reading aloud is on, after it was switched with F2.
     *
     * @param on {@code true} for on
     */
    public void showReadAloud(boolean on) {
        (on ? readOn : readOff).setSelected(true);
        readSpeedItem.setVisible(on);
        readingAloud = on;
        showVoiceNote();
        revalidate();
        repaint();
    }

    /**
     * Shows the note about a missing voice while reading aloud is on and this computer has no voice for the language
     * of the screen (or no voice at all), and hides it otherwise.
     */
    void showVoiceNote() {
        Speech.VoiceState state = Speech.voiceFor(Assets.Texts.language().code());
        voiceNote.setVisible(readingAloud
                && (state == Speech.VoiceState.MISSING || state == Speech.VoiceState.NONE));
        revalidate();
        repaint();
    }

    /**
     * @return {@code true} while the note about a missing voice is shown
     */
    boolean showsVoiceNote() {
        return voiceNote.isVisible();
    }

    /**
     * The note about a missing voice names the steps of the system the game runs on.
     *
     * @param system the name of the operating system, as Java reports it
     * @return the key of the note: for Windows, for a Mac, or for any other system
     */
    static String voiceNoteKey(String system) {
        String name = system == null ? "" : system.toLowerCase(java.util.Locale.ROOT);
        return "settings.voiceMissing." + (name.contains("win") ? "WINDOWS" : name.contains("mac") ? "MAC" : "OTHER");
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
        onBugReport = listener::bugReportChosen;
        setOnBack(listener::settingsClosed);
        colorHelpOn.addActionListener(e -> listener.colorHelpChanged(true));
        colorHelpOff.addActionListener(e -> listener.colorHelpChanged(false));
        readOn.addActionListener(e -> {
            showReadAloud(true);
            listener.readAloudChanged(true);
        });
        readOff.addActionListener(e -> {
            showReadAloud(false);
            listener.readAloudChanged(false);
        });
        readSpeed.setOnChange(listener::readSpeedChanged);
        soundListener = listener;
        effectsVolume.setOnChange(listener::effectsVolumeChanged);
        musicVolume.setOnChange(listener::musicVolumeChanged);
        // The sound follows the knob while it is dragged; the choice is kept when the knob is let go.
        effectsVolume.setWhileDragging(Assets.Sound::setEffectsVolume);
        musicVolume.setWhileDragging(Assets.Sound::setMusicVolume);
        animationSpeed.setOnChange(listener::animationSpeedChanged);
        shakeOn.addActionListener(e -> listener.screenShakeChanged(true));
        shakeOff.addActionListener(e -> listener.screenShakeChanged(false));
        boardKeys.forEach((each, key) -> key.addActionListener(e -> listener.boardLookChanged(each)));
        minimapKeys.forEach((each, key) -> key.addActionListener(e -> listener.minimapChanged(each)));
        worldsOn.addActionListener(e -> {
            showWorldsOn(true);
            listener.worldsSwitched(true);
        });
        worldsOff.addActionListener(e -> {
            showWorldsOn(false);
            listener.worldsSwitched(false);
        });
        worldPicker.setOnChoice(world -> {
            listener.worldChosen(world);
            showFittingWeather();
        });
        weatherKeys.forEach((each, key) -> key.addActionListener(e -> listener.weatherChanged(each)));
    }

    /**
     * The picker of the world and the keys of the weather can be pressed only while the worlds are switched on.
     */
    /**
     * Lets only the weather that fits the chosen world be pressed. A weather that does not fit any more gives way to
     * clear weather.
     */
    private void showFittingWeather() {
        weatherKeys.forEach((weather, key) -> key.setEnabled(Worlds.fits(Worlds.chosen(), weather)));
        if (!Worlds.fits(Worlds.chosen(), Worlds.chosenWeather())) {
            weatherKeys.get(Worlds.Weather.OFF).setSelected(true);
            soundListener.weatherChanged(Worlds.Weather.OFF);
        }
    }

    private void showWorldsOn(boolean on) {
        worldPicker.setEnabled(on);
        weatherKeys.values().forEach(key -> key.setEnabled(on));
    }

    /**
     * @return the picker of the worlds
     */
    WorldPicker worldPicker() {
        return worldPicker;
    }

    /**
     * @return the keys that turn the pages of the Look box
     */
    PlayerParts.Pager lookPager() {
        return lookPager;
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

        /** {@code true} for a box whose settings spread over the whole height of the card. */
        boolean spread;
        /**
         * {@code true} for a spread box whose bars stand in the middle between two settings: every setting fills its
         * share of the height and stands in the middle of it.
         */
        boolean evenGaps;

        /** Height of the heading band. */
        private static final int BAND = 46;
        /** How far the hard shadow falls. */
        private static final int SHADOW = 5;

        private final String title;
        private final Color from;
        private final Color to;
        private final GridBagConstraints c = new GridBagConstraints();
        private int items;
        /** The settings of the box: their panel, name, keys and note, to arrange them in the box. */
        private final List<JComponent[]> settings = new ArrayList<>();
        /** The page of the box each setting stands on, and the page the next setting is added to. */
        private final List<Integer> pageOf = new ArrayList<>();
        private int addingTo;
        private boolean firstOfPage;

        /**
         * The settings added from now on stand on the next page of the box.
         */
        void newPage() {
            addingTo++;
            firstOfPage = true;
        }

        /**
         * @return how many pages the box has
         */
        int pages() {
            return addingTo + 1;
        }

        /**
         * Shows the settings of one page of the box and hides the others.
         *
         * @param page the page, from 0
         */
        void showPage(int page) {
            for (int i = 0; i < settings.size(); i++) {
                settings.get(i)[0].setVisible(pageOf.get(i) == page);
            }
            revalidate();
            repaint();
        }

        /**
         * Adds a row at the foot of the box, under its settings: the keys that turn its pages.
         */
        void foot(JComponent row) {
            GridBagConstraints at = (GridBagConstraints) c.clone();
            at.fill = GridBagConstraints.NONE;
            at.anchor = GridBagConstraints.CENTER;
            at.insets = new Insets(8, 0, 2, 0);
            add(row, at);
            c.gridy++;
        }

        /**
         * Arranges the box: every setting in its row, with its name, its keys and its note.
         */
        void arrangeSettings() {
            setBorder(BorderFactory.createEmptyBorder(BAND + 4, 10, 5 + SHADOW, 10 + SHADOW));
            for (JComponent[] setting : settings) {
                JPanel item = (JPanel) setting[0];
                JLabel label = (JLabel) setting[1];
                JComponent control = setting[2];
                JComponent note = setting[3];
                // What else the setting holds (Choose songs under Music, Voice and Reading speed under Read aloud)
                // stays where it was put.
                GridBagLayout grid = (GridBagLayout) item.getLayout();
                List<Component> more = new ArrayList<>();
                List<GridBagConstraints> moreAt = new ArrayList<>();
                for (Component part : item.getComponents()) {
                    if (part != label && part != control && part != note) {
                        more.add(part);
                        moreAt.add(grid.getConstraints(part));
                    }
                }
                item.removeAll();
                label.setFont(Theme.Fonts.baseFont(17, true));
                item.setBorder(BorderFactory.createEmptyBorder(settings.indexOf(setting) == 0 ? 4 : 14, 6, 10, 6));
                GridBagConstraints ic = new GridBagConstraints();
                ic.gridx = 0;
                ic.gridy = 0;
                ic.weightx = 1;
                ic.anchor = GridBagConstraints.CENTER;
                item.add(label, ic);
                ic.gridy++;
                ic.insets = new Insets(5, 0, 0, 0);
                item.add(control, ic);
                if (note != null) {
                        ic.gridy++;
                        ic.fill = GridBagConstraints.HORIZONTAL;
                        ic.insets = new Insets(6, 2, 0, 2);
                        item.add(note, ic);
                    }
                for (int i = 0; i < more.size(); i++) {
                    GridBagConstraints at = moreAt.get(i);
                    at.gridwidth = 1;
                    item.add(more.get(i), at);
                }
            }
            revalidate();
            repaint();
        }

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
         * @return the setting as it stands in the box, so it can be hidden while it does not apply
         */
        JComponent item(String name, Icon icon, JComponent control, String note) {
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
            if (items == 0 || firstOfPage) {
                // No bar over the first setting of a page.
                item.putClientProperty("first", true);
                firstOfPage = false;
            }
            // Room above and below each setting, so the bar between two settings stands free of both.
            item.setBorder(evenGaps ? BorderFactory.createEmptyBorder(9, 6, 9, 6)
                    : BorderFactory.createEmptyBorder(items == 0 ? 6 : 10, 6, 8, 6));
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
            ic.insets = new Insets(5, 0, 0, 0);
            item.add(control, ic);
            JComponent noteBox = null;
            if (note != null) {
                ic.gridy++;
                ic.fill = GridBagConstraints.HORIZONTAL;
                ic.insets = new Insets(6, 2, 0, 2);
                noteBox = new Note(note, to);
                item.add(noteBox, ic);
            }
            settings.add(new JComponent[]{item, label, control, noteBox});
            pageOf.add(addingTo);
            GridBagConstraints at = (GridBagConstraints) c.clone();
            // In a box whose settings fill the card, every setting takes an equal share of the height.
            at.weighty = spread ? 1 : 0;
            if (evenGaps) {
                at.fill = GridBagConstraints.BOTH;
            }
            add(item, at);
            c.gridy++;
            items++;
            return item;
        }

        /** The width a box asks for when the window has room; in a narrow window it takes what it gets. */
        private static final int ROOMY_WIDTH = 390;

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(Math.max(ROOMY_WIDTH, size.width),
                    size.height);
        }

        /**
         * Pushes the settings to the top of the box, so boxes with fewer settings have their space at the bottom.
         */
        void finish() {
            if (spread) {
                return;
            }
            if (c.weighty == 0) {
                c.weighty = 1;
                add(Box.createVerticalGlue(), c);
            }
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
            setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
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
            add(new Widgets.Paragraph(text, Theme.Fonts.baseFont(14, false), Theme.textMuted(), 320).setFlexible(true),
                    BorderLayout.CENTER);
        }

        /**
         * The note takes the width of its box and only asks for its height, so it never makes its box wider.
         */
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, super.getPreferredSize().height);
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
     * The language drop-down: a round pill in the comic style of the other drop-downs, raised on a green side, with a
     * globe where reading starts, every language written in its own script in the middle, and a tinted arrow box at
     * the other end. The open list has roomy rows: a check mark at the language in use, and the row under the mouse in
     * bright green. The face is white with a dark outline, or dark with a bright green outline in the dark appearance.
     */
    /**
     * @return two keys one under the other, both as wide as the box they stand in
     */
    private static JPanel twoWide(JComponent first, JComponent second) {
        JPanel both = new JPanel(new java.awt.GridLayout(2, 1, 0, 8));
        both.setOpaque(false);
        both.add(first);
        both.add(second);
        both.setPreferredSize(new Dimension(300, first.getPreferredSize().height * 2 + 8));
        return both;
    }

    private static final class LanguageBox extends JComboBox<Assets.Texts.Language> {

        /** Width of the arrow box. */
        private static final int ARROW = 40;
        /** Room for the globe where reading starts. */
        private static final int GLOBE = 38;
        /** Height of the green side under the pill, which makes it look raised. */
        private static final int DEPTH = 5;

        /** {@code true} in the dark appearance. */
        private final boolean dark = Theme.mode() == Theme.Mode.DARK;
        /** The raised side under the pill and the globe. */
        private final Color side = VOICE_SIDE;
        /** The outline: dark ink, or bright green in the dark appearance. */
        private final Color frame = dark ? VOICE_FACE : Theme.Comic.inkColor();
        /** The color of the language names: dark ink on the white face, or light letters on the dark face. */
        private final Color ink = dark ? Theme.text() : new Color(0x1A1530);
        /** The face of the pill and the list: white, or dark in the dark appearance. */
        private final Color face = dark ? Theme.surfaceHighlight() : Color.WHITE;
        /** The arrow box and the row of the language in use: light green, or deep green in the dark appearance. */
        private final Color tint = dark ? new Color(0x0F4C3A) : new Color(0xD7F5E3);
        /** The row under the mouse. */
        private final Color hover = VOICE_FACE;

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
                /** The language of the row being drawn, or {@code null} for the closed field. */
                private Assets.Texts.Language rowOf;

                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                              boolean selected, boolean focus) {
                    String name = value instanceof Assets.Texts.Language l ? l.nativeName() : String.valueOf(value);
                    boolean current = index >= 0 && value == Assets.Texts.language();
                    super.getListCellRendererComponent(list, name, index, selected, false);
                    boolean ltr = list.getComponentOrientation().isLeftToRight();
                    setHorizontalAlignment(index < 0 ? CENTER : ltr ? LEFT : RIGHT);
                    // In a window with little room under the box the rows are lower: smaller letters, less room around.
                    int low = index >= 0 && list.getFixedCellHeight() > 0 ? list.getFixedCellHeight() : 0;
                    setFont(Theme.Fonts.baseFont(index < 0 ? 17 : low > 0 ? Math.max(10f, Math.min(16f, low * 0.56f)) : 16,
                            true));
                    setForeground(index >= 0 && selected ? new Color(0x07051A) : ink);
                    setOpaque(index >= 0);
                    setBackground(selected ? hover : current ? tint : face);
                    // The rows of the open list keep room for the check mark where reading starts.
                    putClientProperty(Keys.OWN_ROOM, Boolean.TRUE);
                    setBorder(index < 0 ? BorderFactory.createEmptyBorder()
                            : BorderFactory.createEmptyBorder(low > 0 ? 1 : 9, ltr ? 40 : 16, low > 0 ? 1 : 9, ltr ? 16 : 40));
                    check = current;
                    rowOf = index >= 0 && value instanceof Assets.Texts.Language l ? l : null;
                    return this;
                }

                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (rowOf != null) {
                        // The flag of the language at the end of its row, drawn in the green of this box.
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        double fx = getComponentOrientation().isLeftToRight() ? getWidth() - 16 - 13 : 16 + 13;
                        // In a low row the flag is drawn smaller, so it stays inside its row.
                        double fit = Math.min(1, (getHeight() - 4) / 20.0);
                        g2.translate(fx, getHeight() / 2.0);
                        g2.scale(fit, fit);
                        paintFlag(g2, rowOf, 0, 0, dark ? VOICE_FACE : side, getForeground());
                        g2.dispose();
                    }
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
            paintFlag(g2, getSelectedItem() instanceof Assets.Texts.Language l ? l : Assets.Texts.Language.ENGLISH,
                    ltr ? 1.5 + GLOBE / 2.0 + 4 : 1.5 + w - GLOBE / 2.0 - 4, 1.5 + h / 2.0, dark ? VOICE_FACE : side, null);
            g2.dispose();
            super.paintComponent(g);
        }

        /**
         * Draws the sign of a language: the globe for English, the flag in its own colors for the others.
         *
         * @param g2    the graphics
         * @param lang  the language
         * @param cx    the middle of the sign
         * @param cy    the middle of the sign
         * @param color not used; the flags have their own colors
         * @param globe not used
         */
        private void paintFlag(Graphics2D g2, Assets.Texts.Language lang, double cx, double cy, Color color,
                               Color globe) {
            Decor.paintLanguageSign(g2, lang, cx, cy, dark ? VOICE_FACE : side,
                    dark ? new Color(0xE5E7EB) : Theme.Comic.inkColor());
        }
    }
    /**
     * The slider of the reading speed, in the look of the keys of this screen: a raised track with a dark outline that
     * fills up to a round knob, and the three speeds written under it. A click or a drag moves the knob to any place
     * between the slowest and the fastest speed; the left and right arrow keys move it a small step. The listener
     * hears the new speed when the user lets go.
     */
    static final class SpeedSlider extends JComponent {

        private static final int PAD = 16;
        private static final int TRACK = 16;
        private static final int KNOB = 30;
        /** How far an arrow key moves the knob, as a share of the track. */
        private static final double STEP = 0.05;

        private final Color fill;
        private final Color side;
        /** From a value to the place of the knob (0 to 1), and back. */
        private java.util.function.DoubleUnaryOperator toShare = Speech::shareOf;
        private java.util.function.DoubleUnaryOperator fromShare = Speech::rateAt;
        /** The words under the track, left to right, and the name of the setting. */
        private String[] words = {Assets.Texts.get("settings.speed.SLOW"), Assets.Texts.get("settings.speed.NORMAL"),
                Assets.Texts.get("settings.speed.FAST")};
        private String nameKey = "settings.name.readSpeed";

        /**
         * @return the key of the name of the setting, for example {@code settings.name.readSpeed}
         */
        String nameKey() {
            return nameKey;
        }
        /** For a percentage: 0% at the start, 100% at the end and the chosen value under the knob (F17). */
        private boolean valueUnderKnob;
        /** Only the track and the knob, without words under it (the Sound window shows the value beside it). */
        private boolean bare;
        /** How wide the slider wants to be when it draws only the track and the knob. */
        private int bareWidth = 300;

        /**
         * Draws only the track and the knob.
         */
        void bare() {
            bare = true;
            revalidate();
        }

        /** Where the knob stands, from 0 (slowest) to 1 (fastest). */
        private double share = Speech.shareOf(Speech.Speed.NORMAL.rate());
        /** Where the knob stood when the listener last heard of it. */
        private double told = share;
        private java.util.function.DoubleConsumer onChange = chosen -> { };

        /**
         * @param fill the light color of the filled part of the track
         * @param side the deeper color of the track's side and the knob's side
         */
        SpeedSlider(Color fill, Color side) {
            this.fill = fill;
            this.side = side;
            setOpaque(false);
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            java.awt.event.MouseAdapter mouse = new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    requestFocusInWindow();
                    move(shareAt(e.getX()));
                }

                @Override
                public void mouseDragged(java.awt.event.MouseEvent e) {
                    move(shareAt(e.getX()));
                }

                @Override
                public void mouseReleased(java.awt.event.MouseEvent e) {
                    settle();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    boolean leftToRight = getComponentOrientation().isLeftToRight();
                    int step = e.getKeyCode() == java.awt.event.KeyEvent.VK_RIGHT ? 1
                            : e.getKeyCode() == java.awt.event.KeyEvent.VK_LEFT ? -1 : 0;
                    if (step != 0) {
                        choose(fromShare.applyAsDouble(Math.max(0, Math.min(1, share + (leftToRight ? step : -step)
                                * STEP))));
                    }
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    repaint();
                }
            });
            describe();
        }

        /**
         * Lets reading aloud and screen readers say what the slider is and which speed it shows.
         */
        /**
         * A slider from 0 to 100%, for how loud something is.
         *
         * @param fill    the light color of the filled part
         * @param side    the deeper color
         * @param nameKey the name of the setting, read aloud with its value
         * @return the slider
         */
        static SpeedSlider percent(Color fill, Color side, String nameKey) {
            SpeedSlider slider = new SpeedSlider(fill, side);
            slider.toShare = v -> v;
            slider.fromShare = v -> v;
            slider.words = new String[]{"0%", "50%", "100%"};
            slider.valueUnderKnob = true;
            slider.nameKey = nameKey;
            slider.show(1);
            return slider;
        }

        /**
         * A slider from slow (0.5) through normal (1) to fast (1.5), for how fast things move.
         */
        static SpeedSlider motion(Color fill, Color side) {
            SpeedSlider slider = new SpeedSlider(fill, side);
            // Off at the start, then Slow (0.5), Normal (1) and Fast (1.5) at even steps.
            slider.toShare = v -> v / 1.5;
            slider.fromShare = v -> v * 1.5;
            slider.words = new String[]{Assets.Texts.get("settings.off"), Assets.Texts.get("settings.speed.SLOW"),
                    Assets.Texts.get("settings.speed.NORMAL"), Assets.Texts.get("settings.speed.FAST")};
            slider.nameKey = "settings.name.animationSpeed";
            slider.show(1);
            return slider;
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.SLIDER;
                    }
                };
            }
            return accessibleContext;
        }

        /**
         * Names the slider with the setting and the speed it shows, as a percentage of the normal speed.
         */
        private void describe() {
            getAccessibleContext().setAccessibleName(Assets.Texts.get(nameKey) + ": " + Math.round(speed() * 100) + "%");
        }

        /**
         * @param handler called with the new speed, as a share of the normal speed of a voice, after the user moved
         *                the knob and let go
         */
        void setOnChange(java.util.function.DoubleConsumer handler) {
            onChange = handler;
        }

        /** Hears every place of the knob while the user drags it. */
        private java.util.function.DoubleConsumer whileDragging = v -> { };

        /**
         * @param handler called with every value while the knob is dragged, so a sound follows the knob at once;
         *                the change is kept when the user lets go (see {@link #setOnChange})
         */
        void setWhileDragging(java.util.function.DoubleConsumer handler) {
            whileDragging = handler;
        }

        /**
         * Shows a speed without telling the listener.
         *
         * @param shown the speed to show, as a share of the normal speed of a voice
         */
        void show(double shown) {
            share = Math.max(0, Math.min(1, toShare.applyAsDouble(shown)));
            told = share;
            describe();
            repaint();
        }

        /**
         * @return the speed the knob stands on, as a share of the normal speed of a voice
         */
        double speed() {
            return fromShare.applyAsDouble(share);
        }

        /**
         * The user moved the knob and let go: shows the speed and tells the listener if it changed.
         *
         * @param chosen the speed under the knob, as a share of the normal speed of a voice
         */
        void choose(double chosen) {
            move(toShare.applyAsDouble(chosen));
            settle();
        }

        /**
         * Moves the knob while the user drags it; only the listener of the dragging hears it yet.
         *
         * @param place where the knob goes, from 0 to 1
         */
        private void move(double place) {
            share = Math.max(0, Math.min(1, place));
            describe();
            repaint();
            whileDragging.accept(speed());
        }

        /**
         * The user let go of the knob: tells the listener the speed, if it is another one than before.
         */
        private void settle() {
            if (Math.abs(share - told) < 1e-9) {
                return;
            }
            told = share;
            Assets.Sound.play(Assets.Sound.Effect.CLICK);
            onChange.accept(speed());
        }

        /**
         * @param x a place on the slider
         * @return where on the track it is, from 0 (slowest) to 1 (fastest)
         */
        private double shareAt(int x) {
            double place = Math.max(0, Math.min(1, (x - PAD) / (double) Math.max(1, getWidth() - 2 * PAD)));
            return getComponentOrientation().isLeftToRight() ? place : 1 - place;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(bare ? bareWidth : 236, bare ? 38 : 50);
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
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            Color ink = Keys.outline(side);
            double x = PAD;
            double w = getWidth() - 2.0 * PAD;
            double top = 7;
            double knobX = leftToRight ? x + w * share : x + w * (1 - share);

            // The track stands on a side, like the keys; the part up to the knob is filled.
            java.awt.geom.RoundRectangle2D under = new java.awt.geom.RoundRectangle2D.Double(x, top + Keys.DEPTH, w,
                    TRACK, TRACK, TRACK);
            g2.setColor(side);
            g2.fill(under);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(under);
            java.awt.geom.RoundRectangle2D track = new java.awt.geom.RoundRectangle2D.Double(x, top, w, TRACK, TRACK,
                    TRACK);
            g2.setColor(Keys.face());
            g2.fill(track);
            Shape clip = g2.getClip();
            g2.clip(track);
            double from = leftToRight ? x : knobX;
            double to = leftToRight ? knobX : x + w;
            g2.setPaint(new GradientPaint((float) from, 0, leftToRight ? fill : side, (float) Math.max(from + 1, to), 0,
                    leftToRight ? side : fill));
            g2.fill(new java.awt.geom.Rectangle2D.Double(from, top, to - from, TRACK));
            g2.setClip(clip);
            g2.setColor(ink);
            g2.draw(track);

            // The knob: a white button on a side in the deeper color; purple while the slider has the keyboard.
            double cy = top + TRACK / 2.0;
            java.awt.geom.Ellipse2D knobSide = new java.awt.geom.Ellipse2D.Double(knobX - KNOB / 2.0,
                    cy - KNOB / 2.0 + Keys.DEPTH, KNOB, KNOB);
            g2.setColor(side);
            g2.fill(knobSide);
            g2.setColor(ink);
            g2.draw(knobSide);
            java.awt.geom.Ellipse2D knob = new java.awt.geom.Ellipse2D.Double(knobX - KNOB / 2.0, cy - KNOB / 2.0, KNOB,
                    KNOB);
            g2.setColor(Keys.face());
            g2.fill(knob);
            g2.setColor(isFocusOwner() ? Theme.Brand.PURPLE : ink);
            g2.draw(knob);

            // The three speeds under the track: the one the knob is nearest to dark, the others grey.
            g2.setFont(Theme.Fonts.baseFont(13, true));
            FontMetrics fm = g2.getFontMetrics();
            int base = (int) (top + TRACK + Keys.DEPTH + 8 + fm.getAscent());
            if (bare) {
                g2.dispose();
                return;
            }
            if (valueUnderKnob) {
                String value = Math.round(share * 100) + "%";
                int valueWidth = fm.stringWidth(value);
                double left = Math.max(x, Math.min(x + w - valueWidth, knobX - valueWidth / 2.0));
                // 0% and 100% at the ends, unless the value under the knob is drawn where they are.
                int zeroWidth = fm.stringWidth("0%");
                int fullWidth = fm.stringWidth("100%");
                double zeroX = leftToRight ? x : x + w - zeroWidth;
                double fullX = leftToRight ? x + w - fullWidth : x;
                g2.setColor(Theme.textMuted());
                if (zeroX + zeroWidth + 4 < left || left + valueWidth + 4 < zeroX) {
                    g2.drawString("0%", (float) zeroX, base);
                }
                if (fullX + fullWidth + 4 < left || left + valueWidth + 4 < fullX) {
                    g2.drawString("100%", (float) fullX, base);
                }
                g2.setColor(Keys.text());
                g2.drawString(value, (float) left, base);
                g2.dispose();
                return;
            }
            int nearest = (int) Math.round(share * (words.length - 1));
            for (int i = 0; i < words.length; i++) {
                String word = words[i];
                double place = i / (double) (words.length - 1);
                double center = leftToRight ? x + w * place : x + w * (1 - place);
                double left = Math.max(0, Math.min(getWidth() - fm.stringWidth(word), center - fm.stringWidth(word) / 2.0));
                g2.setColor(i == nearest ? Keys.text() : Theme.textMuted());
                g2.drawString(word, (float) left, base);
            }
            g2.dispose();
        }
    }

    /**
     * The Sound window (F18), opened by "Choose songs": where the music comes from (Original soundtrack, Game themes,
     * Both, Off), the songs in two columns with a play key each, the Music and Sound effects sliders, and Shuffle and
     * Repeat. Every choice is passed to the listener of the Settings screen.
     */
    static final class SongList {

        /** The colors of the little song covers, one after another. */
        private static final Color[][] COVERS = {{new Color(0xB86BFF), new Color(0xFF4FB8)},
                {new Color(0x2CE5FF), new Color(0x2E9BFF)}, {new Color(0xFFD23F), new Color(0xF59E0B)},
                {new Color(0x39F08F), new Color(0x16A34A)}, {new Color(0xFF8FC8), new Color(0xE11D48)},
                {new Color(0x8B5CF6), new Color(0x4338CA)}, {new Color(0x2E9BFF), new Color(0x1D4ED8)}};

        private SongList() {
        }

        /**
         * Opens the Sound window over the screen of a component.
         *
         * @param over     a component of the Settings screen
         * @param listener receives the choices
         */
        static void show(Component over, Listener listener) {
            Window owner = SwingUtilities.getWindowAncestor(over);
            JDialog dialog = new JDialog(owner, Assets.Texts.get("settings.soundWindow"),
                    Dialog.ModalityType.APPLICATION_MODAL);
            JPanel holder = new JPanel(new BorderLayout());
            holder.setBackground(Theme.surface());
            holder.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
            Runnable[] rebuild = new Runnable[1];
            rebuild[0] = () -> {
                holder.removeAll();
                holder.add(content(listener, rebuild[0]), BorderLayout.CENTER);
                holder.applyComponentOrientation(Assets.Texts.orientation());
                holder.revalidate();
                holder.repaint();
            };
            rebuild[0].run();
            // On a low screen the window scrolls instead of going past the bottom of the screen.
            dialog.setContentPane(Widgets.ScreenFit.wrapInScroll(holder, Theme.surface()));
            dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                    KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
            Widgets.ScreenFit.packAndPlace(dialog, owner);
            // The source keys know their height only once they have their width: measured again.
            dialog.validate();
            Widgets.ScreenFit.packAndPlace(dialog, owner);
            dialog.setVisible(true);
        }

        /**
         * @param listener receives the choices
         * @param redraw   draws the window again after a choice, so it shows the new state
         * @return the inside of the window
         */
        static JComponent content(Listener listener, Runnable redraw) {
            int columns = 2;
            JPanel card = new JPanel(new GridBagLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int w = getWidth();
                    int h = getHeight();
                    g2.setColor(Theme.Comic.inkColor());
                    g2.fillRoundRect(7, 7, w - 7, h - 7, 18, 18);
                    g2.setColor(Keys.face());
                    g2.fillRoundRect(0, 0, w - 7, h - 7, 18, 18);
                    // The stripe along the top, pink to cyan.
                    g2.setClip(new java.awt.geom.RoundRectangle2D.Double(0, 0, w - 7, h - 7, 18, 18));
                    g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PINK, w, 0, Theme.Brand.CYAN));
                    g2.fillRect(0, 0, w, 6);
                    g2.setClip(null);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(3f));
                    g2.drawRoundRect(1, 1, w - 9, h - 9, 18, 18);
                    g2.dispose();
                }
            };
            card.setOpaque(false);
            card.setBorder(BorderFactory.createEmptyBorder(20, 26, 26, 32));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = columns;
            c.insets = new Insets(0, 0, 12, 0);
            card.add(new Band("\u266B " + Assets.Texts.get("settings.soundWindow").toUpperCase(Locale.ROOT)), c);

            // Where the music comes from.
            JPanel sources = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0)) {
            };
            sources.setOpaque(false);
            ButtonGroup sourceGroup = new ButtonGroup();
            for (Assets.Sound.Source each : Assets.Sound.Source.values()) {
                String word = Assets.Texts.get("settings.source." + each.name());
                Keys.Chip chip = new Keys.Chip(each == Assets.Sound.Source.SOUNDTRACK ? "\u2605 " + word : word,
                        SOUND_FACE, SOUND_PINK, true);
                chip.setSelected(Assets.Sound.source() == each);
                chip.addActionListener(e -> {
                    listener.musicSourceChanged(each);
                    redraw.run();
                });
                sourceGroup.add(chip);
                sources.add(chip);
            }
            c.gridy++;
            card.add(sources, c);

            // The songs in two columns.
            java.util.List<Assets.Sound.Track> tracks = Assets.Sound.tracks();
            c.gridwidth = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            int count = tracks.size() + (tracks.size() % columns);
            for (int i = 0; i < count; i++) {
                c.gridx = i % columns;
                c.gridy = 2 + i / columns;
                c.insets = new Insets(i < columns ? 4 : 0, c.gridx == 0 ? 0 : 12, 10, 0);
                SongCard song = i < tracks.size()
                        ? new SongCard(tracks.get(i), i, COVERS[i % COVERS.length], listener, redraw)
                        : new SongCard(null, i, null, listener, redraw);
                card.add(song, c);
            }

            // The sliders and the two switches.
            JPanel controls = new JPanel(new GridBagLayout()) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setPaint(new GradientPaint(0, 0, Theme.mix(Theme.Brand.PINK, Keys.face(), 0.08), getWidth(),
                            getHeight(), Theme.mix(Theme.Brand.BLUE, Keys.face(), 0.08)));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                    g2.dispose();
                }
            };
            controls.setOpaque(false);
            controls.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
            GridBagConstraints k = new GridBagConstraints();
            addVolume(controls, k, 0, "settings.music", Assets.Sound.isMusicOn()
                    ? Assets.Sound.musicVolume() : 0, Theme.Brand.BLUE, Theme.Brand.PINK, listener::musicVolumeChanged
            );
            addVolume(controls, k, 1, "settings.sound", Assets.Sound.isEffectsOn()
                    ? Assets.Sound.effectsVolume() : 0, Theme.Brand.CYAN, Theme.Brand.BLUE,
                    listener::effectsVolumeChanged);
            JPanel switches = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0)) {
            };
            switches.setOpaque(false);
            SwitchPill shuffle = new SwitchPill("\u21C4", Assets.Texts.get("settings.songs.shuffle"),
                    Assets.Sound.isShuffle());
            shuffle.addActionListener(e -> listener.shuffleChanged(shuffle.isSelected()));
            SwitchPill repeat = new SwitchPill("\u21BB", Assets.Texts.get("settings.songs.repeat"),
                    Assets.Sound.isRepeat());
            repeat.addActionListener(e -> listener.repeatChanged(repeat.isSelected()));
            switches.add(shuffle);
            switches.add(repeat);
            k.gridx = 0;
            k.gridy = 2;
            k.gridwidth = 3;
            k.weightx = 0;
            k.anchor = GridBagConstraints.CENTER;
            k.insets = new Insets(10, 0, 0, 0);
            controls.add(switches, k);
            c.gridx = 0;
            c.gridy = 2 + count / columns;
            c.gridwidth = columns;
            c.insets = new Insets(6, 0, 0, 0);
            card.add(controls, c);
            return card;
        }

        /**
         * One row of a slider: a note, the name, the slider and its value.
         */
        private static void addVolume(JPanel panel, GridBagConstraints k, int row, String key, double value,
                                      Color from, Color to, java.util.function.DoubleConsumer onChange
        ) {
            String name = Assets.Texts.get(key);
            JLabel label = new JLabel(name);
            label.setFont(Theme.Fonts.BOLD);
            label.setForeground(Keys.text());
            label.setIconTextGap(8);
            // The note in our purple (F18).
            label.setIcon(new Icon() {
                @Override
                public void paintIcon(Component c, Graphics g, int x, int y) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setFont(Theme.Fonts.able(Theme.Fonts.BOLD, "\u266B"));
                    g2.setColor(Theme.Brand.LIGHT_PURPLE);
                    g2.drawString("\u266B", x, y + g2.getFontMetrics().getAscent() - 2);
                    g2.dispose();
                }

                @Override
                public int getIconWidth() {
                    return 12;
                }

                @Override
                public int getIconHeight() {
                    return 16;
                }
            });
            SpeedSlider slider = SpeedSlider.percent(from, to, key);
            slider.bare();
            slider.show(value);
            JLabel percent = new JLabel(Math.round(value * 100) + "%");
            percent.setFont(Theme.Fonts.BOLD);
            percent.setForeground(Keys.text());
            slider.setOnChange(v -> {
                percent.setText(Math.round(v * 100) + "%");
                onChange.accept(v);
            });
            // The number and the sound follow the knob while it is dragged.
            slider.setWhileDragging(v -> {
                percent.setText(Math.round(v * 100) + "%");
                if ("settings.music".equals(key)) {
                    Assets.Sound.setMusicVolume(v);
                } else {
                    Assets.Sound.setEffectsVolume(v);
                }
            });
            slider.getAccessibleContext().setAccessibleName(name);
            k.gridy = row;
            k.gridwidth = 1;
            k.gridx = 0;
            k.anchor = GridBagConstraints.LINE_START;
            k.insets = new Insets(2, 0, 2, 12);
            panel.add(label, k);
            k.gridx = 1;
            k.weightx = 1;
            k.fill = GridBagConstraints.HORIZONTAL;
            panel.add(slider, k);
            k.gridx = 2;
            k.weightx = 0;
            k.fill = GridBagConstraints.NONE;
            k.insets = new Insets(2, 10, 2, 0);
            panel.add(percent, k);
        }
    }

    /**
     * The heading band of the Sound window (F18): a band from pink through purple to blue with a notch cut into each
     * end and a dark line along its top and bottom, and the note and the title in white comic letters with a hard dark
     * shadow.
     */
    static final class Band extends JComponent {

        private final String text;

        Band(String text) {
            this.text = text;
            setPreferredSize(new Dimension(250, 56));
            setMinimumSize(new Dimension(200, 56));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            double top = 3;
            double bottom = h - 3;
            double cut = 12;
            java.awt.geom.Path2D band = new java.awt.geom.Path2D.Double();
            band.moveTo(1, top);
            band.lineTo(w - 1, top);
            band.lineTo(w - 1 - cut, h / 2.0);
            band.lineTo(w - 1, bottom);
            band.lineTo(1, bottom);
            band.lineTo(1 + cut, h / 2.0);
            band.closePath();
            g2.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0f, 0.5f, 1f},
                    new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.BLUE}));
            g2.fill(band);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new java.awt.geom.Line2D.Double(1, top, w - 1, top));
            g2.draw(new java.awt.geom.Line2D.Double(1, bottom, w - 1, bottom));
            // The note, then the title in comic letters: the note is drawn on its own, because the comic font
            // has no note and would fall back to a plain font for the whole title.
            String note = "\u266B";
            String word = text.startsWith(note) ? text.substring(note.length()).strip() : text;
            Font comic = Theme.Fonts.comicFont(34f, word);
            Font noteFont = Theme.Fonts.able(Theme.Fonts.baseFont(28, true), note);
            FontMetrics cm = g2.getFontMetrics(comic);
            FontMetrics nm = g2.getFontMetrics(noteFont);
            boolean withNote = text.startsWith(note);
            int gap = 12;
            int total = cm.stringWidth(word) + (withNote ? nm.stringWidth(note) + gap : 0);
            float x = (w - total) / 2f;
            float y = (h + cm.getAscent() - cm.getDescent()) / 2f;
            for (int pass = 0; pass < 2; pass++) {
                // First the hard shadow down and to the right, then the white letters.
                float dx = pass == 0 ? 2.5f : 0;
                float dy = pass == 0 ? 3f : 0;
                g2.setColor(pass == 0 ? Theme.Brand.INK : Color.WHITE);
                float at = x;
                if (withNote) {
                    g2.setFont(noteFont);
                    g2.drawString(note, at + dx, y + dy);
                    at += nm.stringWidth(note) + gap;
                }
                g2.setFont(comic);
                g2.drawString(word, at + dx, y + dy);
            }
            g2.dispose();
        }
    }

    /**
     * One song of the Sound window: a little cover (the song's own picture, or a note), the title and the artist, and a
     * round play key; the song that plays has a soft purple tint and a pause key. Without a song it is the place of a
     * song to come.
     */
    static final class SongCard extends JComponent {

        private final Assets.Sound.Track track;
        private final Color[] cover;
        private final int index;

        SongCard(Assets.Sound.Track track, int index, Color[] cover, Listener listener, Runnable redraw) {
            this.track = track;
            this.cover = cover;
            this.index = index;
            setPreferredSize(new Dimension(300, 52));
            setMinimumSize(new Dimension(220, 52));
            if (track != null) {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                getAccessibleContext().setAccessibleName(track.title() + ", " + track.artist());
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseClicked(java.awt.event.MouseEvent e) {
                        if (playing()) {
                            listener.musicPauseChosen();
                        } else {
                            listener.trackChosen(index);
                        }
                        redraw.run();
                    }
                });
            }
        }

        /**
         * Gives the drawn song a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.PUSH_BUTTON;
                    }
                };
            }
            return accessibleContext;
        }

        /**
         * @return {@code true} if this song plays now
         */
        private boolean playing() {
            return track != null && Assets.Sound.nowPlaying().map(t -> t.equals(track)).orElse(false)
                    && !Assets.Sound.isPaused();
        }

        /**
         * Draws a line of the card beside the cover: from its start in English, ending at the cover in Hebrew and
         * Arabic.
         */
        private void drawWords(Graphics2D g2, String words, float baseline, boolean ltr) {
            float x = ltr ? 56 : getWidth() - 56 - g2.getFontMetrics().stringWidth(words);
            g2.drawString(words, x, baseline);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean on = playing();
            java.awt.geom.RoundRectangle2D box = new java.awt.geom.RoundRectangle2D.Double(1, 1, w - 3, h - 3, 10, 10);
            g2.setColor(on ? Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.14) : Keys.face());
            g2.fill(box);
            g2.setColor(on ? Theme.Brand.PURPLE : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.3));
            g2.setStroke(new BasicStroke(on ? 2f : 1.5f));
            g2.draw(box);
            // In Hebrew and Arabic the card is turned round: the cover at the right, the words beside it, the key at
            // the left.
            boolean ltr = getComponentOrientation().isLeftToRight();
            double tileX = ltr ? 10 : w - 44;
            java.awt.geom.RoundRectangle2D tile = new java.awt.geom.RoundRectangle2D.Double(tileX, (h - 34) / 2.0, 34,
                    34, 9, 9);
            if (track == null) {
                g2.setColor(Theme.mix(Theme.textMuted(), Keys.face(), 0.15));
                g2.fill(tile);
                g2.setColor(Theme.textMuted());
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                        new float[]{4f, 3f}, 0f));
                g2.draw(tile);
                g2.setFont(Theme.Fonts.baseFont(18, true));
                g2.drawString("+", (float) (tileX + 11), h / 2 + 6);
                g2.setFont(Theme.Fonts.BOLD);
                drawWords(g2, Assets.Texts.get("settings.songs.soon.title", index + 1), h / 2 - 2, ltr);
                g2.setFont(Theme.Fonts.baseFont(11, false));
                drawWords(g2, Assets.Texts.get("settings.songs.soon"), h / 2 + 13, ltr);
                g2.dispose();
                return;
            }
            java.awt.image.BufferedImage art = Assets.Images.cover(track.cover());
            if (art != null) {
                // The song's own cover.
                Decor.paintCover(g2, art, tile);
            } else {
                g2.setPaint(new GradientPaint((float) tileX, 0, cover[0], (float) (tileX + 34), 0, cover[1]));
                g2.fill(tile);
            }
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(tile);
            if (art == null) {
                g2.setColor(Color.WHITE);
                g2.setFont(Theme.Fonts.able(Theme.Fonts.baseFont(18, true), "\u266B"));
                g2.drawString("\u266B", (float) (tileX + 9), h / 2 + 7);
            }
            g2.setColor(Keys.text());
            g2.setFont(Theme.Fonts.fit(g2, track.title(), Theme.Fonts.BOLD, w - 110, 11f));
            drawWords(g2, Assets.Texts.directional(track.title()), h / 2 - 2, ltr);
            g2.setColor(Theme.textMuted());
            g2.setFont(Theme.Fonts.baseFont(11, false));
            drawWords(g2, Assets.Texts.directional(track.artist().isBlank()
                    ? Assets.Texts.get("settings.songs.artistSoon") : track.artist()), h / 2 + 13, ltr);
            // The round key: play, or pause for the song that plays.
            double r = 13;
            double cx = ltr ? w - 26 : 26;
            double cy = h / 2.0;
            java.awt.geom.Ellipse2D key = new java.awt.geom.Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r);
            if (on) {
                g2.setPaint(new GradientPaint((float) (cx - r), 0, Theme.Brand.PURPLE, (float) (cx + r), 0,
                        Theme.Brand.PINK));
                g2.fill(key);
                g2.setColor(Theme.Brand.INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(key);
                g2.setColor(Color.WHITE);
                g2.fill(new java.awt.geom.Rectangle2D.Double(cx - 5, cy - 6, 3.5, 12));
                g2.fill(new java.awt.geom.Rectangle2D.Double(cx + 1.5, cy - 6, 3.5, 12));
            } else {
                g2.setColor(Keys.face());
                g2.fill(key);
                g2.setColor(Theme.Brand.INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(key);
                java.awt.geom.Path2D play = new java.awt.geom.Path2D.Double();
                play.moveTo(cx - 4, cy - 6);
                play.lineTo(cx + 6, cy);
                play.lineTo(cx - 4, cy + 6);
                play.closePath();
                g2.setColor(Keys.text());
                g2.fill(play);
            }
            g2.dispose();
        }
    }

    /**
     * Shuffle or Repeat as a switch: a round icon, the name and ON or OFF; purple to pink while on, white while off.
     */
    static final class SwitchPill extends JToggleButton {

        private final String icon;

        SwitchPill(String icon, String name, boolean on) {
            super(name, on);
            this.icon = icon;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.BOLD);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(getText()) + 96, 40);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight() - 4;
            boolean on = isSelected();
            g2.setColor(Theme.Brand.INK);
            g2.fillRoundRect(0, 4, w - 1, h - 1, h, h);
            if (on) {
                g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PURPLE, w, 0, Theme.Brand.PINK));
            } else {
                g2.setColor(Keys.face());
            }
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, h - 2, h - 2);
            double d = h - 12;
            g2.setColor(on ? Theme.alpha(Color.WHITE, 0.3) : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.25));
            // In the reading direction: the sign, the word, and after the word whether it is on or off. In Hebrew
            // and Arabic the sign is at the right end and the state stands on the left of the word.
            boolean ltr = getComponentOrientation().isLeftToRight();
            double circle = ltr ? 6 : w - 7 - d;
            g2.fill(new java.awt.geom.Ellipse2D.Double(circle, 6, d, d));
            g2.setFont(Theme.Fonts.able(Theme.Fonts.baseFont(15, true), icon));
            FontMetrics im = g2.getFontMetrics();
            g2.setColor(on ? Color.WHITE : Keys.text());
            g2.drawString(icon, (float) (circle + (d - im.stringWidth(icon)) / 2), (float) (6 + d / 2 + 5));
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int word = fm.stringWidth(getText());
            float base = (h + fm.getAscent() - fm.getDescent()) / 2f;
            double wordAt = ltr ? 12 + d : w - 13 - d - word;
            g2.drawString(getText(), (float) wordAt, base);
            g2.setFont(Theme.Fonts.baseFont(11, true));
            String state = Assets.Texts.get(on ? "settings.switch.on" : "settings.switch.off");
            g2.setColor(on ? Color.WHITE : Theme.textMuted());
            int stateWide = g2.getFontMetrics().stringWidth(state);
            // On the line of the word, after it.
            g2.drawString(state, (float) (ltr ? wordAt + word + 10 : wordAt - 10 - stateWide), base);
            g2.dispose();
        }
    }
}
