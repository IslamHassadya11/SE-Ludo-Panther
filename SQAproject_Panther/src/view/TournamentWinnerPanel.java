package view;

import model.Tournament;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tournament winner: the screen after the final of a tournament at this computer. The champion stands at the start
 * with the crown; beside it The road to the crown, one line for every game the champion won on the way, with the
 * panthers each side brought home; under them the numbers of the tournament and the keys See the bracket, New
 * tournament and Main Menu.
 */
public final class TournamentWinnerPanel extends Widgets.Background {

    /**
     * Receives what the players do on the screen.
     */
    public interface Listener {

        /** See the bracket, or Back, was pressed. */
        void winnerBracketChosen();

        /** New tournament was pressed. */
        void winnerNewChosen();

        /** Main Menu was pressed. */
        void winnerMenuChosen();
    }

    /** The colors of the four tiles of facts under the road. */
    private static final Color PLAYERS = new Color(0xC4B5FD);
    private static final Color LEVEL = new Color(0xFDE047);
    private static final Color GAMES = new Color(0x67E8F9);
    private static final Color QUIT = new Color(0x86EFAC);
    /** How high a tile of facts is, and how wide its words can be. */
    private static final int TILE_HIGH = 58;
    private static final int TILE_ROOM = 136;

    private static final Color ORANGE = new Color(0xF97316);
    private static final Color GREEN = new Color(0x34D399);
    private static final Color ROW = new Color(0xFBBF24);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.Button bracket = PlayerParts.key(Assets.Texts.get("winner.bracket"), Theme.Brand.PURPLE,
            Theme.Brand.BLUE, 14f);
    private final Widgets.Button again = PlayerParts.key(Assets.Texts.get("winner.again"), GREEN, Theme.Brand.CYAN,
            14f);
    private final Widgets.Button menu = PlayerParts.key(Assets.Texts.get("over.bar.menu"), Theme.Brand.PINK,
            Theme.Brand.PURPLE, 14f);
    private Listener listener;
    private List<String> roadLines = List.of();

