package view;

import model.Game;
import model.Practice;
import model.Question;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The Practice screen: questions with no board. On top the keys Topic, Level and My questions, under them the ten
 * steps of the round, in the middle the question window, and under it the score with Skip and Next question. Topic
 * and Level open the card {@link PracticeChooser} over the screen.
 */
public final class PracticePanel extends Widgets.Background {

    /**
     * Receives what the player does on the Practice screen.
     */
    public interface Listener {

        /**
         * Back was pressed.
         */
        void practiceLeft();

        /**
         * A topic or a level was picked.
         *
         * @param topic the topic, or {@code null} for all topics
         * @param level the level
         */
        void practiceChosen(Question.Topic topic, Game.Level level);

        /**
         * An answer was pressed.
         *
         * @param choice the number of the answer, from 0
         */
        void practiceAnswered(int choice);

        /**
         * Skip was pressed: another question in place of this one.
         */
        void practiceSkipped();

        /**
         * Next question was pressed after an answer, or New round after the last one.
         */
        void practiceNext();

        /**
         * My questions was pressed.
         */
        void practiceBookChosen();
    }

    /**
     * The parts of the screen the tutorial of Practice shows one after another.
     */
    public enum Part {
        /** The keys Topic, Level and My questions. */
        CHOICES,
        /** The question with its answers. */
        QUESTION,
        /** The check mark, the X, Skip and Next question. */
        SCORE
    }

    /** The ink of the frames, as on the other screens. */
    private static final Color INK = new Color(0x1B1838);
    /** The face, the far end and the side of the Level key at each level: green, yellow and red, as in New Game. */
    private static final Color[][] LEVEL_KEY = {
            {new Color(0x86EFAC), new Color(0x16A34A), new Color(0x14532D)},
            {new Color(0xFDE68A), new Color(0xD97706), new Color(0x78350F)},
            {new Color(0xFCA5A5), new Color(0xEF4444), new Color(0x7F1D1D)}};
    /** The colors of the Topic key while the round asks the questions that were answered wrong. */
    private static final Color[] AGAIN_KEY = {new Color(0xFDA4AF), new Color(0xE11D48), new Color(0x881337)};
    private static final Color[] TOPIC_KEY = {new Color(0xC4B5FD), new Color(0x7C3AED), new Color(0x4C1D95)};
    private static final Color STEP_RIGHT = new Color(0x86EFAC);
    private static final Color STEP_WRONG = new Color(0xFDA4AF);
    private static final Color STEP_NOW = new Color(0xC4B5FD);
    private static final Color STEP_NUMBER = new Color(0xA9A3C6);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final List<Step> steps = new ArrayList<>();
    private final JPanel middle = new JPanel(new GridBagLayout());
    private final JLabel score = new JLabel(" ");
    private final Keys.Push skip = new Keys.Push(Assets.Texts.get("practice.skip"), new Color(0x7DD3FC),
            new Color(0x3B82F6), new Color(0x1D4ED8), 19f);
    private final Keys.Push next = new Keys.Push(Assets.Texts.get("practice.next"), new Color(0xFF8FD8),
            new Color(0xA855F7), new Color(0x6B21A8), 19f);
    private final Tally rightTally = new Tally(true);
    private final Tally wrongTally = new Tally(false);
    private final Keys.Push topicKey = new Keys.Push(" ", TOPIC_KEY[0], TOPIC_KEY[1], TOPIC_KEY[2], 18f);
    private final Keys.Push levelKey = new Keys.Push(" ", LEVEL_KEY[0][0], LEVEL_KEY[0][1], LEVEL_KEY[0][2], 18f);
    private final Keys.Push mineKey = new Keys.Push(Assets.Texts.get("practice.mine").toUpperCase(Locale.ROOT),
            new Color(0x67E8F9), new Color(0x0891B2), new Color(0x164E63), 18f);
    private final JPanel choose = row(12);
    private final JPanel bottom = row(14);
    private Popups.Question.Card card;
    private Question shown;
    private Question.Topic topic;
    private Game.Level level = Game.Level.EASY;
    private Listener listener;

    /** The first line of the screen: Back, the ribbon of My progress and its tabs. */
    private JComponent topLine;
    /** The header card of the screen. */
    private JPanel header;

