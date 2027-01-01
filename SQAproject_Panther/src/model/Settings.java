package model;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The Settings choices of the players (appearance, language, turn timer, sound, music and the comic effects),
 * remembered between runs in {@code data/settings.properties} (NFR-39). One object of this class holds the current
 * choices while the program runs: the controller writes every change to it and applies it to the screens. The model
 * only stores the choices as named values.
 */
public final class Settings {

    /** File in the data folder that remembers the choices. */
    public static final String FILE_NAME = "settings.properties";
    public static final String APPEARANCE = "appearance";
    public static final String LANGUAGE = "language";
    public static final String TURN_TIMER = "turnTimer";
    public static final String SOUND_EFFECTS = "soundEffects";
    public static final String MUSIC = "music";
    public static final String COMIC_EFFECTS = "effects";
    public static final String BACKGROUND = "background";
    /** The color-blind mode; off unless it was switched on. */
    public static final String COLOR_HELP = "colorHelp";
    /** Reading the game aloud; off unless it was switched on. */
    public static final String READ_ALOUD = "readAloud";
    /** How the board is looked at: FLAT (from above) or RAISED (3D); FLAT unless RAISED was chosen. */
    public static final String BOARD_VIEW = "boardView";
    /** The look of the board itself: LIGHT or BLACK; LIGHT unless BLACK was chosen. */
    public static final String BOARD_LOOK = "boardLook";
    /** The look of the small map of the 3D view: FLAT or ROUND; FLAT unless ROUND was chosen. */
    public static final String MINIMAP = "minimap";
    /** The switch of the worlds of the board; off unless it was switched on. */
    public static final String WORLDS = "worlds";
    /** The world of the board, by its name; the classic board unless another world was chosen. */
    public static final String WORLD = "world";
    /** The weather over the worlds: OFF, RAIN, SNOW or STORM; off unless another was chosen. */
    public static final String WEATHER = "weather";
    /** How fast the game is read aloud: SLOW, NORMAL or FAST; NORMAL unless another one was chosen. */
    public static final String READ_SPEED = "readSpeed";
    /** How loud the sound effects are, 0 (silent) to 1. */
    public static final String EFFECTS_VOLUME = "effectsVolume";
    /** How loud the music is, 0 (silent) to 1. */
    public static final String MUSIC_VOLUME = "musicVolume";
    /** How fast the panthers and the effects move, 0.5 (slow) to 1.5 (fast); 1 is normal. */
    public static final String ANIMATION_SPEED = "animationSpeed";
    /** Whether the board shakes a little on thunder and when a panther cracks. */
    public static final String SCREEN_SHAKE = "screenShake";
    /** Set once the tutorial was offered the first time the game opened (round 2). */
    public static final String TUTORIAL_OFFERED = "tutorialOffered";
    /** Set once the tutorial was played to its last step, so the Rules window offers to revisit it. */
    public static final String TUTORIAL_DONE = "tutorialDone";
    /** Set once the tutorial of the Practice screen was shown, the first time Practice opened. */
    public static final String PRACTICE_SHOWN = "practiceShown";
    /** Where the music comes from: SOUNDTRACK, THEMES, BOTH or OFF. */
    public static final String MUSIC_SOURCE = "musicSource";
    /** Whether the songs play in a random order. */
    public static final String SHUFFLE = "shuffle";
    /** Whether a song plays again and again. */
    public static final String REPEAT = "repeat";
    /** The song that played when the game closed and how far it had come: its file, "|" and the milliseconds. */
    public static final String MUSIC_PLACE = "musicPlace";
    /**
     * The start of the name under which the music choice of a logged-in player is kept on this computer; the name
     * of the player in small letters follows. The value is the source, whether the order is random, whether the
     * song repeats, and the file of the chosen song, with "|" between them.
     */
    public static final String MUSIC_OF = "musicOf.";

    private final Path file;
    private final Properties values = new Properties();

    /**
     * Use {@link #load(Path)}.
     *
     * @param file the settings file
     */
    private Settings(Path file) {
        this.file = file;
    }