    /**
     * Builds the screen; {@link #show} fills it.
     */
    public TournamentWinnerPanel() {
        super(new GridBagLayout());
        back.addActionListener(e -> tell(Listener::winnerBracketChosen));
        bracket.addActionListener(e -> tell(Listener::winnerBracketChosen));
        again.addActionListener(e -> tell(Listener::winnerNewChosen));
        menu.addActionListener(e -> tell(Listener::winnerMenuChosen));
        bracket.setName("winnerBracket");
        again.setName("winnerAgain");
        menu.setName("winnerMenu");
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    /**
     * @param listener receives what the players do here
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the champion of a tournament and the road to the crown.
     *
     * @param now the tournament; its final has a winner
     */
    public void show(Tournament.Snapshot now) {
        Tournament.Bout last = now.bouts().get(Tournament.FINAL);
        int who = last.winner();
        Tournament.Entrant champion = now.entrants().get(who);
        Color color = new Color(champion.color());

        JPanel hero = PlayerParts.column();
        JLabel crown = new JLabel(Theme.iconOf("icon_ranking", 72), SwingConstants.CENTER);
        crown.setAlignmentX(0.5f);
        hero.add(crown);
        JComponent panther = new PlayerParts.Avatar(color, 200, true);
        panther.setAlignmentX(0.5f);
        panther.setMaximumSize(panther.getPreferredSize());
        hero.add(panther);
        hero.add(Box.createVerticalStrut(6));
        JLabel name = PlayerParts.comic(champion.name(), 44f, color);
        name.setAlignmentX(0.5f);
        hero.add(name);
        JLabel wins = PlayerParts.comic(Assets.Texts.get("winner.wins"), 22f, Theme.Brand.GOLD);
        wins.setAlignmentX(0.5f);
        hero.add(wins);
        JPanel heroHold = new JPanel(new GridBagLayout());
        heroHold.setOpaque(false);
        heroHold.add(hero);

        PlayerParts.BandBox road = new PlayerParts.BandBox(Assets.Texts.get("winner.road"), Theme.Brand.GOLD, ORANGE);
        JPanel rows = PlayerParts.column();
        rows.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        List<String> lines = new ArrayList<>();
        int games = 0;
        for (int bout = 0; bout < Tournament.BOUTS; bout++) {
            Tournament.Bout game = now.bouts().get(bout);
            if (game.a() != Tournament.NOBODY && game.b() != Tournament.NOBODY) {
                games++;
            }
            if (game.winner() != who || game.state() != Tournament.BoutState.DONE) {
                continue;
            }
            boolean first = game.a() == who;
            int other = first ? game.b() : game.a();
            if (other == Tournament.NOBODY) {
                // A round the champion passed without a game is no step of the road.
                continue;
            }
            String stage = TournamentPanel.roundName(bout);
            rows.add(PlayerParts.leading(roadRow(stage, champion, first ? game.homeA() : game.homeB(),
                    other == Tournament.NOBODY ? null : now.entrants().get(other),
                    first ? game.homeB() : game.homeA())));
            rows.add(Box.createVerticalStrut(8));
            lines.add(stage + ": " + champion.name() + " " + (first ? game.homeA() : game.homeB()) + " - "
                    + (other == Tournament.NOBODY ? Assets.Texts.get("winner.freePass")
                    : (first ? game.homeB() : game.homeA()) + " " + now.entrants().get(other).name()));
        }
        roadLines = List.copyOf(lines);
        List<String> gone = now.entrants().stream().filter(Tournament.Entrant::left).map(Tournament.Entrant::name)
                .toList();
        // The facts of the tournament as four tiles: the players, the level, the games, and who quit.
        JPanel facts = new JPanel(new GridLayout(1, 4, 8, 0));
        facts.setOpaque(false);
        facts.setName("winnerFacts");
        facts.add(numberTile(String.valueOf(now.entrants().size()), Assets.Texts.get("winner.players"), PLAYERS));
        facts.add(levelTile(Assets.Texts.level(now.level())));
        facts.add(numberTile(String.valueOf(games), Assets.Texts.get(games == 1 ? "winner.gameOne"
                : "winner.games"), GAMES));
        facts.add(gone.isEmpty() ? wordsTile(Assets.Texts.get("winner.nobodyQuit"), QUIT)
                : numberTile(String.valueOf(gone.size()), Assets.Texts.get("winner.quit") + ": "
                + String.join(", ", gone), QUIT));
        facts.getAccessibleContext().setAccessibleName(Assets.Texts.get("winner.line", now.entrants().size(),
                Assets.Texts.level(now.level()), games, gone.isEmpty() ? Assets.Texts.get("winner.nobody")
                        : String.join(", ", gone)));
        facts.setPreferredSize(new Dimension(440, TILE_HIGH));
        facts.setMaximumSize(new Dimension(Integer.MAX_VALUE, TILE_HIGH));
        facts.setAlignmentX(0f);
        rows.add(facts);
        road.add(rows, BorderLayout.CENTER);
        JPanel keys = PlayerParts.line(FlowLayout.TRAILING, 10, bracket, again, menu);
        keys.setBorder(BorderFactory.createEmptyBorder(12, 0, 6, 6));
        road.add(keys, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout(18, 0));
        content.setOpaque(false);
        content.add(heroHold, BorderLayout.LINE_START);
        content.add(road, BorderLayout.CENTER);
        // Room between the ribbon of the page and the champion with the road to the crown.
        content.setBorder(BorderFactory.createEmptyBorder(PlayerParts.UNDER_RIBBON, 0, 0, 0));
        content.setPreferredSize(new Dimension(880, Math.max(400, content.getPreferredSize().height)));
        PlayerParts.page(this, back, Assets.Texts.get("winner.title"), content);
        revalidate();
        repaint();
    }

    /**
     * @param color the color of a tile
     * @return an empty tile in that color: its lines stand one under the other, in the middle
     */
    private static PlayerParts.SoftBox tile(Color color) {
        // On the white card of light mode the frame takes the deeper shade its words have, so it stays in sight.
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, Keys.dark() ? color : PlayerParts.onPaper(color),
                false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        return box;
    }

    /**
     * A tile with a number in comic letters and what it counts under it; long words under it get smaller letters.
     */
    private static JComponent numberTile(String number, String counts, Color color) {
        PlayerParts.SoftBox box = tile(color);
        box.add(PlayerParts.centered(PlayerParts.comic(number, 20f, color)));
        JLabel under = PlayerParts.centered(PlayerParts.muted(counts));
        PlayerParts.shrinkToFit(under, TILE_ROOM);
        box.add(under);
        return box;
    }

    /**
     * The tile of the level: the word Level on top and the level under it, in the plain letters of the game.
     */
    private static JComponent levelTile(String level) {
        PlayerParts.SoftBox box = tile(LEVEL);
        box.add(Box.createVerticalGlue());
        box.add(PlayerParts.centered(PlayerParts.muted(Assets.Texts.get("winner.level"))));
        box.add(Box.createVerticalStrut(3));
        box.add(PlayerParts.centered(PlayerParts.label(level, 16f, true, Keys.dark()
                ? Theme.mix(LEVEL, Color.WHITE, 0.6) : PlayerParts.onPaper(LEVEL))));
        box.add(Box.createVerticalGlue());
        return box;
    }

    /**
     * A tile with a few words only, in comic letters; long words get smaller letters.
     */
    private static JComponent wordsTile(String words, Color color) {
        PlayerParts.SoftBox box = tile(color);
        JLabel line = PlayerParts.centered(PlayerParts.comic(words, 20f, color));
        PlayerParts.shrinkToFit(line, TILE_ROOM);
        box.add(Box.createVerticalGlue());
        box.add(line);
        box.add(Box.createVerticalGlue());
        return box;
    }

    /**
     * One game on the road: the champion and the panthers brought home at the start, the stage and VS in the
     * middle, the panthers and the name of the other player at the end.
     */
    private static JComponent roadRow(String stage, Tournament.Entrant champion, int homes, Tournament.Entrant other,
                                      int otherHomes) {
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, ROW, false);
        box.setLayout(new GridLayout(1, 3));
        box.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
        Color mine = new Color(champion.color());
        box.add(PlayerParts.line(FlowLayout.LEADING, 10, new PlayerParts.Avatar(mine, 36, true),
                PlayerParts.label(champion.name(), 15f, true, Theme.text()),
                PlayerParts.comic(String.valueOf(homes), 22f, mine)));
        JPanel middle = PlayerParts.column();
        middle.add(PlayerParts.centered(PlayerParts.muted(stage)));
        middle.add(PlayerParts.centered(PlayerParts.comic(Assets.Texts.get("localCup.vs"), 20f,
                Theme.Brand.PINK)));
        box.add(middle);
        if (other == null) {
            box.add(PlayerParts.line(FlowLayout.TRAILING, 10,
                    PlayerParts.label(Assets.Texts.get("winner.freePass"), 15f, true, Theme.textMuted())));
        } else {
            Color theirs = new Color(other.color());
            box.add(PlayerParts.line(FlowLayout.TRAILING, 10,
                    PlayerParts.comic(String.valueOf(otherHomes), 22f, Theme.textMuted()),
                    PlayerParts.label(other.name(), 15f, true, Theme.text()),
                    new PlayerParts.Avatar(theirs, 36, true)));
        }
        return box;
    }

    /**
     * @return the road to the crown as it is written, one line for every game
     */
    List<String> roadLines() {
        return roadLines;
    }
}
