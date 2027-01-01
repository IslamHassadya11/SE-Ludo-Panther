package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * The songs of the game's own soundtrack: the MP3 files in the {@code music} folder next to the game. The file
 * {@code songs.txt} in that folder gives their order, title, artist and cover, one song a line:
 * {@code file | title | artist | cover}. The cover is a picture in the {@code covers} folder inside the music folder;
 * a song may have none. A file that is not in the list comes after the others, named after its file.
 * <p>The JAR file holds the same folder, so the songs play also when the JAR file is run alone; a {@code music}
 * folder next to the game is used first.</p>
 */
public final class SongList {

    /** The folder of the songs, next to the game. */
    public static final String FOLDER = "music";
    /** The list of the songs in that folder. */
    public static final String LIST_FILE = "songs.txt";
    /** The folder of the covers, inside the music folder. */
    public static final String COVERS = "covers";

    /**
     * One song.
     *
     * @param title  its title
     * @param artist who made it, or an empty text
     * @param file   its MP3 file
     * @param cover  its cover picture, or {@code null} when it has none
     */
    public record Song(String title, String artist, Path file, Path cover) {

        /**
         * A song without a cover.
         *
         * @param title  its title
         * @param artist who made it, or an empty text
         * @param file   its MP3 file
         */
        public Song(String title, String artist, Path file) {
            this(title, artist, file, null);
        }
    }

    private SongList() {
    }

    /**
     * @return the music folder with the list of our songs: next to the game, or in the folder above it when the game
     *         runs from its classes;
     *         without one, the music folder inside the JAR file
     */
    public static Path folder() {
        Path program = Settings.programDirectory();
        for (Path at = program; at != null; at = at.getParent()) {
            // Only our own music folder counts: it has the list of the songs. On Windows a Music folder of the
            // computer, for example the one in the user's folder, would also match the name music.
            if (Files.isRegularFile(at.resolve(FOLDER).resolve(LIST_FILE))) {
                return at.resolve(FOLDER);
            }
        }
        Path inside = insideJar();
        return inside != null ? inside : program.resolve(FOLDER);
    }

    /**
     * @return the music folder inside the JAR file the game runs from, or {@code null} when there is none
     */
    private static Path insideJar() {
        try {
            java.net.URL list = SongList.class.getResource("/" + FOLDER + "/" + LIST_FILE);
            if (list == null || !"jar".equals(list.getProtocol())) {
                return null;
            }
            java.net.URI uri = list.toURI();
            java.nio.file.FileSystem jar;
            try {
                jar = java.nio.file.FileSystems.newFileSystem(uri, java.util.Map.of());
            } catch (java.nio.file.FileSystemAlreadyExistsException open) {
                jar = java.nio.file.FileSystems.getFileSystem(uri);
            }
            return jar.getPath("/" + FOLDER);
        } catch (IOException | java.net.URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Reads the songs of a folder.
     *
     * @param folder the music folder
     * @return the songs in their order; empty if the folder is missing
     */
    public static List<Song> read(Path folder) {
        List<Song> songs = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        // Where the folder cannot be listed (a game run in a browser reads its files from the web), the songs of
        // the list are still found by their names.
        boolean listed = true;
        try (Stream<Path> all = Files.list(folder)) {
            all.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp3")).sorted()
                    .forEach(files::add);
        } catch (IOException | SecurityException | UnsupportedOperationException e) {
            listed = false;
        }
        Path list = folder.resolve(LIST_FILE);
        if (Files.isRegularFile(list)) {
            try {
                for (String line : Files.readAllLines(list, StandardCharsets.UTF_8)) {
                    String[] parts = line.split("\\|");
                    if (parts.length < 2 || line.isBlank()) {
                        continue;
                    }
                    // Found by its name among the files, so a name the computer cannot write still matches.
                    String name = parts[0].strip();
                    Path file = files.stream().filter(f -> f.getFileName().toString().equals(name)).findFirst()
                            .orElse(null);
                    if (file == null && !listed && Files.isRegularFile(folder.resolve(name))) {
                        file = folder.resolve(name);
                    }
                    if (file != null) {
                        files.remove(file);
                        Path cover = parts.length > 3 && !parts[3].isBlank()
                                ? folder.resolve(COVERS).resolve(parts[3].strip()) : null;
                        songs.add(new Song(parts[1].strip(), parts.length > 2 ? parts[2].strip() : "", file,
                                cover != null && Files.isRegularFile(cover) ? cover : null));
                    }
                }
            } catch (IOException e) {
                // Without the list the songs are named after their files.
            }
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            songs.add(new Song(name.substring(0, name.length() - 4).strip(), "", file));
        }
        return songs;
    }
}