    /**
     * Reads the saved choices. A missing or damaged file is not an error: the settings are then empty and every
     * question about them answers with its default.
     *
     * @param folder the data folder
     * @return the settings of the last run
     */
    public static Settings load(Path folder) {
        Settings settings = new Settings(folder.resolve(FILE_NAME));
        if (Files.exists(settings.file)) {
            try (Reader reader = Files.newBufferedReader(settings.file, StandardCharsets.UTF_8)) {
                settings.values.load(reader);
            } catch (IOException | IllegalArgumentException ignored) {
                settings.values.clear();
            }
        }
        return settings;
    }

    /**
     * @param key one of the names above
     * @return {@code true} if a choice was saved under this name
     */
    public boolean contains(String key) {
        return values.getProperty(key) != null;
    }

    /**
     * @param key      one of the names above
     * @param fallback the answer if nothing was saved
     * @return the saved choice
     */
    public String get(String key, String fallback) {
        return values.getProperty(key, fallback);
    }

    /**
     * @param key one of the names above
     * @return {@code false} only if the choice was saved as switched off (everything is on by default)
     */
    public boolean isOn(String key) {
        return !"false".equals(values.getProperty(key));
    }

    /**
     * @param key one of the names above
     * @return {@code true} only if the choice was saved as switched on (for the choices that are off by default)
     */
    public boolean isSwitchedOn(String key) {
        return "true".equals(values.getProperty(key));
    }

    /**
     * @param key   one of the names above
     * @param value the choice to remember
     */
    public void set(String key, String value) {
        values.setProperty(key, value);
    }

    /**
     * @param key one of the names above
     * @param on  the choice to remember
     */
    public void set(String key, boolean on) {
        values.setProperty(key, String.valueOf(on));
    }

    /**
     * Writes the choices to the data folder.
     *
     * @return {@code false} if they could not be written (they then last until the program is closed)
     */
    public boolean save() {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                values.store(writer, "Panther Ludo settings");
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Name of the folder next to the program that holds the admin account and the game history. */
    private static final String DATA_FOLDER = "data";
    /** Name of the folder of the ready-to-run game (the JAR with its launchers). */
    private static final String APP_FOLDER = "ludoAPP";

    /** Another data folder for this run only (the automated screen test), or {@code null}. */
    private static volatile Path dataDirectoryForThisRun;

    /**
     * @return the {@code data} folder next to the program (not created here), or the folder chosen for this run
     */
    public static Path dataDirectory() {
        Path chosen = dataDirectoryForThisRun;
        return chosen != null ? chosen : programDirectory().resolve(DATA_FOLDER);
    }

    /**
     * Uses another data folder for this run only, so the automated screen test never changes the players' games,
     * questions or settings. Must be called before anything reads the data folder.
     *
     * @param folder the data folder of this run
     */
    public static void useDataDirectoryForThisRun(Path folder) {
        dataDirectoryForThisRun = folder;
    }

    /**
     * The folder whose {@code data} folder keeps the history, the questions, the settings and the admin account
     * (NFR-39):
     * <ul>
     *     <li>when the game runs from its JAR: the folder of the JAR, so the game and its data travel together;</li>
     *     <li>when it runs from compiled classes (in the IDE or with Maven): the project's {@code ludoAPP} folder, so
     *         every way of starting the game reads and saves the same games;</li>
     *     <li>otherwise the current working directory.</li>
     * </ul>
     *
     * @return the program folder
     */
    public static Path programDirectory() {
        try {
            Path location = Path.of(Settings.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(location)) {
                return location.getParent();
            }
            for (Path folder = location; folder != null; folder = folder.getParent()) {
                Path app = folder.resolve(APP_FOLDER);
                if (Files.isDirectory(app)) {
                    return app;
                }
            }
        } catch (URISyntaxException | SecurityException | NullPointerException | IllegalArgumentException ignored) {
            // Fall back to the working directory.
        }
        Path working = Path.of("").toAbsolutePath();
        return Files.isDirectory(working.resolve(APP_FOLDER)) ? working.resolve(APP_FOLDER) : working;
    }
}