    /**
     * The header card: the name of the screen with one line under it where reading starts; at the other end the
     * three keys, with the ten steps of the round in the middle under them.
     *
     * @param stepRow the ten steps of the round
     * @return the card
     */
    private JPanel header(JPanel stepRow) {
        JPanel card = ScreenTabs.lowCard();
        JPanel naming = new JPanel();
        naming.setOpaque(false);
        naming.setLayout(new BoxLayout(naming, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        hubName.setOpaque(false);
        hubName.setAlignmentX(start);
        showHubName();
        naming.add(hubName);
        JLabel line = new JLabel(Assets.Texts.get("practice.hubLine"));
        line.setFont(Theme.Fonts.baseFont(14.5f, true));
        line.setForeground(Theme.text());
        // The line starts exactly under the first letter of the name.
        line.setBorder(BorderFactory.createEmptyBorder(9, 15, 0, 15));
        line.setAlignmentX(start);
        naming.add(line);
        JPanel namingHolder = new JPanel(new GridBagLayout());
        namingHolder.setOpaque(false);
        namingHolder.add(naming);
        card.add(namingHolder, BorderLayout.LINE_START);

        JPanel choosing = new JPanel();
        choosing.setOpaque(false);
        choosing.setLayout(new BoxLayout(choosing, BoxLayout.Y_AXIS));
        choose.setAlignmentX(Component.CENTER_ALIGNMENT);
        stepRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        // Room above the keys, so they stand as high as the name, and between the keys and the steps.
        choosing.add(Box.createVerticalStrut(13));
        choosing.add(choose);
        choosing.add(Box.createVerticalStrut(8));
        choosing.add(stepRow);
        choosing.add(Box.createVerticalStrut(3));
        card.add(choosing, BorderLayout.LINE_END);
        return card;
    }

    /** The least height the question card is given, so the keys under it stay in sight in every window. */
    private static final int CARD_LEAST = 160;

    /**
     * @param card the card of a question
     * @return a place for it that asks for the size of the card and can be made lower: then the card is arranged
     *         in the height it needs and drawn smaller as a whole, so nothing of it is cut
     */
    private static JComponent cardPlace(JComponent card) {
        JPanel place = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getPreferredSize() {
                return card.getPreferredSize();
            }

            @Override
            public Dimension getMinimumSize() {
                Dimension full = card.getPreferredSize();
                return new Dimension(full.width, Math.min(full.height, CARD_LEAST));
            }

            @Override
            public Dimension getMaximumSize() {
                return card.getPreferredSize();
            }
        };
        place.setOpaque(false);
        place.add(new FitPane(card), BorderLayout.CENTER);
        return place;
    }

    /** Holds the name of the screen on the header card. */
    private final JPanel hubName = new JPanel(new BorderLayout());
    /** The letters of that name and of the three keys beside it, from the normal size to the smallest. */
    private static final float[] HUB_LETTERS = {28f, 26f, 24f, 22f, 20.5f, 19f};
    private static final float[] KEY_LETTERS = {18f, 17f, 16f, 15f, 14f, 13f};
    private float hubLetters = HUB_LETTERS[0];
    /** The words the header was last fitted for. */
    private String fittedFor = "";

    private void showHubName() {
        hubName.removeAll();
        hubName.add(new Decor.ComicTitle(Assets.Texts.get("practice.hub").toUpperCase(Locale.ROOT), hubLetters));
        hubName.revalidate();
    }

    /**
     * Keeps the header card exactly as wide as the question card. When the words on it are wider (a language with
     * long words, or a topic with a long name on the Topic key), the name of the screen and the three keys get
     * smaller letters, step by step, until the header fits.
     */
    private void fitHeader() {
        if (header == null || middle.getComponentCount() == 0) {
            return;
        }
        int room = middle.getPreferredSize().width;
        String words = topicKey.getText() + "|" + levelKey.getText() + "|" + room;
        if (words.equals(fittedFor)) {
            return;
        }
        fittedFor = words;
        for (int step = 0; step < HUB_LETTERS.length; step++) {
            hubLetters = HUB_LETTERS[step];
            showHubName();
            for (Keys.Push key : List.of(topicKey, levelKey, mineKey)) {
                key.setLetterSize(KEY_LETTERS[step]);
            }
            // Every part of the header measures itself again with the new letters.
            forgetSizes(header);
            if (header.getPreferredSize().width <= room) {
                break;
            }
        }
    }

    private static void forgetSizes(Container part) {
        part.invalidate();
        for (Component child : part.getComponents()) {
            if (child instanceof Container inner) {
                forgetSizes(inner);
            }
        }
    }

    @Override
    public void doLayout() {
        fitHeader();
        super.doLayout();
        // The ribbon starts over the edge of the header card, as it does over the wide header of the other screens.
        if (topLine != null && header != null) {
            ScreenTabs.startRibbonAt(topLine, header);
        }
    }

    /**
     * Builds the screen; {@link #showRound} fills it.
     */
    public PracticePanel() {
        super(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 14, 6, 14));

        // Topic and Level say what is chosen and open the card to choose; My questions opens its page.
        topicKey.setName("practiceTopic");
        levelKey.setName("practiceLevel");
        mineKey.setName("practiceMine");
        choose.add(topicKey);
        choose.add(levelKey);
        choose.add(mineKey);
        topicKey.addActionListener(e -> openChooser());
        levelKey.addActionListener(e -> openChooser());
        mineKey.addActionListener(e -> {
            if (listener != null) {
                listener.practiceBookChosen();
            }
        });

        JPanel stepRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 7, 0));
        stepRow.setOpaque(false);
        for (int i = 1; i <= Practice.STEPS; i++) {
            Step step = new Step(i);
            steps.add(step);
            stepRow.add(step);
        }
        topLine = ScreenTabs.slimTopLine(back, ScreenTabs.Tab.PRACTICE);
        add(topLine, BorderLayout.NORTH);

        middle.setOpaque(false);
        score.setFont(Theme.Fonts.baseFont(13, true));
        score.setForeground(Theme.text());
        bottom.add(rightTally);
        bottom.add(wrongTally);
        bottom.add(Box.createHorizontalStrut(10));
        bottom.add(skip);
        bottom.add(next);

        // The header card, the question card and the keys under it are one group, close to each other. The group
        // is as wide as the question card, so the header card is exactly as wide too.
        JPanel group = new JPanel();
        group.setOpaque(false);
        group.setLayout(new BoxLayout(group, BoxLayout.Y_AXIS));
        header = header(stepRow);
        // The header card and the keys under the question always keep their height. When an answered question
        // with its explanations needs more height than the window has, only the question card gives way: it is
        // drawn smaller as a whole (see showRound), so the header is never squeezed and the keys are never cut.
        JPanel headerPlace = new JPanel(new BorderLayout()) {
            @Override
            public Dimension getMinimumSize() {
                return getPreferredSize();
            }

            @Override
            public Dimension getMaximumSize() {
                return getPreferredSize();
            }
        };
        headerPlace.setOpaque(false);
        headerPlace.add(header, BorderLayout.CENTER);
        group.add(headerPlace);
        group.add(Box.createVerticalStrut(5));
        group.add(middle);
        group.add(Box.createVerticalStrut(6));
        group.add(bottom);
        // The group stands at the top, in the middle of the width: as high as it needs, and never higher than the
        // room under the first line. The header card starts right under the first line, so the tabs stand on its
        // edge.
        JPanel room = new JPanel(null) {
            @Override
            public void doLayout() {
                Dimension wanted = group.getPreferredSize();
                int wide = Math.min(wanted.width, getWidth());
                int high = Math.min(wanted.height, getHeight());
                group.setBounds((getWidth() - wide) / 2, 0, wide, high);
            }

            @Override
            public Dimension getPreferredSize() {
                return group.getPreferredSize();
            }

            @Override
            public Dimension getMinimumSize() {
                return group.getMinimumSize();
            }
        };
        room.setOpaque(false);
        room.add(group);
        add(room, BorderLayout.CENTER);

        back.addActionListener(e -> {
            if (listener != null) {
                listener.practiceLeft();
            }
        });
        skip.addActionListener(e -> {
            if (listener != null) {
                listener.practiceSkipped();
            }
        });
        next.addActionListener(e -> {
            if (listener != null) {
                listener.practiceNext();
            }
        });
    }

    /**
     * Opens the card to choose a topic and a level; Start the round tells the listener what was chosen.
     */
    private void openChooser() {
        PracticeChooser.ask(this, topic, level).ifPresent(choice -> {
            if (listener != null) {
                listener.practiceChosen(choice.topic(), choice.level());
            }
        });
    }

    private static JPanel row(int gap) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, gap, 2));
        row.setOpaque(false);
        return row;
    }

    /**
     * @param listener receives what the player does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows where the round stands: the choice, the steps, the score and the question to answer.
     *
     * @param topic    the chosen topic, or empty for all topics
     * @param level    the chosen level
     * @param marks    how the steps of the round ended so far
     * @param question the question to answer; empty when the round is over or no question fits the choice
     * @param over     {@code true} when the round is over
     */
    public void showRound(Optional<Question.Topic> topic, Game.Level level, List<Practice.Mark> marks,
                          Optional<Question> question, boolean over) {
        this.topic = topic.orElse(null);
        this.level = level;
        String topicName = topic.map(Assets.Texts::topic).orElse(Assets.Texts.get("practice.allTopics"));
        topicKey.setText(Assets.Texts.get("practice.topicKey", topicName).toUpperCase(Locale.ROOT));
        topicKey.setColors(TOPIC_KEY[0], TOPIC_KEY[1], TOPIC_KEY[2]);
        levelKey.setText(Assets.Texts.get("practice.levelKey", Assets.Texts.level(level)).toUpperCase(Locale.ROOT));
        Color[] tone = LEVEL_KEY[level.ordinal()];
        levelKey.setColors(tone[0], tone[1], tone[2]);
        levelKey.setVisible(true);
        choose.revalidate();
        showMarks(marks, question.isPresent());
        middle.removeAll();
        card = null;
        shown = question.orElse(null);
        if (question.isPresent()) {
            String line = Assets.Texts.get("practice.who", Math.min(marks.size() + 1, Practice.STEPS), Practice.STEPS);
            card = new Popups.Question.Card(this, shown, line, choice -> {
                if (listener != null) {
                    listener.practiceAnswered(choice);
                }
            });
            // The card fills its place; where the place is lower than the card needs, the card is drawn smaller.
            GridBagConstraints whole = new GridBagConstraints();
            whole.fill = GridBagConstraints.BOTH;
            whole.weightx = 1;
            whole.weighty = 1;
            middle.add(cardPlace(card), whole);
        } else {
            middle.add(new Note(over ? Assets.Texts.get("practice.over") : null, over
                    ? Assets.Texts.get("practice.overLine", right(marks), Practice.STEPS)
                    : Assets.Texts.get("practice.none")));
        }
        skip.setEnabled(question.isPresent());
        next.setText(Assets.Texts.get(over ? "practice.newRound" : "practice.next"));
        next.setEnabled(over);
        middle.revalidate();
        middle.repaint();
    }

    /**
     * Shows the answer that was given to the question on screen: right or wrong, and why.
     *
     * @param chosen the number of the chosen answer
     * @param marks  how the steps of the round ended, this answer included
     */
    public void showAnswer(int chosen, List<Practice.Mark> marks) {
        if (card == null || shown == null) {
            return;
        }
        boolean right = chosen == shown.correctIndex();
        card.reveal(shown, chosen, Assets.Texts.get(right ? "practice.answeredRight" : "practice.answeredWrong"));
        showMarks(marks, false);
        skip.setEnabled(false);
        next.setEnabled(true);
        next.requestFocusInWindow();
        middle.revalidate();
    }

    private static int right(List<Practice.Mark> marks) {
        return (int) marks.stream().filter(m -> m == Practice.Mark.RIGHT).count();
    }

    private void showMarks(List<Practice.Mark> marks, boolean waiting) {
        for (int i = 0; i < steps.size(); i++) {
            steps.get(i).show(i < marks.size() ? marks.get(i) : null, waiting && i == marks.size());
        }
        int right = right(marks);
        score.setText(Assets.Texts.get("practice.score", right, marks.size() - right));
        rightTally.show(right);
        wrongTally.show(marks.size() - right);
        rightTally.getAccessibleContext().setAccessibleName(score.getText());
    }

    /**
     * @return the line with the score, as it is written
     */
    String scoreText() {
        return score.getText();
    }

    /**
     * @return what each step shows: a check, a cross, or its number
     */
    List<String> stepTexts() {
        return steps.stream().map(Step::text).toList();
    }

    /**
     * @return the question window in the middle, or {@code null} when there is none
     */
    Popups.Question.Card card() {
        return card;
    }

    /**
     * @return the header card with the name of the screen, its three keys and the steps of the round
     */
    JComponent headerCard() {
        return header;
    }

    /**
     * @return the Skip key
     */
    JButton skipKey() {
        return skip;
    }

    /**
     * @return the Next question key
     */
    JButton nextKey() {
        return next;
    }

    /**
     * Shows that the round asks only the questions that were answered wrong: the Topic key says so in red, and the
     * Level key leaves, because these questions are of every level. Called after {@link #showRound}.
     */
    public void showAgainRound() {
        topicKey.setText(Assets.Texts.get("practice.book.wrong").toUpperCase(Locale.ROOT));
        topicKey.setColors(AGAIN_KEY[0], AGAIN_KEY[1], AGAIN_KEY[2]);
        levelKey.setVisible(false);
        choose.revalidate();
    }

    /**
     * Puts the light of a tutorial on a part of this screen and its card beside it.
     *
     * @param tutorial the tutorial card
     * @param step     the number of the step, from 1
     * @param count    how many steps there are
     * @param title    the title of the step
     * @param text     what the step says
     * @param part     the part of the screen the step is about
     */
    public void spotlight(TutorialCard tutorial, int step, int count, String title, String text, Part part) {
        JComponent on = switch (part) {
            case CHOICES -> choose;
            case QUESTION -> card != null ? card.questionBox() : middle;
            case SCORE -> bottom;
        };
        tutorial.show(step, count, title, text, on, new Rectangle(0, 0, on.getWidth(), on.getHeight()));
    }

    /**
     * @return the keys Topic, Level and My questions, in this order
     */
    List<AbstractButton> choiceKeys() {
        return List.of(topicKey, levelKey, mineKey);
    }


    /**
     * One step of the round: a round mark with a check when it was answered right, a cross when wrong, and its number
     * otherwise; the step of the question on screen is purple.
     */
    private static final class Step extends JComponent {

        private final int number;
        private Practice.Mark mark;
        private boolean now;

        Step(int number) {
            this.number = number;
        }

        void show(Practice.Mark mark, boolean now) {
            this.mark = mark;
            this.now = now;
            repaint();
        }

        String text() {
            return mark == Practice.Mark.RIGHT ? "✓" : mark == Practice.Mark.WRONG ? "✗" : Integer.toString(number);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(34, 36);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(0, 2, 34, 34));
            g2.setColor(mark == Practice.Mark.RIGHT ? STEP_RIGHT : mark == Practice.Mark.WRONG ? STEP_WRONG
                    : now ? STEP_NOW : Popups.Question.face());
            g2.fill(new Ellipse2D.Double(1.25, 1.25, 31.5, 31.5));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(new Ellipse2D.Double(1.25, 1.25, 31.5, 31.5));
            g2.setColor(mark != null || now ? INK : STEP_NUMBER);
            if (mark == null) {
                g2.setFont(Theme.Fonts.comicFont(16f));
                FontMetrics fm = g2.getFontMetrics();
                String text = Integer.toString(number);
                g2.drawString(text, (34 - fm.stringWidth(text)) / 2f, 18 + (fm.getAscent() - fm.getDescent()) / 2f);
            } else if (mark == Practice.Mark.RIGHT) {
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.geom.Path2D check = new java.awt.geom.Path2D.Double();
                check.moveTo(10.5, 17.5);
                check.lineTo(15, 22);
                check.lineTo(23.5, 12.5);
                g2.draw(check);
            } else {
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new java.awt.geom.Line2D.Double(12, 12, 22, 22));
                g2.draw(new java.awt.geom.Line2D.Double(22, 12, 12, 22));
            }
            g2.dispose();
        }
    }

    /**
     * How many answers of the round were right, or wrong: a round badge with a check mark or an X, and the number
     * beside it in comic letters.
     */
    private static final class Tally extends JComponent {

        private final boolean right;
        private int count;

        Tally(boolean right) {
            this.right = right;
            setPreferredSize(new Dimension(74, 36));
        }

        void show(int count) {
            this.count = count;
            repaint();
        }

        /** A screen reader gets the badge as a label; the panel gives it the whole score as its name. */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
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

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(INK);
            g2.fillOval(1, 3, 32, 32);
            g2.setColor(right ? new Color(0x22C55E) : new Color(0xF43F5E));
            g2.fillOval(0, 1, 32, 32);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(0, 1, 32, 32);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (right) {
                g2.drawPolyline(new int[]{9, 14, 23}, new int[]{17, 23, 11}, 3);
            } else {
                g2.drawLine(10, 11, 22, 23);
                g2.drawLine(22, 11, 10, 23);
            }
            Theme.Comic.outlinedText(g2, String.valueOf(count), Theme.Fonts.comicFont(24f, "0"), 54, 27, Color.WHITE,
                    2.2f);
            g2.dispose();
        }
    }

    /**
     * What stands in the middle when there is no question: the end of a round, or a choice without questions.
     */
    private static final class Note extends JPanel {

        Note(String shout, String line) {
            super(new GridBagLayout());
            setOpaque(false);
            JPanel box = new Popups.Question.NeonBox(new GridBagLayout());
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.insets = new Insets(18, 40, 6, 40);
            if (shout != null) {
                box.add(new Decor.Ribbon(shout.toUpperCase(Locale.ROOT), 26f), c);
                c.gridy++;
            }
            c.insets = new Insets(8, 40, 22, 40);
            JLabel text = new JLabel(line);
            text.setFont(Theme.Fonts.baseFont(19, true));
            text.setForeground(Color.WHITE);
            box.add(text, c);
            add(box);
        }
    }
}
