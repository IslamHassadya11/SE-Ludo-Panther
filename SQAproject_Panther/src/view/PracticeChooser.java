package view;

import model.Game;
import model.Question;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Choose what to practice: the card that opens over the Practice screen when Topic or Level is pressed. It shows
 * every topic and the three levels as keys; Start the round takes the choice, Cancel leaves everything as it was.
 */
final class PracticeChooser extends PlayerParts.BandBox {

    /**
     * What was chosen.
     *
     * @param topic the topic, or {@code null} for all topics
     * @param level the level
     */
    record Choice(Question.Topic topic, Game.Level level) {
    }

    private static final Color TOPIC_FACE = new Color(0xC4B5FD);
    private static final Color TOPIC_SIDE = new Color(0x6D28D9);
    /** The face and the side of the key of each level: green, yellow and red, as in New Game. */
    private static final Color[] LEVEL_FACES = {new Color(0xBBF7D0), new Color(0xFDE68A), new Color(0xFECACA)};
    private static final Color[] LEVEL_SIDES = {new Color(0x22C55E), new Color(0xD97706), new Color(0xEF4444)};
    private static final Color CANCEL = new Color(0x94A3B8);
    private static final Color CANCEL_END = new Color(0x64748B);

    private final List<Keys.Chip> topicKeys = new ArrayList<>();
    private final List<Keys.Chip> levelKeys = new ArrayList<>();
    private final Widgets.Button cancel = PlayerParts.key(Assets.Texts.get("common.cancel"), CANCEL, CANCEL_END, 14f);
    private final Widgets.Button start = PlayerParts.key(Assets.Texts.get("practice.choose.start"), Theme.Brand.BLUE,
            Theme.Brand.CYAN, 14f);

    /**
     * @param topic the topic that is chosen now, or {@code null} for all topics
     * @param level the level that is chosen now
     */
    PracticeChooser(Question.Topic topic, Game.Level level) {
        super(Assets.Texts.get("practice.choose.title"), Theme.Brand.CYAN, Theme.Brand.BLUE);
        useBigBand();
        JPanel body = PlayerParts.column();
        body.setBorder(BorderFactory.createEmptyBorder(10, 16, 0, 16));
        // Topic and Level stand in the letters of the band, as the headings of the report cards do.
        body.add(new PlayerParts.BandHeading(Assets.Texts.get("practice.choose.topic")));
        body.add(Box.createVerticalStrut(8));
        JPanel topics = new JPanel(new GridLayout(3, 3, 10, 10));
        topics.setOpaque(false);
        ButtonGroup oneTopic = new ButtonGroup();
        topics.add(topicKey(Assets.Texts.get("practice.allTopics"), topic == null, oneTopic));
        for (Question.Topic each : Question.Topic.values()) {
            // A chosen topic shows in its own color, the color it has on the question cards and in the reports.
            Color own = Theme.topicColor(each);
            Keys.Chip key = new Keys.Chip(Assets.Texts.topic(each), Theme.mix(own, Color.WHITE, 0.72),
                    Theme.mix(own, Color.BLACK, 0.78));
            key.setSelected(each == topic);
            oneTopic.add(key);
            topicKeys.add(key);
            topics.add(key);
        }
        body.add(PlayerParts.leading(topics));
        body.add(Box.createVerticalStrut(18));
        body.add(new PlayerParts.BandHeading(Assets.Texts.get("practice.choose.level")));
        body.add(Box.createVerticalStrut(8));
        JPanel levels = new JPanel(new GridLayout(1, 3, 10, 0));
        levels.setOpaque(false);
        ButtonGroup oneLevel = new ButtonGroup();
        for (Game.Level each : Game.Level.values()) {
            Keys.Chip key = new Keys.Chip(Assets.Texts.level(each), LEVEL_FACES[each.ordinal()],
                    LEVEL_SIDES[each.ordinal()]);
            key.setSelected(each == level);
            oneLevel.add(key);
            levelKeys.add(key);
            levels.add(key);
        }
        body.add(PlayerParts.leading(levels));
        body.add(Box.createVerticalStrut(10));
        body.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get("practice.choose.note"))));
        // Wide enough for the longest topic on a key, in every language.
        body.setPreferredSize(new Dimension(Math.max(720, body.getPreferredSize().width),
                body.getPreferredSize().height));
        add(body, BorderLayout.CENTER);
        JPanel keys = PlayerParts.line(FlowLayout.TRAILING, 10, cancel, start);
        keys.setBorder(BorderFactory.createEmptyBorder(12, 0, 6, 6));
        add(keys, BorderLayout.SOUTH);
    }

    private Keys.Chip topicKey(String name, boolean chosen, ButtonGroup group) {
        Keys.Chip key = new Keys.Chip(name, TOPIC_FACE, TOPIC_SIDE);
        key.setSelected(chosen);
        group.add(key);
        topicKeys.add(key);
        return key;
    }

    /**
     * @return what is chosen on the card now
     */
    Choice choice() {
        Question.Topic topic = null;
        for (int i = 1; i < topicKeys.size(); i++) {
            if (topicKeys.get(i).isSelected()) {
                topic = Question.Topic.values()[i - 1];
            }
        }
        Game.Level level = Game.Level.EASY;
        for (int i = 0; i < levelKeys.size(); i++) {
            if (levelKeys.get(i).isSelected()) {
                level = Game.Level.values()[i];
            }
        }
        return new Choice(topic, level);
    }

    /**
     * @return the keys of the topics, All topics first, then the keys of the levels
     */
    List<AbstractButton> choiceKeys() {
        List<AbstractButton> all = new ArrayList<>(topicKeys);
        all.addAll(levelKeys);
        return all;
    }

    /**
     * Opens the card over a screen and waits until it is closed.
     *
     * @param parent the screen
     * @param topic  the topic that is chosen now, or {@code null} for all topics
     * @param level  the level that is chosen now
     * @return what was chosen, or empty after Cancel
     */
    static Optional<Choice> ask(Component parent, Question.Topic topic, Game.Level level) {
        PracticeChooser card = new PracticeChooser(topic, level);
        JDialog dialog = Popups.dialog(parent, Assets.Texts.get("practice.choose.title"));
        boolean[] started = {false};
        card.cancel.addActionListener(e -> dialog.dispose());
        card.start.addActionListener(e -> {
            started[0] = true;
            dialog.dispose();
        });
        dialog.getRootPane().setDefaultButton(card.start);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(card, BorderLayout.CENTER);
        // Only the card shows: the window around it is clear, so no frame stands behind its round corners.
        // In the middle of the window, whatever size the Practice screen is drawn at.
        Popups.openClear(dialog, content, Widgets.ScreenFit.windowOf(parent));
        return started[0] ? Optional.of(card.choice()) : Optional.empty();
    }
}
