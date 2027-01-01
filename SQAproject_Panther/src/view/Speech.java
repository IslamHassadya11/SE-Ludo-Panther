package view;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Reads the game aloud for players who cannot see the screen (accessibility). It is off until someone switches it on in
 * Settings or presses F2 on any screen.
 * <ul>
 *     <li>The voices are those of the computer itself (Windows, macOS, or espeak-ng on Linux), so nothing is downloaded
 *         and no text leaves the computer.</li>
 *     <li>If the computer has no voice for the language of the screen, the same sentence is read in English.</li>
 *     <li>Sentences are read one after the other ({@link #say}); a sentence that answers a press comes at once and drops
 *         what was still waiting ({@link #sayNow}). While a sentence is read, the music is quieter.</li>
 *     <li>A computer without a voice or without sound stays silent: reading never stops the game
 *         ({@link #isBusy} is then {@code false}).</li>
 * </ul>
 * The public methods are called from the Swing event thread; one background thread makes and plays the speech.
 */
public final class Speech {

    /**
     * Turns text into sound with the voices of this computer.
     */
    interface Voice {

        /**
         * Gets ready.
         *
         * @return the codes of the languages it can speak, such as "en"
         * @throws IOException if this computer has no voices
         */
        Set<String> start() throws IOException;

        /**
         * @param text     the text
         * @param language the code of its language
         * @return the speech as a WAV file, or an empty array if there is none
         * @throws IOException if the voice does not work any more
         */
        byte[] wav(String text, String language) throws IOException;

        /**
         * Like {@link #wav(String, String)}, read slower or faster. A voice that cannot change its speed reads at its
         * own speed.
         *
         * @param text     the text
         * @param language the code of its language
         * @param rate     how fast to read: 1 is the normal speed of the voice, 0.5 half of it
         * @return the speech as a WAV file, or an empty array if there is none
         * @throws IOException if the voice does not work any more
         */
        default byte[] wav(String text, String language, double rate) throws IOException {
            return wav(text, language);
        }
    }

    /**
     * The three speeds that are written under the slider of the reading speed. The slider itself stops anywhere
     * between the slowest and the fastest (see {@link #setRate}).
     */
    public enum Speed {
        /** Slower than the voice normally reads. */
        SLOW(0.75),
        /** The normal speed of the voice. */
        NORMAL(1.0),
        /** Faster than the voice normally reads. */
        FAST(1.35);

        private final double rate;

        /**
         * @param rate the speed as a share of the normal speed
         */
        Speed(double rate) {
            this.rate = rate;
        }

        /**
         * @return the speed as a share of the normal speed of a voice, 1 for normal
         */
        public double rate() {
            return rate;
        }

        /**
         * @param name the name of a speed, as it is saved
         * @return that speed, or {@link #NORMAL} for an unknown or missing name
         */
        public static Speed of(String name) {
            for (Speed speed : values()) {
                if (speed.name().equals(name)) {
                    return speed;
                }
            }
            return NORMAL;
        }
    }

    /**
     * One thing to read, in the language of the screen and in English.
     */
    private record Sentence(String text, String language, String english, long batch) {
    }

    /** A sentence that takes longer than this is given up, so a broken voice can never hold up the game. */
    private static final long GIVE_UP_MILLIS = 60_000;
    /** How long after an announcement a newly focused control waits for it instead of interrupting it. */
    private static final long HOLD_MILLIS = 1500;

    private static final BlockingQueue<Sentence> WAITING = new LinkedBlockingQueue<>();
    private static Voice voice = systemVoice();
    private static Thread reader;
    private static volatile boolean on;
    /** How fast the game is read aloud, as a share of the normal speed of a voice: 1 is normal. */
    private static volatile double rate = Speed.NORMAL.rate();
    /** Called when it is known which languages this computer can read aloud. */
    private static volatile Runnable voicesKnown = () -> { };
    /** {@code false} once it is clear that this computer cannot speak. */
    private static volatile boolean available = true;
    /** The languages of the voices, or {@code null} until the voices are ready. */
    private static volatile Set<String> languages;
    /** Since when a sentence is being made or played, or 0. */
    private static volatile long busySince;
    private static volatile Clip playing;
    /** Grows with every interruption; a sentence of an older batch is dropped. */
    private static volatile long batch;
    private static Supplier<String> last = () -> "";
    private static long announcedAt;

    /**
     * Only static methods; no objects of this class are created.
     */
    private Speech() {
    }

    /**
     * Switches the reading on or off; off is silent at once.
     *
     * @param read {@code true} to read aloud
     */
    public static synchronized void setOn(boolean read) {
        on = read;
        if (!read) {
            stop();
            return;
        }
        if (reader == null) {
            reader = new Thread(Speech::readAll, "speech");
            reader.setDaemon(true);
            reader.start();
        }
    }

    /**
     * @return {@code true} if reading aloud is switched on
     */
    public static boolean isOn() {
        return on;
    }

    /**
     * @param chosen how fast to read from the next sentence on
     */
    public static void setSpeed(Speed chosen) {
        rate = (chosen == null ? Speed.NORMAL : chosen).rate();
    }

    /**
     * @return the one of the three written speeds that is nearest to how fast the game is read aloud
     */
    public static Speed speed() {
        Speed nearest = Speed.NORMAL;
        for (Speed each : Speed.values()) {
            if (Math.abs(each.rate() - rate) < Math.abs(nearest.rate() - rate)) {
                nearest = each;
            }
        }
        return nearest;
    }

    /**
     * @param chosen how fast to read from the next sentence on, as a share of the normal speed of a voice; kept
     *               between the slowest and the fastest speed
     */
    public static void setRate(double chosen) {
        rate = Math.max(Speed.SLOW.rate(), Math.min(Speed.FAST.rate(), chosen));
    }

    /**
     * @return how fast the game is read aloud, as a share of the normal speed of a voice: 1 is normal
     */
    public static double rate() {
        return rate;
    }

    /**
     * The speed at a place on the slider. The normal speed is in the middle, so the slow half and the fast half
     * each have their own scale.
     *
     * @param share where the knob stands, from 0 (slowest) to 1 (fastest)
     * @return the speed there, as a share of the normal speed of a voice
     */
    public static double rateAt(double share) {
        double place = Math.max(0, Math.min(1, share));
        double slow = Speed.SLOW.rate();
        double normal = Speed.NORMAL.rate();
        double fast = Speed.FAST.rate();
        return place <= 0.5 ? slow + (normal - slow) * place * 2 : normal + (fast - normal) * (place - 0.5) * 2;
    }

    /**
     * @param speed a speed, as a share of the normal speed of a voice
     * @return where the knob of the slider stands for it, from 0 (slowest) to 1 (fastest)
     */
    public static double shareOf(double speed) {
        double slow = Speed.SLOW.rate();
        double normal = Speed.NORMAL.rate();
        double fast = Speed.FAST.rate();
        double kept = Math.max(slow, Math.min(fast, speed));
        return kept <= normal ? (kept - slow) / (normal - slow) / 2 : 0.5 + (kept - normal) / (fast - normal) / 2;
    }

    /**
     * @param saved the speed as the settings keep it: a number, or the name of one of the three written speeds
     * @return that speed, or the normal speed for a missing or unknown value
     */
    public static double rateOf(String saved) {
        try {
            return Math.max(Speed.SLOW.rate(), Math.min(Speed.FAST.rate(), Double.parseDouble(saved.strip())));
        } catch (NumberFormatException | NullPointerException e) {
            return Speed.of(saved).rate();
        }
    }

    /**
     * Whether this computer can read a language aloud.
     */
    public enum VoiceState {
        /** The voices of the computer are still being looked up. */
        CHECKING,
        /** The computer has a voice for the language. */
        READY,
        /** The computer has voices, but none for the language; the game reads its English texts instead. */
        MISSING,
        /** The computer has no voice at all, or no sound. */
        NONE
    }

    /**
     * @param language the code of a language, such as "he"
     * @return whether this computer can read that language aloud
     */
    public static VoiceState voiceFor(String language) {
        Set<String> known = languages;
        if (!available) {
            return VoiceState.NONE;
        }
        if (known == null) {
            return VoiceState.CHECKING;
        }
        return known.contains(language) ? VoiceState.READY : VoiceState.MISSING;
    }

    /**
     * @param listener called, on the thread of the screens, when it is known which languages this computer can read
     *                 aloud; the Settings screen then shows or hides its note about a missing voice
     */
    public static void whenVoicesKnown(Runnable listener) {
        voicesKnown = listener == null ? () -> { } : listener;
    }

    /**
     * @return {@code true} while something is read or waits to be read; the computer opponents and the turn timer wait for
     *         it, so a player who listens misses nothing
     */
    public static boolean isBusy() {
        if (!on || !available) {
            return false;
        }
        long since = busySince;
        if (since != 0) {
            return System.currentTimeMillis() - since < GIVE_UP_MILLIS;
        }
        return !WAITING.isEmpty();
    }

    /**
     * Reads a text after everything that still waits.
     *
     * @param text makes the text in the language the texts have at that moment
     */
    public static void say(Supplier<String> text) {
        if (!on || !available) {
            return;
        }
        String shown = clean(text.get());
        if (shown.isEmpty()) {
            return;
        }
        last = text;
        String english = clean(Assets.Texts.inLanguage(Assets.Texts.Language.ENGLISH, text));
        WAITING.add(new Sentence(shown, Assets.Texts.language().code(), english, batch));
    }

    /**
     * Reads a text at once: what is being read stops, and what waits is dropped.
     *
     * @param text makes the text
     */
    public static void sayNow(Supplier<String> text) {
        if (on && available && !clean(text.get()).isEmpty()) {
            stop();
            say(text);
        }
    }

    /**
     * Reads the text of a new screen or window at once. A control that gets the focus right after it is read after it,
     * not instead of it.
     *
     * @param text makes the text
     */
    public static void announce(Supplier<String> text) {
        announcedAt = System.currentTimeMillis();
        sayNow(text);
    }

    /**
     * Like {@link #announce}, but after what is being read: for a window that opens because of it.
     *
     * @param text makes the text
     */
    public static void announceNext(Supplier<String> text) {
        announcedAt = System.currentTimeMillis();
        say(text);
    }

    /**
     * @return {@code true} shortly after an announcement, see {@link #announce}
     */
    static boolean justAnnounced() {
        return System.currentTimeMillis() - announcedAt < HOLD_MILLIS;
    }

    /**
     * Reads the last text again.
     */
    public static void repeat() {
        sayNow(last);
    }

    /**
     * Stops reading and drops everything that waits.
     */
    public static void stop() {
        batch++;
        WAITING.clear();
        Clip clip = playing;
        if (clip != null) {
            clip.stop();
        }
    }

    /**
     * Uses another voice (the tests use one that only writes down what it is given).
     *
     * @param other the voice
     */
    static synchronized void useVoice(Voice other) {
        voice = other;
        available = true;
        languages = null;
        started = false;
        lookedUp = false;
    }

    /**
     * Makes a text fit to be read: no invisible direction marks, no HTML tags and a pause at every line break.
     */
    static String clean(String text) {
        return text.replace("\u200f", "").replaceAll("<[^>]+>", " ").replaceAll("\\s*\\n+\\s*", ". ")
                .replaceAll("[.…]{2,}|…", ".").replaceAll("\\s+", " ").strip();
    }

    // ------------------------------------------------------------------ the background thread

    private static volatile boolean started;
    /** {@code true} once the voices were looked up for the Settings screen. */
    private static volatile boolean lookedUp;

    /**
     * Reads one sentence after the other, for as long as the program runs.
     */
    private static void readAll() {
        while (true) {
            try {
                if (!lookedUp) {
                    // Right after reading aloud is switched on: which languages can this computer read?
                    lookedUp = true;
                    try {
                        if (!started) {
                            languages = voice.start();
                            started = true;
                        }
                    } catch (Exception e) {
                        available = false;
                    }
                    javax.swing.SwingUtilities.invokeLater(voicesKnown);
                }
                Sentence sentence = WAITING.take();
                busySince = System.currentTimeMillis();
                if (!started) {
                    languages = voice.start();
                    started = true;
                }
                boolean spoken = languages.contains(sentence.language());
                byte[] wav = voice.wav(spoken ? sentence.text() : sentence.english(),
                        spoken ? sentence.language() : Assets.Texts.Language.ENGLISH.code(), rate);
                if (wav.length > 0 && sentence.batch() == batch && on) {
                    play(wav, sentence.batch());
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                // No voice or no sound device: stay silent from now on.
                available = false;
                WAITING.clear();
            } finally {
                busySince = 0;
            }
        }
    }

    /**
     * Plays a sentence and waits for its end; the music is quieter meanwhile.
     */
    private static void play(byte[] wav, long ownBatch) throws Exception {
        CountDownLatch ended = new CountDownLatch(1);
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav));
             Clip clip = AudioSystem.getClip()) {
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP) {
                    ended.countDown();
                }
            });
            clip.open(audio);
            playing = clip;
            Assets.Sound.setQuiet(true);
            clip.start();
            if (ownBatch != batch) {
                // Interrupted while the sound was being opened.
                clip.stop();
            }
            ended.await(clip.getMicrosecondLength() / 1000 + 1500, TimeUnit.MILLISECONDS);
        } finally {
            playing = null;
            Assets.Sound.setQuiet(false);
        }
    }

    // ------------------------------------------------------------------ the voices of each system

    /**
     * @return the voices of the system the game runs on. On Windows and macOS these are the computer's own voices,
     *         and for a language the computer has no voice for, the free speech program eSpeak NG if it is there; on
     *         Linux eSpeak NG is the system's voice.
     */
    private static Voice systemVoice() {
        String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (system.contains("win")) {
            return new WithSpare(new WindowsVoice(), new EspeakVoice());
        }
        return system.contains("mac") ? new WithSpare(new MacVoice(), new EspeakVoice()) : new EspeakVoice();
    }

    /**
     * A voice with a spare one: the first voice reads every language it can, and the spare reads the languages only
     * it can. A computer without the first voice, or without the spare, uses the other alone.
     */
    static final class WithSpare implements Voice {

        private final Voice first;
        private final Voice spare;
        private Set<String> firstLanguages = Set.of();

        /**
         * @param first the voice to prefer
         * @param spare the voice for the languages the first one does not speak
         */
        WithSpare(Voice first, Voice spare) {
            this.first = first;
            this.spare = spare;
        }

        @Override
        public Set<String> start() throws IOException {
            Set<String> all = new HashSet<>();
            try {
                firstLanguages = Set.copyOf(first.start());
                all.addAll(firstLanguages);
            } catch (IOException e) {
                firstLanguages = Set.of();
            }
            try {
                all.addAll(spare.start());
            } catch (IOException e) {
                // No spare voice on this computer: the first one reads alone.
            }
            if (all.isEmpty()) {
                throw new IOException("This computer has no voices");
            }
            return all;
        }

        @Override
        public byte[] wav(String text, String language) throws IOException {
            return wav(text, language, Speed.NORMAL.rate());
        }

        @Override
        public byte[] wav(String text, String language, double rate) throws IOException {
            return (firstLanguages.contains(language) ? first : spare).wav(text, language, rate);
        }
    }

    /**
     * The voices of Windows 10 and 11, through a small helper: Windows' own PowerShell runs {@link #HELPER}, which gets
     * one sentence per line and answers with its sound. The text goes through the input of the helper, never into its
     * command line, so no name or question can be taken for a command. The helper ends with the game.
     */
    private static final class WindowsVoice implements Voice {

        private static final String HELPER = String.join("\n",
                "$ErrorActionPreference = 'Stop'",
                "Add-Type -AssemblyName System.Runtime.WindowsRuntime",
                "$null = [Windows.Media.SpeechSynthesis.SpeechSynthesizer, Windows.Media.SpeechSynthesis,"
                        + " ContentType = WindowsRuntime]",
                "$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask'"
                        + " -and $_.IsGenericMethod -and $_.GetParameters().Count -eq 1 -and"
                        + " $_.GetParameters()[0].ParameterType.Name -like 'IAsyncOperation*1' } | Select-Object -First 1",
                "$toTask = $asTask.MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream])",
                "$voices = [Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices",
                "$speaker = New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer",
                "[Console]::Out.WriteLine((($voices | ForEach-Object { $_.Language }) -join ','))",
                "while ($null -ne ($line = [Console]::In.ReadLine())) {",
                "  try {",
                "    $parts = $line.Split(' ')",
                "    $voice = $voices | Where-Object { $_.Language -like ($parts[0] + '-*') } | Select-Object -First 1",
                "    if ($null -ne $voice) { $speaker.Voice = $voice }",
                "    $text = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($parts[1]))",
                "    try { if ($parts.Length -gt 2) { $speaker.Options.SpeakingRate = [double]::Parse($parts[2],"
                        + " [Globalization.CultureInfo]::InvariantCulture) } } catch { }",
                "    $task = $toTask.Invoke($null, @($speaker.SynthesizeTextToStreamAsync($text)))",
                "    $in = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($task.Result)",
                "    $memory = New-Object IO.MemoryStream",
                "    $in.CopyTo($memory)",
                "    [Console]::Out.WriteLine([Convert]::ToBase64String($memory.ToArray()))",
                "  } catch { [Console]::Out.WriteLine('') }",
                "}");

        private BufferedReader answers;
        private Writer requests;

        @Override
        public Set<String> start() throws IOException {
            // The PowerShell of Windows itself, by its full path, so no other program of that name is started.
            Path shell = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "System32",
                    "WindowsPowerShell", "v1.0", "powershell.exe");
            Process helper = new ProcessBuilder(shell.toString(), "-NoLogo", "-NoProfile", "-NonInteractive", "-Command",
                    HELPER).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            Runtime.getRuntime().addShutdownHook(new Thread(helper::destroy));
            answers = new BufferedReader(new InputStreamReader(helper.getInputStream(), StandardCharsets.US_ASCII));
            requests = new OutputStreamWriter(helper.getOutputStream(), StandardCharsets.US_ASCII);
            String line = answers.readLine();
            if (line == null || line.isBlank()) {
                throw new IOException("Windows has no voices");
            }
            Set<String> codes = new HashSet<>();
            for (String name : line.split(",")) {
                codes.add(name.strip().split("-")[0].toLowerCase(Locale.ROOT));
            }
            return codes;
        }

        @Override
        public byte[] wav(String text, String language) throws IOException {
            return wav(text, language, Speed.NORMAL.rate());
        }

        @Override
        public byte[] wav(String text, String language, double rate) throws IOException {
            requests.write(language + " " + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8))
                    + " " + String.format(Locale.ROOT, "%.2f", rate) + "\n");
            requests.flush();
            String answer = answers.readLine();
            if (answer == null) {
                throw new IOException("The voice helper ended");
            }
            return Base64.getDecoder().decode(answer);
        }
    }

    /** The normal reading speed of the speech programs, in words per minute. */
    private static final int WORDS_PER_MINUTE = 175;

    /**
     * Runs a program, gives it a text as input and returns what it prints.
     */
    private static byte[] run(String text, String... command) throws IOException {
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (Writer in = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8)) {
            in.write(text);
        }
        byte[] printed = process.getInputStream().readAllBytes();
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return printed;
    }

    /**
     * The voices of macOS, through its own program {@code say}.
     */
    private static final class MacVoice implements Voice {

        /** The first voice of every language. */
        private final Map<String, String> voices = new HashMap<>();

        @Override
        public Set<String> start() throws IOException {
            // Each line is like "Monica    es_ES    # Hola, me llamo Monica."
            for (String line : new String(run("", "/usr/bin/say", "-v", "?"), StandardCharsets.UTF_8).split("\n")) {
                String[] parts = line.split("#")[0].strip().split("\\s{2,}|\\s(?=[a-z]{2}_[A-Z0-9]+$)");
                if (parts.length >= 2) {
                    voices.putIfAbsent(parts[parts.length - 1].split("_")[0], parts[0]);
                }
            }
            if (voices.isEmpty()) {
                throw new IOException("macOS has no voices");
            }
            return voices.keySet();
        }

        @Override
        public byte[] wav(String text, String language) throws IOException {
            return wav(text, language, Speed.NORMAL.rate());
        }

        @Override
        public byte[] wav(String text, String language, double rate) throws IOException {
            Path file = Files.createTempFile("panther-speech", ".wav");
            try {
                run(text, "/usr/bin/say", "-v", voices.getOrDefault(language, voices.get("en")), "-r",
                        String.valueOf(Math.round(WORDS_PER_MINUTE * rate)), "-o", file.toString(),
                        "--file-format=WAVE", "--data-format=LEI16@22050", "-f", "-");
                return Files.readAllBytes(file);
            } finally {
                Files.deleteIfExists(file);
            }
        }
    }

    /**
     * The voices of eSpeak NG, a free speech program that reads every language of the game: the usual voice of Linux,
     * and on Windows and macOS the spare voice for a language the computer has no voice of its own for. It is looked
     * for in the folder {@code voices/espeak-ng} next to the game, then where its Windows installer puts it, then
     * among the programs of the system.
     */
    static final class EspeakVoice implements Voice {

        private String program;

        /**
         * @return the places to look for the program, in order
         */
        static List<String> candidates() {
            boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
            String name = windows ? "espeak-ng.exe" : "espeak-ng";
            List<String> places = new ArrayList<>();
            places.add(Path.of("voices", "espeak-ng", name).toAbsolutePath().toString());
            if (windows) {
                places.add(Path.of(System.getenv().getOrDefault("ProgramFiles", "C:\\Program Files"), "eSpeak NG",
                        name).toString());
            }
            places.add("espeak-ng");
            return places;
        }

        @Override
        public Set<String> start() throws IOException {
            for (String candidate : candidates()) {
                if (!candidate.equals("espeak-ng") && !Files.isRegularFile(Path.of(candidate))) {
                    continue;
                }
                try {
                    run("", candidate, "--version");
                    program = candidate;
                    return Set.copyOf(List.of("en", "he", "ar", "ru", "es"));
                } catch (IOException e) {
                    // Not here: try the next place.
                }
            }
            throw new IOException("eSpeak NG is not on this computer");
        }

        @Override
        public byte[] wav(String text, String language) throws IOException {
            return wav(text, language, Speed.NORMAL.rate());
        }

        @Override
        public byte[] wav(String text, String language, double rate) throws IOException {
            if (program == null) {
                throw new IOException("eSpeak NG is not on this computer");
            }
            return run(text, program, "--stdout", "--stdin", "-v", language, "-s",
                    String.valueOf(Math.round(WORDS_PER_MINUTE * rate)));
        }
    }
}
