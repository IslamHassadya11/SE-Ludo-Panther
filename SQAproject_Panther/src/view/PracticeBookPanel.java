package view;

import model.PracticeBook;
import model.Question;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * My questions: the page behind the My questions key of Practice. At the start every topic with how many of its
 * practice questions were met and how many were answered right, and a key to practice the topic; beside them the
 * questions that were answered wrong last time, four on a page, with Practice these again.
 */
public final class PracticeBookPanel extends Widgets.Background {

    /**
     * Receives what the player does on My questions.
     */
    public interface Listener {

        /**
         * Back was pressed.
         */
        void bookLeft();

        /**
         * Practice of a topic was pressed.
         *
         * @param topic the topic
         */
        void bookTopicChosen(Question.Topic topic);

        /**
         * Practice these again was pressed.
         */
        void bookAgainChosen();
    }

    /** How many wrong questions one page shows. */
    static final int WRONG_ON_PAGE = 4;
    private static final Color GREEN = new Color(0x34D399);
    private static final Color ORANGE = new Color(0xF97316);
    /** One color for every topic, in the order of the topics. */
    private static final Color[] TOPIC_COLORS = {GREEN, Theme.Brand.BLUE, Theme.Brand.PINK, Theme.Brand.GOLD,
            Theme.Brand.PURPLE, Theme.Brand.CYAN, Theme.Brand.RED, ORANGE};
    private static final Color WRONG_TEXT = new Color(0xFCA5A5);
    /** The size of the letters of a PRACTICE key beside a topic name that is too long for its tile. */
    private static final float SMALL_KEY = 12f;
    /** Extra room between the two lines of a wrong question, in pixels. */
    private static final int LINE_ROOM = 5;
    private static final Color WRONG_BOX = new Color(255, 77, 109, 190);
    private static final Color WRONG_PANTHER = new Color(0xFF4D6D);
    private static final Color RIGHT_NUMBER = new Color(0x4ADE80);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final JPanel content = new JPanel(new BorderLayout(16, 0));
    private final List<Widgets.Button> topicKeys = new ArrayList<>();
    private final Widgets.Button again = PlayerParts.key(Assets.Texts.get("practice.book.practiceAgain"),
            Theme.Brand.RED, Theme.Brand.PINK, 14f);
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JPanel wrongList = new JPanel(new GridLayout(WRONG_ON_PAGE, 1, 0, 8));
    private List<Question> wrong = List.of();
    private Listener listener;

    /**
     * Builds the page; {@link #show} fills it.
     */
    public PracticeBookPanel() {
        super(new GridBagLayout());
        content.setOpaque(false);
        wrongList.setOpaque(false);
        pager.tint(Keys.dark() ? WRONG_TEXT : PlayerParts.onPaper(WRONG_TEXT));
        pager.setOnTurn(this::showWrongPage);
        back.addActionListener(e -> {
            if (listener != null) {
                listener.bookLeft();
            }
        });
        again.addActionListener(e -> {
            if (listener != null) {
                listener.bookAgainChosen();
            }
        });
        show(List.of(), List.of());
    }

    /**
     * @param listener receives what the player does here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the book.
     *
     * @param topics        how the player stands in every topic
     * @param answeredWrong the questions that were answered wrong last time
     */
    public void show(List<PracticeBook.TopicCount> topics, List<Question> answeredWrong) {
        wrong = List.copyOf(answeredWrong);
        content.removeAll();
        topicKeys.clear();
        content.add(topicsBox(topics), BorderLayout.CENTER);
        content.add(wrongBox(), BorderLayout.LINE_END);
        // Room between the ribbon of the page and the two boxes.
        content.setBorder(BorderFactory.createEmptyBorder(PlayerParts.UNDER_RIBBON, 0, 0, 0));
        content.setPreferredSize(new Dimension(1220, 524));
        PlayerParts.page(this, back, Assets.Texts.get("practice.book.title"), content);
        pager.setPages(Math.max(1, (wrong.size() + WRONG_ON_PAGE - 1) / WRONG_ON_PAGE));
        pager.toFirst();
        showWrongPage();
        revalidate();
        repaint();
    }

