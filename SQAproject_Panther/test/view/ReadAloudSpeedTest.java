package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.find;

/**
 * Tests of the reading speed and of the spare voice: the speed that is chosen reaches the voice, the Settings screen
 * shows the slider only while reading aloud is on and passes a new speed on, and a language the computer's own voice
 * does not speak is read by the spare voice.
 */
class ReadAloudSpeedTest {

    /** What the voices were asked to read: voice, language and speed. */
    private final List<String> asked = new CopyOnWriteArrayList<>();

    /**
     * A voice that speaks some languages and writes down what it is asked to read.
     */
    private final class NotingVoice implements Speech.Voice {

        private final String name;
        private final Set<String> languages;

        NotingVoice(String name, Set<String> languages) {
            this.name = name;
            this.languages = languages;
        }

        @Override
        public Set<String> start() throws IOException {
            if (languages.isEmpty()) {
                throw new IOException("no voices");
            }
            return languages;
        }

        @Override
        public byte[] wav(String text, String language) {
            return wav(text, language, 1);
        }

        @Override
        public byte[] wav(String text, String language, double rate) {
            asked.add(name + " " + language + " " + rate);
            return new byte[0];
        }
    }

    @AfterEach
    void silence() {
        Speech.setOn(false);
        Speech.setSpeed(Speech.Speed.NORMAL);
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * Says a sentence and waits until it was read.
     */
    private void say(String text) throws Exception {
        SwingUtilities.invokeAndWait(() -> Speech.say(() -> text));
        for (int i = 0; i < 400 && (Speech.isBusy() || asked.isEmpty()); i++) {
            Thread.sleep(5);
        }
    }

    /**
     * The three speeds are slower than, equal to and faster than the normal speed of a voice, and a saved name that
     * is missing or unknown means the normal speed.
     */
    @Test
    void theSpeeds() {
        assertAll(
                () -> assertTrue(Speech.Speed.SLOW.rate() < 1),
                () -> assertEquals(1.0, Speech.Speed.NORMAL.rate()),
                () -> assertTrue(Speech.Speed.FAST.rate() > 1),
                () -> assertEquals(Speech.Speed.FAST, Speech.Speed.of("FAST")),
                () -> assertEquals(Speech.Speed.NORMAL, Speech.Speed.of(null)),
                () -> assertEquals(Speech.Speed.NORMAL, Speech.Speed.of("quick")));
    }

    /**
     * The chosen speed reaches the voice with the next sentence.
     */
    @Test
    void theVoiceReadsAtTheChosenSpeed() throws Exception {
        Speech.useVoice(new NotingVoice("own", Set.of("en")));
        Speech.setOn(true);
        Speech.setSpeed(Speech.Speed.SLOW);
        say("slowly");
        assertEquals(List.of("own en " + Speech.Speed.SLOW.rate()), asked);
        asked.clear();
        Speech.setSpeed(Speech.Speed.FAST);
        say("quickly");
        assertEquals(List.of("own en " + Speech.Speed.FAST.rate()), asked);
    }

    /**
     * The computer's own voice reads the languages it speaks; the spare voice reads the others, and reads alone on a
     * computer without voices of its own. Without any voice there is nothing to start.
     */
    @Test
    void theSpareVoiceReadsWhatTheOwnVoiceCannot() throws Exception {
        Speech.Voice both = new Speech.WithSpare(new NotingVoice("own", Set.of("en", "es")),
                new NotingVoice("spare", Set.of("en", "he", "ar", "ru", "es")));
        assertEquals(Set.of("en", "he", "ar", "ru", "es"), both.start());
        both.wav("hola", "es", 1);
        both.wav("shalom", "he", 1.35);
        assertEquals(List.of("own es 1.0", "spare he 1.35"), asked);

        asked.clear();
        Speech.Voice spareOnly = new Speech.WithSpare(new NotingVoice("own", Set.of()),
                new NotingVoice("spare", Set.of("en", "he")));
        assertEquals(Set.of("en", "he"), spareOnly.start());
        spareOnly.wav("hello", "en");
        assertEquals(List.of("spare en 1.0"), asked);

        Speech.Voice ownOnly = new Speech.WithSpare(new NotingVoice("own", Set.of("en")),
                new NotingVoice("spare", Set.of()));
        assertEquals(Set.of("en"), ownOnly.start());
        assertThrows(IOException.class, () -> new Speech.WithSpare(new NotingVoice("own", Set.of()),
                new NotingVoice("spare", Set.of())).start());
    }

    /**
     * eSpeak NG is looked for next to the game first and among the programs of the system last.
     */
    @Test
    void whereTheSpareVoiceIsLookedFor() {
        List<String> places = Speech.EspeakVoice.candidates();
        assertTrue(places.get(0).replace('\\', '/').contains("voices/espeak-ng/"), places.toString());
        assertEquals("espeak-ng", places.get(places.size() - 1));
    }

    /**
     * @return the slider of the reading speed among the sliders of the Settings screen
     */
    private static SettingsPanel.SpeedSlider readSpeed(SettingsPanel settings) {
        return find(settings, SettingsPanel.SpeedSlider.class).stream()
                .filter(slider -> slider.nameKey().equals("settings.name.readSpeed")).findFirst().orElseThrow();
    }

    /**
     * The Settings screen shows the speed slider only while reading aloud is on, and passes a new speed on.
     */
    @Test
    void settingsShowTheSpeedOnlyWhileReadingAloud() {
        Speech.setSpeed(Speech.Speed.NORMAL);
        SettingsPanel settings = new SettingsPanel(true, true);
        List<Double> chosen = new ArrayList<>();
        List<Boolean> switched = new ArrayList<>();
        settings.setListener(listener(chosen, switched));
        SettingsPanel.SpeedSlider slider = readSpeed(settings);
        assertFalse(slider.getParent().isVisible(), "hidden while reading aloud is off");
        settings.showReadAloud(true);
        assertTrue(slider.getParent().isVisible(), "shown while reading aloud is on");
        assertEquals(Speech.Speed.NORMAL.rate(), slider.speed(), 1e-9);
        slider.choose(Speech.Speed.FAST.rate());
        slider.choose(Speech.Speed.FAST.rate());
        assertEquals(List.of(Speech.Speed.FAST.rate()), chosen, "a new speed is passed on once");
        settings.showReadAloud(false);
        assertFalse(slider.getParent().isVisible());
    }

    /**
     * The slider stops anywhere between the slowest and the fastest speed, not only at the three written speeds:
     * the normal speed is in the middle, each half has its own scale, and a speed outside the ends is kept inside.
     */
    @Test
    void theSliderStopsAnywhere() {
        assertEquals(Speech.Speed.SLOW.rate(), Speech.rateAt(0), 1e-9);
        assertEquals(Speech.Speed.NORMAL.rate(), Speech.rateAt(0.5), 1e-9);
        assertEquals(Speech.Speed.FAST.rate(), Speech.rateAt(1), 1e-9);
        assertEquals(Speech.Speed.FAST.rate(), Speech.rateAt(7), 1e-9);
        double between = Speech.rateAt(0.8);
        assertTrue(between > Speech.Speed.NORMAL.rate() && between < Speech.Speed.FAST.rate());
        for (double share : new double[]{0, 0.13, 0.5, 0.64, 0.8, 1}) {
            assertEquals(share, Speech.shareOf(Speech.rateAt(share)), 1e-9);
        }

        SettingsPanel settings = new SettingsPanel(true, true);
        List<Double> chosen = new ArrayList<>();
        settings.setListener(listener(chosen, new ArrayList<>()));
        SettingsPanel.SpeedSlider slider = readSpeed(settings);
        slider.choose(between);
        assertEquals(between, slider.speed(), 1e-9);
        assertEquals(1, chosen.size());
        assertEquals(between, chosen.get(0), 1e-9);
        slider.choose(99);
        assertEquals(Speech.Speed.FAST.rate(), slider.speed(), 1e-9);
        // A drag moves the knob, and the listener hears of it when the user lets go.
        slider.setSize(236, 64);
        chosen.clear();
        long now = System.currentTimeMillis();
        slider.dispatchEvent(new java.awt.event.MouseEvent(slider, java.awt.event.MouseEvent.MOUSE_PRESSED, now, 0,
                40, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        slider.dispatchEvent(new java.awt.event.MouseEvent(slider, java.awt.event.MouseEvent.MOUSE_DRAGGED, now,
                java.awt.event.InputEvent.BUTTON1_DOWN_MASK, 90, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        assertTrue(chosen.isEmpty(), "not told while dragging");
        double dragged = slider.speed();
        assertTrue(dragged > Speech.Speed.SLOW.rate() && dragged < Speech.Speed.NORMAL.rate(), "between two speeds");
        slider.dispatchEvent(new java.awt.event.MouseEvent(slider, java.awt.event.MouseEvent.MOUSE_RELEASED, now, 0,
                90, 20, 1, false, java.awt.event.MouseEvent.BUTTON1));
        assertEquals(1, chosen.size());
        assertEquals(dragged, chosen.get(0), 1e-9);
    }

    /**
     * The speed is saved as a number; a setting saved by name before, or a broken one, still means a speed.
     */
    @Test
    void theSavedSpeed() {
        assertAll(
                () -> assertEquals(1.12, Speech.rateOf("1.12"), 1e-9),
                () -> assertEquals(Speech.Speed.SLOW.rate(), Speech.rateOf("SLOW"), 1e-9),
                () -> assertEquals(Speech.Speed.FAST.rate(), Speech.rateOf("9"), 1e-9),
                () -> assertEquals(Speech.Speed.NORMAL.rate(), Speech.rateOf("quick"), 1e-9),
                () -> assertEquals(Speech.Speed.NORMAL.rate(), Speech.rateOf(null), 1e-9));
    }

    /**
     * A chosen speed is kept, it is named by the nearest of the three written speeds, and it never goes below the
     * slowest one.
     */
    @Test
    void aChosenSpeedIsKeptWithinItsLimits() {
        Speech.setRate(1.1);
        assertEquals(1.1, Speech.rate(), 1e-9);
        assertEquals(Speech.Speed.NORMAL, Speech.speed(), "the nearest of the three written speeds");
        Speech.setRate(1.3);
        assertEquals(Speech.Speed.FAST, Speech.speed());
        Speech.setRate(0.1);
        assertEquals(Speech.Speed.SLOW.rate(), Speech.rate(), 1e-9);
    }

    /**
     * The voice reads at a speed between the written ones too.
     */
    @Test
    void theVoiceReadsAtASpeedInBetween() throws Exception {
        Speech.useVoice(new NotingVoice("own", Set.of("en")));
        Speech.setOn(true);
        Speech.setRate(1.2);
        say("a little faster");
        assertEquals(List.of("own en 1.2"), asked);
    }

    /**
     * The Settings screen says how to add a voice while reading aloud is on and this computer has no voice for the
     * language of the screen, with the steps of the system it runs on; with a voice for the language, and while
     * reading aloud is off, the note is not shown.
     */
    @Test
    void settingsSayHowToAddAMissingVoice() throws Exception {
        assertEquals("settings.voiceMissing.WINDOWS", SettingsPanel.voiceNoteKey("Windows 11"));
        assertEquals("settings.voiceMissing.MAC", SettingsPanel.voiceNoteKey("Mac OS X"));
        assertEquals("settings.voiceMissing.OTHER", SettingsPanel.voiceNoteKey("Linux"));
        assertEquals("settings.voiceMissing.OTHER", SettingsPanel.voiceNoteKey(null));

        Speech.useVoice(new NotingVoice("own", Set.of("en")));
        assertEquals(Speech.VoiceState.CHECKING, Speech.voiceFor("en"));
        Speech.setOn(true);
        say("hello");
        assertEquals(Speech.VoiceState.READY, Speech.voiceFor("en"));
        assertEquals(Speech.VoiceState.MISSING, Speech.voiceFor("ru"));

        SettingsPanel[] settings = new SettingsPanel[1];
        SwingUtilities.invokeAndWait(() -> settings[0] = new SettingsPanel(true, true));
        assertFalse(settings[0].showsVoiceNote(), "English has a voice");
        Assets.Texts.setLanguage(Assets.Texts.Language.RUSSIAN);
        SwingUtilities.invokeAndWait(() -> settings[0] = new SettingsPanel(true, true));
        assertTrue(settings[0].showsVoiceNote(), "Russian has none");
        SwingUtilities.invokeAndWait(() -> settings[0].showReadAloud(false));
        assertFalse(settings[0].showsVoiceNote(), "nothing to say while reading aloud is off");
    }

    /**
     * A listener of the Settings screen that writes down the speeds and the read-aloud switches it is told.
     */
    private static SettingsPanel.Listener listener(List<Double> chosen, List<Boolean> switched) {
        return (SettingsPanel.Listener) java.lang.reflect.Proxy.newProxyInstance(
                SettingsPanel.Listener.class.getClassLoader(), new Class<?>[]{SettingsPanel.Listener.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("readSpeedChanged")) {
                        chosen.add((Double) args[0]);
                    } else if (method.getName().equals("readAloudChanged")) {
                        switched.add((Boolean) args[0]);
                    }
                    return null;
                });
    }
}
