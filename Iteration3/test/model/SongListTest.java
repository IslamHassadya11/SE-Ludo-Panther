package model;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the list of the game's own songs (F18): the songs of the music folder, named by songs.txt.
 */
class SongListTest {

    @TempDir
    Path folder;

    /**
     * The songs come in the order of songs.txt, with their titles and artists.
     */
    @Test
    void theListGivesTheOrderTitlesAndArtists() throws Exception {
        Files.write(folder.resolve("b.mp3"), new byte[]{1});
        Files.write(folder.resolve("a.mp3"), new byte[]{1});
        Files.writeString(folder.resolve(SongList.LIST_FILE),
                "# file | title | artist\nb.mp3 | Song B | Singer B\na.mp3 | Song A | Singer A\n", StandardCharsets.UTF_8);
        List<SongList.Song> songs = SongList.read(folder);
        assertEquals(2, songs.size());
        assertEquals("Song B", songs.get(0).title());
        assertEquals("Singer B", songs.get(0).artist());
        assertEquals("Song A", songs.get(1).title());
        assertEquals(folder.resolve("a.mp3"), songs.get(1).file());
    }

    /**
     * A song without an artist has an empty artist; a file missing from songs.txt is named after the file; a line
     * of a file that is not there is left out.
     */
    @Test
    void songsNotInTheListAndMissingFiles() throws Exception {
        Files.write(folder.resolve("Night Song.mp3"), new byte[]{1});
        Files.write(folder.resolve("x.mp3"), new byte[]{1});
        Files.writeString(folder.resolve(SongList.LIST_FILE), "x.mp3 | X\ngone.mp3 | Gone | Nobody\n",
                StandardCharsets.UTF_8);
        List<SongList.Song> songs = SongList.read(folder);
        assertEquals(List.of("X", "Night Song"), songs.stream().map(SongList.Song::title).toList());
        assertEquals("", songs.get(0).artist());
    }

    /**
     * A song's cover is the picture named in the fourth part of its line, in the covers folder; a song whose picture
     * is not there, or that names none, has no cover.
     */
    @Test
    void theCoverIsThePictureOfTheCoversFolder() throws Exception {
        Files.write(folder.resolve("a.mp3"), new byte[]{1});
        Files.write(folder.resolve("b.mp3"), new byte[]{1});
        Files.write(folder.resolve("c.mp3"), new byte[]{1});
        Files.createDirectories(folder.resolve(SongList.COVERS));
        Files.write(folder.resolve(SongList.COVERS).resolve("a.jpg"), new byte[]{1});
        Files.writeString(folder.resolve(SongList.LIST_FILE),
                "a.mp3 | A | Singer | a.jpg\nb.mp3 | B | Singer | gone.jpg\nc.mp3 | C | Singer\n",
                StandardCharsets.UTF_8);
        List<SongList.Song> songs = SongList.read(folder);
        assertEquals(folder.resolve(SongList.COVERS).resolve("a.jpg"), songs.get(0).cover());
        assertNull(songs.get(1).cover());
        assertNull(songs.get(2).cover());
    }

    /**
     * Without a music folder there are no songs, and the game plays its themes.
     */
    @Test
    void noFolderGivesNoSongs() {
        assertTrue(SongList.read(folder.resolve("none")).isEmpty());
    }
}
