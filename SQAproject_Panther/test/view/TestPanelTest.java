package view;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.button;
import static view.ComponentFinder.find;

/**
 * Tests of the admin's test panel (NFR-30): its controls pass exactly the admin's choices on (the next roll with the
 * step and Boost dice, a question of a chosen difficulty and topic, a surprise), a refused choice is explained in the
 * panel, and its log follows everything that happens in the test game.
 */
class TestPanelTest {

    private static final Question QUESTION = new Question(7, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model keeps the rules.", Game.Level.MEDIUM,
            Question.Topic.MVC, List.of("", "The View only shows.", "It only passes input.", "Not part of MVC."));

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * Records what the panel passes on; it can be told to refuse every choice.
     */
    private static class Recorder implements TestPanel.Listener {
        final List<String> calls = new ArrayList<>();
        boolean refuses;
        Game game;

        private boolean call(String text, Runnable action) {
            calls.add(text);
            if (refuses) {
                return false;
            }
            if (game != null) {
                action.run();
            }
            return true;
        }

        @Override
        public boolean nextRollChosen(int step, int multiplier) {
            return call("roll " + step + " x" + multiplier, () -> game.testControls().setNextRoll(step, multiplier));
        }

        @Override
        public boolean placeChosen(Piece piece, int progress) {
            return call("place " + piece.number() + " " + progress, () -> game.testControls().placePiece(piece, progress));
        }

        @Override
        public boolean moveChosen(Piece piece, int steps) {
            return call("move " + piece.number() + " " + steps, () -> game.testControls().movePiece(piece, steps));
        }

        @Override
        public boolean questionChosen(Game.Level difficulty, Question.Topic topic) {
            return call("question " + difficulty.name() + " " + topic, () -> game.testControls().askQuestion(difficulty, topic));
        }

        @Override
        public boolean surpriseChosen(Surprise surprise) {
            return call("surprise " + surprise, () -> game.testControls().drawSurprise(surprise));
        }

        @Override
        public boolean finishChosen() {
            return call("finish", () -> game.testControls().finishNow());
        }

        @Override
        public boolean timerSwitched(boolean on) {
            return call("timer " + (on ? "on" : "off"), () -> { });
        }

        @Override
        public boolean turnTimeChosen(int seconds) {
            return call("turn " + seconds, () -> { });
        }

        @Override
        public boolean timeLeftChosen(int seconds) {
            return call("left " + seconds, () -> { });
        }

        @Override
        public boolean timerPauseChosen(boolean pause) {
            return call(pause ? "pause" : "resume", () -> { });
        }

        @Override
        public boolean timeOutChosen() {
            return call("time out", () -> { });
        }

        @Override
        public boolean homeChosen(Piece piece) {
            return call("home " + piece.number(), () -> game.testControls().placeHome(piece));
        }

        @Override
        public boolean squareChosen(Square square, Square.Type type, Game.Level questionLevel) {
            return call("square " + type + " " + questionLevel,
                    () -> game.testControls().changeSquare(square, type, questionLevel));
        }
    }

