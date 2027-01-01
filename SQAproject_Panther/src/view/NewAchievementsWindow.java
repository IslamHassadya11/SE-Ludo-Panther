package view;

import model.Achievements;
import model.Player;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Locale;

/**
 * NEW ACHIEVEMENTS!, the window that opens on the game-over screen when players unlocked achievements in the match
 * that just ended (F24). The title is on our ribbon; under it one line for each achievement: the player's panther and
 * name in the color the player played, a line in the colors of the ribbon, the achievement in its own color with what
 * it is for, and a Today tag in the colors of the ribbon. More than three lines scroll with our ribbon scroll bar.
 * CLOSE closes it. The window only shows what it is given.
 */
public final class NewAchievementsWindow extends JDialog {

    /** How many lines are seen at once; more lines scroll. */
    static final int LINES_SEEN = 3;
    /** The height of one line, and the room between two lines. */
    private static final int LINE_HEIGHT = 74;
    private static final int GAP = 12;
    /** The colors of our ribbon, from one end to the other. */
    static final Color[] RIBBON = {new Color(0xFF4FB8), new Color(0x8B5CF6), new Color(0x2CE5FF)};

    /**
     * One achievement of one player.
     *
     * @param name        the player's name
     * @param color       the color the player played
     * @param achievement what was unlocked
     */
    public record Line(String name, Player.Color color, Achievements.Achievement achievement) {
    }

    /**
     * @param owner the window of the game
     * @param lines the achievements unlocked in the match, in the order of the players
     */
    private NewAchievementsWindow(Window owner, List<Line> lines) {
        super(owner, Assets.Texts.get("achievements.new"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        Keys.StripedCard content = new Keys.StripedCard(new BorderLayout(0, 16), true, false, new Insets(14, 30, 24, 30));
        JComponent title = new Decor.RibbonTitle(Assets.Texts.get("achievements.new").toUpperCase(Locale.ROOT), 30f,
                null);
        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        top.setOpaque(false);
        top.add(title);
        content.add(top, BorderLayout.NORTH);
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.PAGE_AXIS));
        for (int i = 0; i < lines.size(); i++) {
            list.add(new LineCard(lines.get(i)));
            if (i < lines.size() - 1) {
                list.add(Box.createVerticalStrut(GAP));
            }
        }
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(list, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(LINE_HEIGHT / 2);
        Decor.RibbonScrollBar.on(scroll);
        int seen = Math.min(LINES_SEEN, lines.size());
        boolean scrolls = lines.size() > LINES_SEEN;
        scroll.setPreferredSize(new Dimension(660 + (scrolls ? Decor.RibbonScrollBar.WIDTH + 6 : 0),
                seen * LINE_HEIGHT + (seen - 1) * GAP + (scrolls ? LINE_HEIGHT / 2 : 0)));
        content.add(scroll, BorderLayout.CENTER);
        Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT), Theme.Brand.CYAN,
                Theme.Brand.BLUE, new Color(0x1D4ED8), 22f);
        close.addActionListener(e -> dispose());
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        keys.setOpaque(false);
        keys.add(close);
        content.add(keys, BorderLayout.SOUTH);
        content.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        content.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        JPanel back = new JPanel(new BorderLayout());
        back.setBackground(Theme.surface());
        back.add(content);
        setContentPane(back);
        Assets.Texts.applyOrientation(this);
        pack();
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /**
     * Opens NEW ACHIEVEMENTS! over the game-over screen, which is dimmed meanwhile, and waits until it is closed.
     *
     * @param parent a component of the game-over screen
     * @param lines  the achievements unlocked in the match; nothing opens if there are none
     */
    public static void show(Component parent, List<Line> lines) {
        if (lines.isEmpty()) {
            return;
        }
        ImportDialog.showDimmed(parent, new NewAchievementsWindow(Widgets.ScreenFit.windowOf(parent), lines));
    }

    /**
     * @return the colors of our ribbon as a paint across a width
     */
    static LinearGradientPaint ribbonPaint(float x0, float y0, float x1, float y1) {
        return new LinearGradientPaint(x0, y0, x1, y1, new float[]{0f, 0.5f, 1f}, RIBBON);
    }

