package view;

import model.Board;
import model.ComputerPlayer;
import model.Dice;
import model.Game;
import model.Piece;
import model.Player;
import model.Question;
import model.Surprise;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the help for players who cannot see the colors or the screen: the symbols of the color-blind mode, and what
 * is read aloud. The voice of the tests only writes down what it should say, so the tests are silent.
 */
class AccessibilityTest {

    /** What was read, as "language: text". */
    private final List<String> spoken = new CopyOnWriteArrayList<>();

    /**
     * A voice that speaks English and Arabic and writes down every sentence.
     */
    private final class NotingVoice implements Speech.Voice {

        @Override
        public Set<String> start() {
            return Set.of("en", "ar");
        }

        @Override
        public byte[] wav(String text, String language) {
            spoken.add(language + ": " + text);
            return new byte[0];
        }
    }

    @BeforeEach
    void listen() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Speech.useVoice(new NotingVoice());
        Speech.setOn(true);
    }

    @AfterEach
    void silence() {
        Speech.setOn(false);
        Theme.setColorHelp(false);
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * Runs something on the Swing thread and waits until everything it says was read.
     */
    private List<String> heard(Runnable action) throws Exception {
        spoken.clear();
        SwingUtilities.invokeAndWait(action);
        for (int i = 0; i < 400 && Speech.isBusy(); i++) {
            Thread.sleep(5);
        }
        Thread.sleep(30);
        return List.copyOf(spoken);
    }

    private static Game game(ComputerPlayer.Skill second, Dice dice) {
        return new Game(Game.Level.EASY, Board.build(Game.Level.EASY, Board.Seat.forPlayers(2), new SplittableRandom(3)),
                List.of(new Player.Setup("Dana", Player.Color.PRESETS.get(0)),
                        new Player.Setup("Robot 2", Player.Color.PRESETS.get(2), second)), dice, () -> 0L,
                Clock.systemUTC());
    }

    /**
     * Sentences are read in the language of the screen; without a voice for that language the same sentence is read in
     * English.
     */
    @Test
    void readsInTheLanguageOfTheScreenOrInEnglish() throws Exception {
        Supplier<String> over = Assets.Texts::gameOver;
        assertEquals(List.of("en: Game over!"), heard(() -> Speech.say(over)));
        Assets.Texts.setLanguage(Assets.Texts.Language.ARABIC);
        String arabic = heard(() -> Speech.say(over)).get(0);
        assertTrue(arabic.startsWith("ar: ") && !arabic.contains("Game over"), arabic);
        assertFalse(arabic.contains("‏"), "no invisible marks");
        Assets.Texts.setLanguage(Assets.Texts.Language.HEBREW);
        assertEquals(List.of("en: Game over!"), heard(() -> Speech.say(over)));
        assertEquals(Assets.Texts.Language.HEBREW, Assets.Texts.language(), "the screen keeps its language");
    }

    /**
     * A text is made fit for a voice: no tags or marks, a pause at line breaks and one full stop instead of three.
     */
    @Test
    void textsAreMadeFitForAVoice() {
        assertEquals("Rolling. Two lines. bold text", Speech.clean("\u200fRolling...\nTwo lines.\n\n<b>bold</b> text"));
        assertEquals("", Speech.clean(" \u200f "));
    }

    /**
     * While reading aloud is off nothing is said and nothing waits for it; a voice that fails leaves the game silent
     * instead of holding it up.
     */
    @Test
    void silenceNeverHoldsUpTheGame() throws Exception {
        Speech.setOn(false);
        assertEquals(List.of(), heard(() -> Speech.say(() -> "nobody hears this")));
        assertFalse(Speech.isBusy());
        Speech.useVoice(new Speech.Voice() {
            @Override
            public Set<String> start() throws java.io.IOException {
                throw new java.io.IOException("no voice");
            }

            @Override
            public byte[] wav(String text, String language) {
                return new byte[0];
            }
        });
        Speech.setOn(true);
        heard(() -> Speech.say(() -> "hello"));
        assertFalse(Speech.isBusy());
    }

    /**
     * The narrator tells a roll of 6 with the panthers that can be chosen, the move, and whose turn it is.
     */
    @Test
    void theNarratorTellsTheMatch() throws Exception {
        Game game = game(null, () -> Dice.Roll.stepOnly(6));
        GameNarrator narrator = new GameNarrator(game.state(), () -> true);
        game.addListener(narrator);
        assertTrue(heard(narrator::begin).get(0).contains("Space rolls the dice"));
        String roll = String.join(" ", heard(game::roll));
        assertTrue(roll.contains("got 6"), roll);
        assertTrue(roll.contains("1: in the castle, goes to square 1 of"), roll);
        assertTrue(roll.contains("4: in the castle"), roll);
        Piece piece = game.currentPlayer().pieces().get(0);
        String move = String.join(" ", heard(() -> game.move(piece)));
        assertTrue(move.contains("leaves the castle") && move.contains("roll again"), move);
        String where = String.join(" ", heard(narrator::readPositions));
        assertTrue(where.contains("Dana: 1 ") && where.contains("Robot 2: 1 in the castle"), where);
    }

    /**
     * The choices of a computer opponent are not read as if the listener had to choose.
     */
    @Test
    void aComputerOpponentIsOnlyTold() throws Exception {
        Game game = game(ComputerPlayer.Skill.EASY, () -> Dice.Roll.stepOnly(6));
        GameNarrator narrator = new GameNarrator(game.state(), () -> true);
        game.addListener(narrator);
        while (!game.currentPlayer().isComputer()) {
            // Three sixes in a row end the turn of the person.
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> game.move(game.legalMoves().get(0).piece());
                default -> game.acknowledgeNotice();
            }
        }
        String roll = String.join(" ", heard(game::roll));
        assertTrue(roll.contains("Robot 2 got 6"), roll);
        assertFalse(roll.contains("Choose a panther"), roll);
    }

    /**
     * A question is read with all its answers and their letters, and never with the right answer.
     */
    @Test
    void aQuestionIsReadWithItsAnswers() {
        Question question = new Question(1, "What is a unit test for?", List.of("one part", "the team", "the budget",
                "the law"), 0, "It checks one part.", Game.Level.MEDIUM, Question.Topic.QUALITY_ASSURANCE);
        Player player = game(null, () -> Dice.Roll.stepOnly(1)).players().get(0);
        String text = Popups.Question.spoken(player, question, true);
        assertTrue(text.contains("What is a unit test for?") && text.contains("A: one part") && text.contains("D: the law"));
        assertTrue(text.contains("Press A, B, C or D."));
        assertFalse(text.contains("It checks one part."));
        assertFalse(Popups.Question.spoken(player, question, false).contains("Press A"));
    }

    /**
     * Controls are read with their name and kind; what is typed into a password field never is.
     */
    @Test
    void controlsSayWhatTheyAre() {
        assertEquals("Roll Dice, button", FocusReader.describe(new Widgets.Button("Roll Dice", Theme.neonCyan(), true)));
        Keys.Chip chip = new Keys.Chip("On", Theme.neonCyan(), Theme.neonCyan());
        assertEquals("On, not chosen", FocusReader.describe(chip));
        chip.setSelected(true);
        assertEquals("On, chosen", FocusReader.describe(chip));
        JPasswordField password = new Widgets.PasswordField(10, "Password");
        password.setText("very-secret");
        assertEquals("Password, password field", FocusReader.describe(password));
        Widgets.TextField name = new Widgets.TextField(10, "Player name");
        name.setText("Dana");
        assertEquals("Player name, text field: Dana", FocusReader.describe(name));
    }

    /**
     * Opponent panthers that can be chosen get different keys, also when their numbers are the same; panthers of the
     * current player keep their own number.
     */
    @Test
    void everyPantherThatCanBeChosenHasItsOwnKey() {
        Game game = new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new SplittableRandom(3)),
                List.of(new Player.Setup("Ann", Player.Color.PRESETS.get(0)),
                        new Player.Setup("Bob", Player.Color.PRESETS.get(1)),
                        new Player.Setup("Cid", Player.Color.PRESETS.get(2))), () -> Dice.Roll.stepOnly(1), () -> 0L,
                Clock.systemUTC());
        List<Player> others = game.players().stream().filter(p -> p != game.currentPlayer()).toList();
        List<Piece> victims = List.of(others.get(0).pieces().get(1), others.get(1).pieces().get(1));
        Set<Integer> keys = new HashSet<>();
        victims.forEach(v -> keys.add(BoardPanel.keyOf(v, victims, game.currentPlayer())));
        assertEquals(Set.of(1, 2), keys);
        Piece own = game.currentPlayer().pieces().get(2);
        assertEquals(3, BoardPanel.keyOf(own, Set.of(own), game.currentPlayer()));
    }

    /**
     * In the color-blind mode the four corners have four different symbols and the three difficulties a different number
     * of dots; without it nothing is drawn.
     */
    @Test
    void everyCornerHasItsOwnSymbol() {
        Set<Long> pictures = new HashSet<>();
        for (Board.Seat seat : Board.Seat.values()) {
            assertEquals(0, ink(g -> Theme.paintSeatSymbol(g, seat, 20, 20, 24)), "off: nothing is drawn");
        }
        Theme.setColorHelp(true);
        for (Board.Seat seat : Board.Seat.values()) {
            pictures.add(ink(g -> Theme.paintSeatSymbol(g, seat, 20, 20, 24)));
        }
        for (Game.Level level : Game.Level.values()) {
            pictures.add(ink(g -> Theme.paintLevelDots(g, level, 20, 20, 6)));
        }
        assertEquals(7, pictures.size());
        assertFalse(pictures.contains(0L));
    }

    /**
     * @return a fingerprint of what was drawn, or 0 if nothing was
     */
    private static long ink(java.util.function.Consumer<Graphics2D> drawing) {
        BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        drawing.accept(g);
        g.dispose();
        long mark = 0;
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) {
                int pixel = image.getRGB(x, y);
                mark = pixel == 0 ? mark : mark * 31 + pixel + x * 40L + y;
            }
        }
        return mark;
    }
}