    /**
     * A test game of a level, with the steps 2 on the real dice.
     */
    private static Game testGame(Game.Level level) {
        Board board = Board.build(level, new SplittableRandom(42));
        List<Player.Setup> setups = List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(2)));
        Dice dice = level.hasMultiplierDie() ? () -> new Dice.Roll(2, 1) : () -> Dice.Roll.stepOnly(2);
        return Game.testGame(level, board, setups, dice, () -> new Dice.Roll(2, 1), difficulty -> QUESTION,
                () -> Surprise.EXTRA_ROLL, () -> 0L, Clock.systemUTC());
    }

    /**
     * The drop-downs in their order on the panel: step, multiplier, panther, kind of square, difficulty, topic,
     * surprise, seconds per turn.
     */
    private static List<JComboBox> combos(TestPanel panel) {
        return find(panel, JComboBox.class);
    }

    /**
     * The panel has a drop-down for every choice, in the order of the panel; the topic list starts with "any topic".
     */
    @Test
    void panelOffersEveryChoice() {
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), new Recorder());
        List<JComboBox> combos = combos(panel);
        assertEquals(8, combos.size());
        JComboBox<?> topic = combos.get(5);
        assertAll(
                () -> assertEquals(Question.Topic.values().length + 1, topic.getItemCount()),
                () -> assertEquals(Assets.Texts.get("test.anyTopic"), topic.getItemAt(0)),
                () -> assertEquals(Question.Topic.MVC, topic.getItemAt(1 + Question.Topic.MVC.ordinal())),
                () -> assertEquals(Surprise.values().length, combos.get(6).getItemCount()),
                () -> assertEquals(Game.Level.values().length, combos.get(4).getItemCount()),
                () -> assertTrue(combos.get(7).getItemCount() > 1, "the seconds per turn of the timer"));
    }

    /**
     * The tabs at the top of the panel are Test panel and Board editor. The test panel is the chosen one; pressing
     * it again does nothing, and pressing Board editor asks for the board editor.
     */
    @Test
    void theTabsOpenTheBoardEditor() {
        List<String> asked = new ArrayList<>();
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), new Recorder() {
            @Override
            public void editorChosen() {
                asked.add("editor");
            }
        });
        List<AbstractButton> tabs = new ArrayList<>();
        collectTabs(panel, tabs);
        assertEquals(2, tabs.size(), "two tabs");
        assertEquals(Assets.Texts.get("test.title"), tabs.get(0).getText());
        assertEquals(Assets.Texts.get("editor.title"), tabs.get(1).getText());
        tabs.get(0).doClick();
        assertTrue(asked.isEmpty(), "the tab of the panel that is shown does nothing");
        tabs.get(1).doClick();
        assertEquals(List.of("editor"), asked);
    }

    private static void collectTabs(java.awt.Container root, List<AbstractButton> into) {
        for (java.awt.Component each : root.getComponents()) {
            if (each instanceof TestPanel.Tabs tabs) {
                for (java.awt.Component half : tabs.getComponents()) {
                    into.add((AbstractButton) half);
                }
            } else if (each instanceof java.awt.Container inner) {
                collectTabs(inner, into);
            }
        }
    }

    /**
     * Set passes the chosen step and Boost values on and writes them in the log.
     */
    @Test
    void setPassesTheChosenRoll() {
        Recorder recorder = new Recorder();
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), recorder);
        combos(panel).get(0).setSelectedItem(5);
        combos(panel).get(1).setSelectedItem(3);
        button(panel, Assets.Texts.get("test.set")).doClick();
        assertEquals(List.of("roll 5 x3"), recorder.calls);
        assertTrue(panel.logLines().stream().anyMatch(l -> l.startsWith("SET:") && l.contains("5") && l.contains("×3")),
                panel.logLines().toString());
    }

    /**
     * The Boost die of each level: 1–3 on Medium, 1–6 on Hard, none on Easy.
     */
    @Test
    void multiplierFitsTheLevel() {
        assertEquals(3, combos(new TestPanel(testGame(Game.Level.MEDIUM).state(), new Recorder())).get(1).getItemCount());
        assertEquals(6, combos(new TestPanel(testGame(Game.Level.HARD).state(), new Recorder())).get(1).getItemCount());
        JComboBox<?> easy = combos(new TestPanel(testGame(Game.Level.EASY).state(), new Recorder())).get(1);
        assertEquals(1, easy.getItemCount());
        assertFalse(easy.isEnabled());
    }

    /**
     * Ask passes the chosen difficulty and topic on; "any topic" is passed as no topic.
     */
    @Test
    void askPassesDifficultyAndTopic() {
        Recorder recorder = new Recorder();
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), recorder);
        combos(panel).get(4).setSelectedItem(Game.Level.HARD);
        button(panel, Assets.Texts.get("test.ask")).doClick();
        combos(panel).get(5).setSelectedItem(Question.Topic.AGILE);
        button(panel, Assets.Texts.get("test.ask")).doClick();
        assertEquals(List.of("question HARD null", "question HARD AGILE"), recorder.calls);
    }

    /**
     * Show passes the chosen surprise on.
     */
    @Test
    void showPassesTheChosenSurprise() {
        Recorder recorder = new Recorder();
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), recorder);
        combos(panel).get(6).setSelectedItem(Surprise.BACK_TO_CASTLE);
        button(panel, Assets.Texts.get("test.draw")).doClick();
        assertEquals(List.of("surprise BACK_TO_CASTLE"), recorder.calls);
    }

    /**
     * Easy games have no questions or surprises, so those controls are off.
     */
    @Test
    void easyGameHasNoQuestionControls() {
        TestPanel panel = new TestPanel(testGame(Game.Level.EASY).state(), new Recorder());
        assertFalse(button(panel, Assets.Texts.get("test.ask")).isEnabled());
        assertFalse(button(panel, Assets.Texts.get("test.draw")).isEnabled());
        assertFalse(combos(panel).get(5).isEnabled());
    }

    /**
     * The Board part offers the kinds of square of the level: questions of each difficulty and surprises only where
     * the level has them.
     */
    @Test
    void boardPartOffersTheKindsOfTheLevel() {
        JComboBox<?> medium = combos(new TestPanel(testGame(Game.Level.MEDIUM).state(), new Recorder())).get(3);
        assertEquals(Game.Level.values().length + 3, medium.getItemCount());
        JComboBox<?> easy = combos(new TestPanel(testGame(Game.Level.EASY).state(), new Recorder())).get(3);
        assertEquals(2, easy.getItemCount());
    }

    /**
     * A click on a square of the board changes it only while the Board switch is on, to the chosen kind, and the log
     * says so.
     */
    @Test
    void aClickChangesASquareOnlyWhileTheSwitchIsOn() {
        Recorder recorder = new Recorder();
        Game game = testGame(Game.Level.MEDIUM);
        recorder.game = game;
        TestPanel panel = new TestPanel(game.state(), recorder);
        Square plain = game.board().sharedTrack().stream().filter(s -> s.type() == Square.Type.REGULAR)
                .findFirst().orElseThrow();
        panel.squareClicked(plain);
        assertTrue(recorder.calls.isEmpty(), "the switch starts off");
        JComponent onOff = find(panel, JComponent.class).stream()
                .filter(c -> Assets.Texts.get("test.boardEdit").equals(c.getToolTipText())).findFirst().orElseThrow();
        onOff.setSize(60, 30);
        onOff.dispatchEvent(new java.awt.event.MouseEvent(onOff, java.awt.event.MouseEvent.MOUSE_PRESSED, 0, 0,
                onOff.getComponentOrientation().isLeftToRight() ? 5 : 55, 10, 1, false));
        combos(panel).get(3).setSelectedIndex(Game.Level.values().length);
        panel.squareClicked(plain);
        assertEquals(List.of("square SURPRISE null"), recorder.calls);
        assertTrue(panel.logLines().stream().anyMatch(l -> l.startsWith("BOARD:")), panel.logLines().toString());
    }

    /**
     * A panther dropped on its castle goes back there, one dropped on the home goes home, and one dropped on a square
     * that is not on its path is not moved: the panel says why.
     */
    @Test
    void aDroppedPantherGoesWhereItWasDropped() {
        Recorder recorder = new Recorder();
        Game game = testGame(Game.Level.MEDIUM);
        recorder.game = game;
        TestPanel panel = new TestPanel(game.state(), recorder);
        Piece piece = game.currentPlayer().pieces().get(0);
        List<Square> path = piece.path();
        panel.pantherDropped(piece, path.get(7), false);
        panel.pantherDropped(piece, null, true);
        panel.pantherDropped(piece, path.get(piece.lastIndex()), false);
        Square elsewhere = game.board().squares().stream().filter(s -> !path.contains(s)).findFirst().orElseThrow();
        panel.pantherDropped(piece, elsewhere, false);
        assertEquals(List.of("place 1 7", "place 1 -1", "home 1"), recorder.calls);
        assertTrue(panel.logLines().stream().anyMatch(l -> l.startsWith("NO:")), panel.logLines().toString());
    }

    /**
     * A choice the game refused is not written in the log as done; the refusal is explained in the panel and in the
     * log, instead of an error window.
     */
    @Test
    void refusedChoiceIsExplained() {
        Recorder recorder = new Recorder();
        recorder.refuses = true;
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), recorder);
        button(panel, Assets.Texts.get("test.put")).doClick();
        assertEquals(1, recorder.calls.size());
        assertTrue(panel.logLines().stream().noneMatch(l -> l.startsWith("PUT:")), panel.logLines().toString());
        panel.showRefused();
        assertTrue(panel.logLines().contains("NO: " + Assets.Texts.get("test.refused")), panel.logLines().toString());
    }

    /**
     * A topic the bank has no question about is explained with the difficulty and topic.
     */
    @Test
    void missingTopicIsExplained() {
        TestPanel panel = new TestPanel(testGame(Game.Level.MEDIUM).state(), new Recorder());
        panel.showNoQuestion(Game.Level.HARD, Question.Topic.AGILE);
        String expected = Assets.Texts.get("test.noQuestion", Assets.Texts.level(Game.Level.HARD),
                Assets.Texts.topic(Question.Topic.AGILE));
        assertTrue(panel.logLines().contains("NO: " + expected), panel.logLines().toString());
        panel.showNoQuestion(Game.Level.EASY, null);
        assertTrue(panel.logLines().contains("NO: " + Assets.Texts.get("test.noQuestion",
                Assets.Texts.level(Game.Level.EASY), Assets.Texts.get("test.anyTopic"))), panel.logLines().toString());
    }

    /**
     * MOVE for a player who is not on turn is explained with the name of the player whose turn it is.
     */
    @Test
    void moveOutOfTurnIsExplained() {
        Game game = testGame(Game.Level.MEDIUM);
        TestPanel panel = new TestPanel(game.state(), new Recorder());
        panel.showNotOnTurn(game.currentPlayer());
        assertTrue(panel.logLines().contains("NO: " + Assets.Texts.get("test.moveTurnOnly",
                game.currentPlayer().name())), panel.logLines().toString());
    }

    /**
     * The log follows the test game: the start, the chosen roll, the move, the question with its topic, the answer
     * with the correct one, and the end.
     */
    @Test
    void logFollowsTheGame() {
        Game game = testGame(Game.Level.MEDIUM);
        Recorder recorder = new Recorder();
        recorder.game = game;
        TestPanel panel = new TestPanel(game.state(), recorder);
        Player islam = game.currentPlayer();
        Piece piece = islam.pieces().get(0);
        game.testControls().placePiece(piece, 10);
        combos(panel).get(5).setSelectedItem(Question.Topic.MVC);
        button(panel, Assets.Texts.get("test.ask")).doClick();
        game.answer(1);
        game.continueAfterAnswer();
        List<String> log = panel.logLines();
        assertTrue(log.get(0).startsWith("TEST:"), log.toString());
        assertTrue(log.contains("QUIZ: " + Assets.Texts.get("test.log.question", islam.name(),
                Assets.Texts.levelInQuestion(Game.Level.MEDIUM), Assets.Texts.topic(Question.Topic.MVC), 7)),
                log.toString());
        assertTrue(log.contains("OOPS: " + Assets.Texts.get("test.log.wrong", islam.name(), "View", "Model")),
                log.toString());
        assertTrue(log.stream().anyMatch(l -> l.startsWith("MOVE:")), "the panther going back is logged: " + log);
    }

    /**
     * Rolls and new turns are logged, and the end of the game too.
     */
    @Test
    void logShowsRollsTurnsAndTheEnd() {
        Game game = testGame(Game.Level.EASY);
        TestPanel panel = new TestPanel(game.state(), new Recorder());
        game.roll();
        List<String> log = panel.logLines();
        assertTrue(log.stream().anyMatch(l -> l.startsWith("ROLL:")), log.toString());
        // Easy: a 2 cannot bring a panther out, so the turn passes after the notice.
        if (game.phase() == Game.Phase.SHOWING_NOTICE) {
            game.acknowledgeNotice();
        }
        assertTrue(panel.logLines().stream().anyMatch(l -> l.startsWith("TURN:")), panel.logLines().toString());
        game.testControls().finishNow();
        assertTrue(panel.logLines().stream().anyMatch(l -> l.startsWith("HOME:")), panel.logLines().toString());
    }

    /**
     * After the extra-roll surprise the multiplier offers the UltraBoost die, 1–6; after that roll it is Boost again.
     */
    @Test
    void extraRollOffersUltraBoost() {
        Game game = testGame(Game.Level.MEDIUM);
        TestPanel panel = new TestPanel(game.state(), new Recorder());
        game.testControls().placePiece(game.currentPlayer().pieces().get(0), 10);
        game.testControls().drawSurprise(Surprise.EXTRA_ROLL);
        game.acknowledgeSurprise();
        assertTrue(game.nextRollIsBonus());
        assertEquals(Dice.ULTRA_BOOST_FACES, combos(panel).get(1).getItemCount(), "UltraBoost faces");
        assertTrue(find(panel, JLabel.class).stream()
                .anyMatch(l -> Dice.ULTRA_BOOST_NAME.equals(l.getText())), "the die is named");
    }

    /**
     * Clear log empties the log and says so; closing the panel stops the log.
     */
    @Test
    void clearAndClose() {
        Game game = testGame(Game.Level.EASY);
        TestPanel panel = new TestPanel(game.state(), new Recorder());
        game.roll();
        button(panel, Assets.Texts.get("test.clearLog")).doClick();
        assertEquals(List.of("TEST: " + Assets.Texts.get("test.log.cleared")), panel.logLines());
        panel.close();
        if (game.phase() == Game.Phase.SHOWING_NOTICE) {
            game.acknowledgeNotice();
        }
        assertEquals(1, panel.logLines().size(), "a closed panel no longer listens");
    }

    /**
     * The panel can be built in every language.
     */
    @Test
    void panelInEveryLanguage() {
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            TestPanel panel = new TestPanel(testGame(Game.Level.HARD).state(), new Recorder());
            assertNotNull(button(panel, Assets.Texts.get("test.ask")), language.name());
            assertEquals(language.isRightToLeft(), !panel.getComponentOrientation().isLeftToRight(), language.name());
        }
    }
}
