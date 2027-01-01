package view;

import model.Game;
import model.Player;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.button;
import static view.ComponentFinder.find;

/**
 * Tests of Chaos on the screen: the fourth key of More modes on the New Game screen passes the choice on, and the chaos
 * moment of the game screen is one of the big moments with its own length and its own panther.
 */
class ChaosKeyTest {

    /**
     * Chaos is the fourth key of More modes; pressed, the match is started as a Chaos match, and switching Additional
     * content off drops it again.
     */
    @Test
    void newGamePassesTheChaosChoiceOn() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        SetupPanel setup = new SetupPanel();
        List<String> told = new ArrayList<>();
        setup.setListener(new SetupPanel.Listener() {
            @Override
            public void startChosen(Game.Level level, List<Player.Setup> setups) {
                told.add("start");
            }

            @Override
            public void chaosChosen(boolean on) {
                told.add("chaos " + on);
            }

            @Override
            public void setupClosed() {
            }

            @Override
            public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
                return Player.setupProblems(setups);
            }

            @Override
            public boolean isValidName(String name) {
                return Player.isValidName(name);
            }
        });
        List<JTextField> names = find(setup, JTextField.class);
        names.get(0).setText("Dana");
        names.get(1).setText("Omar");
        AbstractButton start = button(setup, Assets.Texts.get("setup.start"));
        Keys.Toggle additional = find(setup, Keys.Toggle.class).get(0);
        List<String> modes = find(setup, Keys.Chip.class).stream().map(AbstractButton::getText)
                .filter(text -> List.of(Assets.Texts.get("setup.mode.teams"), Assets.Texts.get("setup.mode.elimination"),
                        Assets.Texts.get("setup.mode.computer"), Assets.Texts.get("setup.mode.chaos")).contains(text))
                .toList();
        AbstractButton chaos = button(setup, Assets.Texts.get("setup.mode.chaos"));
        start.doClick();
        additional.doClick();
        chaos.doClick();
        start.doClick();
        additional.doClick();
        start.doClick();
        assertAll(
                () -> assertEquals(List.of("2 vs 2", "Elimination", "vs Computer", "Chaos"), modes,
                        "Chaos is the fourth key of More modes"),
                () -> assertEquals(List.of("chaos false", "start", "chaos true", "start", "chaos false", "start"), told));
    }

    /**
     * The chaos moment lasts for its scratches and its burst together, and the chaos panther is a round picture.
     */
    @Test
    void theChaosMomentHasItsScratchesItsBurstAndItsPanther() {
        Moments.Moment moment = new Moments.Moment(Moments.Kind.CHAOS, "CHAOS!", "Double dice this round!",
                Color.MAGENTA, 0);
        java.awt.image.BufferedImage panther = Moments.chaosPanther();
        assertAll(
                () -> assertEquals(Moments.CHAOS_CLAW_MILLIS + Moments.CHAOS_BURST_MILLIS, Moments.Kind.CHAOS.millis()),
                () -> assertEquals(0.5, moment.progress((long) (Moments.Kind.CHAOS.millis() * 1e6 / 2)), 1e-9),
                () -> assertNotNull(panther),
                () -> assertEquals(panther.getWidth(), panther.getHeight()),
                () -> assertEquals(0, panther.getRGB(0, 0) >>> 24, "the corners outside the round picture are clear"),
                () -> assertEquals(255, panther.getRGB(panther.getWidth() / 2, panther.getHeight() / 2) >>> 24));
    }
}