    private JComponent topicsBox(List<PracticeBook.TopicCount> topics) {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("practice.book.topics"), Theme.Brand.CYAN,
                Theme.Brand.BLUE);
        JPanel grid = new JPanel(new GridLayout(0, 2, 12, 10));
        grid.setOpaque(false);
        grid.setBorder(BorderFactory.createEmptyBorder(6, 2, 4, 2));
        for (PracticeBook.TopicCount count : topics) {
            grid.add(topicTile(count, TOPIC_COLORS[count.topic().ordinal() % TOPIC_COLORS.length]));
        }
        box.add(grid, BorderLayout.CENTER);
        return box;
    }

    /**
     * One topic: its name in the middle, the bar of the questions met, the two numbers, and its Practice key.
     */
    private JComponent topicTile(PracticeBook.TopicCount count, Color color) {
        PlayerParts.SoftBox tile = new PlayerParts.SoftBox(null, color, false);
        tile.setLayout(new BorderLayout(12, 0));
        tile.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
        JPanel text = PlayerParts.column();
        JLabel name = PlayerParts.comic(Assets.Texts.topic(count.topic()), 20f, color);
        text.add(PlayerParts.centered(name));
        PlayerParts.Bar bar = new PlayerParts.Bar(color, color, 9);
        bar.setShare(count.share());
        text.add(Box.createVerticalStrut(8));
        text.add(PlayerParts.leading(bar));
        text.add(Box.createVerticalStrut(7));
        JPanel counts = PlayerParts.line(FlowLayout.CENTER, 5,
                PlayerParts.comic(Assets.Texts.get("practice.book.met", count.met(), count.all()), 15f, Color.WHITE),
                PlayerParts.muted(Assets.Texts.get("practice.book.metWord")),
                (JComponent) Box.createHorizontalStrut(8),
                PlayerParts.comic(String.valueOf(count.right()), 15f, RIGHT_NUMBER),
                PlayerParts.muted(Assets.Texts.get("practice.book.rightWord")));
        text.add(PlayerParts.centered(counts));
        tile.add(middle(text), BorderLayout.CENTER);
        Widgets.Button practice = PlayerParts.key(Assets.Texts.get("practice.book.practice"), color, color, 14f);
        // In a language with long words the name and the counts get smaller letters until they fit beside the key.
        tile.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                java.awt.Insets in = tile.getInsets();
                int room = tile.getWidth() - in.left - in.right - 12 - practice.getPreferredSize().width;
                if (room > 0 && (name.getPreferredSize().width > room || counts.getPreferredSize().width > room)) {
                    PlayerParts.shrinkToFit(name, room);
                    PlayerParts.shrinkToFit(counts, room);
                    if (name.getPreferredSize().width > room && practice.getFont().getSize2D() > SMALL_KEY) {
                        // The longest names need more room still: the key gets smaller letters as well.
                        practice.setFont(practice.getFont().deriveFont(SMALL_KEY));
                    }
                    tile.revalidate();
                }
            }
        });
        practice.setEnabled(count.all() > 0);
        practice.addActionListener(e -> {
            if (listener != null) {
                listener.bookTopicChosen(count.topic());
            }
        });
        topicKeys.add(practice);
        JPanel hold = new JPanel(new GridBagLayout());
        hold.setOpaque(false);
        hold.add(practice);
        tile.add(hold, BorderLayout.LINE_END);
        return tile;
    }

    private JComponent wrongBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("practice.book.wrong"), Theme.Brand.RED,
                Theme.Brand.PINK);
        // The gaps around the list are small, so each question has the height of its two spaced lines.
        JPanel body = new JPanel(new BorderLayout(0, 6));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(6, 8, 2, 8));
        JPanel hello = new JPanel(new BorderLayout(12, 0));
        hello.setOpaque(false);
        JPanel panther = new JPanel(new GridBagLayout());
        panther.setOpaque(false);
        panther.add(new PlayerParts.Avatar(WRONG_PANTHER, 58, true));
        hello.add(panther, BorderLayout.LINE_START);
        JPanel say = PlayerParts.column();
        say.add(PlayerParts.leading(PlayerParts.comic(Assets.Texts.get("practice.book.again"), 22f, WRONG_TEXT)));
        say.add(Box.createVerticalStrut(3));
        say.add(PlayerParts.leading(PlayerParts.muted(Assets.Texts.get(wrong.isEmpty() ? "practice.book.noneWrong"
                : "practice.book.againLine"))));
        hello.add(middle(say), BorderLayout.CENTER);
        body.add(hello, BorderLayout.NORTH);
        body.add(wrongList, BorderLayout.CENTER);
        body.add(PlayerParts.line(FlowLayout.CENTER, 0, pager), BorderLayout.SOUTH);
        box.add(body, BorderLayout.CENTER);
        JPanel keys = PlayerParts.line(FlowLayout.CENTER, 10, again);
        keys.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        box.add(keys, BorderLayout.SOUTH);
        again.setEnabled(!wrong.isEmpty());
        box.setPreferredSize(new Dimension(430, 514 - PlayerParts.UNDER_RIBBON));
        return box;
    }

    /**
     * Fills the list with the wrong questions of the page the pager shows; a page with fewer questions keeps the
     * places of the others empty, so the questions never change their size.
     */
    private void showWrongPage() {
        wrongList.removeAll();
        int first = pager.page() * WRONG_ON_PAGE;
        for (int i = first; i < first + WRONG_ON_PAGE; i++) {
            if (i >= wrong.size()) {
                JPanel empty = new JPanel();
                empty.setOpaque(false);
                wrongList.add(empty);
                continue;
            }
            Question question = Assets.Texts.question(wrong.get(i));
            PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, WRONG_BOX, false);
            box.setLayout(new BorderLayout());
            box.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
            JPanel in = PlayerParts.column();
            JPanel first1 = new JPanel(new BorderLayout());
            first1.setOpaque(false);
            first1.add(PlayerParts.comic(Assets.Texts.get("practice.book.question", i + 1), 16f, WRONG_TEXT),
                    BorderLayout.LINE_START);
            JPanel tagHold = new JPanel(new GridBagLayout());
            tagHold.setOpaque(false);
            tagHold.add(PlayerParts.tag(Assets.Texts.topic(question.topic()).toUpperCase(Locale.ROOT), WRONG_TEXT));
            first1.add(tagHold, BorderLayout.LINE_END);
            in.add(PlayerParts.leading(first1));
            in.add(Box.createVerticalStrut(3));
            // The two lines of the question stand a little apart, so they read easily.
            in.add(new PlayerParts.TwoLines(question.text(), 12.5f, Theme.text()).spaced(LINE_ROOM));
            box.add(middle(in), BorderLayout.CENTER);
            wrongList.add(box);
        }
        Assets.Texts.applyOrientation(wrongList);
        wrongList.revalidate();
        wrongList.repaint();
    }

    private static JPanel middle(JComponent part) {
        JPanel hold = new JPanel(new GridBagLayout());
        hold.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        hold.add(part, c);
        return hold;
    }

    /**
     * @return the Practice keys of the topics, in the order of the topics
     */
    List<Widgets.Button> topicKeys() {
        return List.copyOf(topicKeys);
    }

    /**
     * @return the key Practice these again
     */
    Widgets.Button againKey() {
        return again;
    }
}