    /**
     * One line: the player's panther and name, the line in the ribbon's colors, the achievement and the Today tag.
     */
    private static final class LineCard extends JPanel {

        LineCard(Line line) {
            super(new BorderLayout(16, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
            Color played = Theme.colorOf(line.color());
            // The player: the panther in the color played and the name in that color, in the middle of its room.
            JPanel who = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
            who.setOpaque(false);
            JComponent panther = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, Math.min(getWidth(),
                            getHeight()) - 2, played, 0.5);
                    g2.dispose();
                }
            };
            panther.setPreferredSize(new Dimension(50, 50));
            JLabel name = new JLabel(line.name().toUpperCase(Locale.ROOT));
            name.setFont(Theme.Fonts.comicFont(26f, line.name()));
            name.setForeground(Keys.dark() ? Theme.mix(played, Color.WHITE, 0.75) : Theme.mix(played, Color.BLACK, 0.8));
            who.add(panther);
            who.add(name);
            JPanel left = new JPanel(new BorderLayout(16, 0));
            left.setOpaque(false);
            who.setPreferredSize(new Dimension(190, 54));
            left.add(who, BorderLayout.CENTER);
            JComponent divider = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setPaint(ribbonPaint(0, 2, 0, getHeight() - 2));
                    g2.fill(new RoundRectangle2D.Double(0, 2, getWidth(), getHeight() - 4, 4, 4));
                    g2.dispose();
                }
            };
            divider.setPreferredSize(new Dimension(4, 46));
            left.add(divider, BorderLayout.LINE_END);
            add(left, BorderLayout.LINE_START);
            // The achievement in its own color, with what it is for.
            int index = line.achievement().ordinal();
            JPanel what = new JPanel();
            what.setOpaque(false);
            what.setLayout(new BoxLayout(what, BoxLayout.PAGE_AXIS));
            JLabel achievement = new JLabel(Assets.Texts.get("achievement." + line.achievement().name())
                    .toUpperCase(Locale.ROOT));
            achievement.setFont(Theme.Fonts.comicFont(23f, achievement.getText()));
            Color accent = AchievementsPage.accent(index);
            achievement.setForeground(Keys.dark() ? Theme.mix(accent, Color.WHITE, 0.7) : accent);
            JLabel forWhat = new JLabel(Assets.Texts.get("achievement." + line.achievement().name() + ".text"));
            forWhat.setFont(Theme.Fonts.baseFont(14, false));
            forWhat.setForeground(Theme.text());
            what.add(Box.createVerticalGlue());
            what.add(achievement);
            what.add(Box.createVerticalStrut(3));
            what.add(forWhat);
            what.add(Box.createVerticalGlue());
            add(what, BorderLayout.CENTER);
            JPanel tagBox = new JPanel(new GridBagLayout());
            tagBox.setOpaque(false);
            tagBox.add(new TodayTag());
            add(tagBox, BorderLayout.LINE_END);
            setPreferredSize(new Dimension(660, LINE_HEIGHT));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, LINE_HEIGHT));
            getAccessibleContext().setAccessibleName(line.name() + ": " + achievement.getText());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D card = new RoundRectangle2D.Double(1, 1, getWidth() - 3, getHeight() - 3, 18, 18);
            g2.setColor(Keys.dark() ? new Color(0x2C2A48) : Color.WHITE);
            g2.fill(card);
            g2.setColor(Keys.dark() ? new Color(0x45416B) : new Color(0xECE8F7));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(card);
            g2.dispose();
        }
    }

    /**
     * The Today tag: white letters on the colors of our ribbon.
     */
    private static final class TodayTag extends JPanel {

        private final String text = Assets.Texts.get("achievements.today");

        TodayTag() {
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(13, true));
            setPreferredSize(new Dimension(getFontMetrics(getFont()).stringWidth(text) + 26, 26));
            getAccessibleContext().setAccessibleName(text);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setPaint(ribbonPaint(0, 0, getWidth(), 0));
            g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            float x = (getWidth() - fm.stringWidth(text)) / 2f;
            float y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2f;
            g2.setColor(new Color(0x3B1D6E));
            g2.drawString(text, x + 1, y + 1);
            g2.setColor(Color.WHITE);
            g2.drawString(text, x, y);
            g2.dispose();
        }
    }
}
