package view;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;

/**
 * The versus card of a tournament game that was played: the two panthers face each other with VS between them, the
 * panthers each of them brought home under it, the crown over the winner, and the keys Game recap and Back to the
 * bracket. It opens over the bracket after every game and from each played game of the bracket.
 */
final class VersusCard extends PlayerParts.BandBox {

    /**
     * One of the two players of the game.
     *
     * @param name  the name
     * @param color the color of the panther
     * @param homes how many panthers the player brought home
     * @param won   {@code true} for the winner
     */
    record Side(String name, Color color, int homes, boolean won) {
    }

    private static final Color OUT = new Color(0xCBD5E1);
    private static final Color RECAP = new Color(0xF97316);

    private final Widgets.Button recap = PlayerParts.key(Assets.Texts.get("over.bar.recap"), RECAP,
            Theme.Brand.GOLD, 14f);
    private final Widgets.Button back = PlayerParts.key(Assets.Texts.get("versus.back"), Theme.Brand.BLUE,
            Theme.Brand.CYAN, 14f);

    /**
     * @param stage        the name of the game, such as Quarter final 1
     * @param first        its first player
     * @param second       its second player
     * @param recapOffered {@code true} if the game can be looked at again with Game recap
     */
    VersusCard(String stage, Side first, Side second, boolean recapOffered) {
        super(stage, Theme.Brand.PINK, Theme.Brand.PURPLE);
        JPanel sides = new JPanel(new GridBagLayout());
        sides.setOpaque(false);
        sides.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.weightx = 1;
        c.weighty = 1;
        c.anchor = GridBagConstraints.CENTER;
        c.gridx = 0;
        sides.add(side(first), c);
        // VS, the score and what the score counts stand in one column in the middle, in the letters of VS.
        JPanel middle = PlayerParts.column();
        // A little lower than the top of the panthers, so the three stand level with their faces.
        middle.add(Box.createVerticalStrut(34));
        middle.add(title(Assets.Texts.get("localCup.vs"), 104f));
        middle.add(Box.createVerticalStrut(4));
        middle.add(title(first.homes() + " : " + second.homes(), 70f));
        middle.add(Box.createVerticalStrut(2));
        middle.add(title(Assets.Texts.get("versus.homes").toUpperCase(Locale.ROOT), 26f));
        c.gridx = 1;
        sides.add(middle, c);
        c.gridx = 2;
        sides.add(side(second), c);
        add(sides, BorderLayout.CENTER);
        JPanel keys = recapOffered ? PlayerParts.line(FlowLayout.CENTER, 10, recap, back)
                : PlayerParts.line(FlowLayout.CENTER, 10, back);
        keys.setBorder(BorderFactory.createEmptyBorder(14, 0, 4, 0));
        add(keys, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(840, 490));
        getAccessibleContext().setAccessibleDescription(first.name() + " " + first.homes() + ", " + second.name()
                + " " + second.homes());
    }

    /**
     * One player: the crown over the winner, the big round panther, the name in its color, and Winner or Out.
     */
    private static JComponent side(Side side) {
        JPanel column = PlayerParts.column();
        JLabel crown = new JLabel(side.won() ? Theme.iconOf("icon_ranking", 64) : null, SwingConstants.CENTER);
        Dimension room = new Dimension(64, 64);
        crown.setPreferredSize(room);
        crown.setMaximumSize(room);
        crown.setAlignmentX(0.5f);
        column.add(crown);
        JComponent panther = new PlayerParts.Avatar(side.color(), 170, side.won());
        panther.setAlignmentX(0.5f);
        panther.setMaximumSize(panther.getPreferredSize());
        column.add(panther);
        column.add(Box.createVerticalStrut(6));
        JLabel name = PlayerParts.comic(side.name(), 42f, side.color());
        name.setAlignmentX(0.5f);
        column.add(name);
        JLabel what = PlayerParts.comic(Assets.Texts.get(side.won() ? "versus.winner" : "versus.out"), 22f,
                side.won() ? Theme.Brand.GOLD : OUT);
        what.setAlignmentX(0.5f);
        column.add(what);
        return column;
    }

    /**
     * The comic title of the game in a room of its own size, so that nothing of it is cut.
     */
    private static JComponent title(String text, float size) {
        JComponent title = new Decor.ComicTitle(text, size);
        FontMetrics fm = title.getFontMetrics(Theme.Fonts.comicFont(size, text));
        Dimension room = new Dimension(fm.stringWidth(text) + (int) (size * 0.9) + 24,
                fm.getAscent() + fm.getDescent() + (int) (size * 0.25) + 8);
        title.setPreferredSize(room);
        title.setMinimumSize(room);
        title.setMaximumSize(room);
        title.setAlignmentX(0.5f);
        return title;
    }

    /**
     * @return the key Back to the bracket
     */
    AbstractButton backKey() {
        return back;
    }

    /**
     * @return the key Game recap
     */
    AbstractButton recapKey() {
        return recap;
    }

    /**
     * Opens the card over a screen and waits until it is closed.
     *
     * @param parent       the screen
     * @param stage        the name of the game
     * @param first        its first player
     * @param second       its second player
     * @param recapOffered {@code true} if Game recap is offered
     * @return {@code true} if Game recap was pressed, {@code false} after Back to the bracket
     */
    static boolean show(Component parent, String stage, Side first, Side second, boolean recapOffered) {
        VersusCard card = new VersusCard(stage, first, second, recapOffered);
        JDialog dialog = Popups.dialog(parent, stage);
        boolean[] wantsRecap = {false};
        card.back.addActionListener(e -> dialog.dispose());
        card.recap.addActionListener(e -> {
            wantsRecap[0] = true;
            dialog.dispose();
        });
        dialog.getRootPane().setDefaultButton(card.back);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 4));
        content.add(card, BorderLayout.CENTER);
        Popups.open(dialog, content, parent);
        return wantsRecap[0];
    }
}
