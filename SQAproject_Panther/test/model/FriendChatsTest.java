package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The chats between friends as the server keeps them: the lines of a talk with their numbers, the new lines of
 * each of the two, the mute, the most lines a talk keeps, and the file.
 */
class FriendChatsTest {

    @TempDir
    Path folder;

    /**
     * Two friends have one talk. Each sees how many lines of the other are new; reading the talk makes them read,
     * and only lines after the last one a player has are handed out.
     */
    @Test
    void aTalkItsNewLinesAndReadingIt() {
        FriendChats chats = new FriendChats(folder);
        FriendChats.Line first = chats.add("Dana", "Omar", "hello");
        chats.add("Omar", "dana", "hi Dana");
        chats.add("Omar", "Dana", "rematch?");
        int forDana = chats.unread("Dana", "Omar");
        int forOmar = chats.unread("Omar", "Dana");
        List<FriendChats.Line> whole = chats.read("DANA", "omar", 0);
        List<FriendChats.Line> later = chats.read("Dana", "Omar", 2);
        assertAll(
                () -> assertEquals(1, first.number()),
                () -> assertEquals(2, forDana, "the two lines of Omar"),
                () -> assertEquals(0, forOmar, "who writes has read the talk up to the own line"),
                () -> assertEquals(List.of("hello", "hi Dana", "rematch?"), whole.stream().map(FriendChats.Line::text)
                        .toList()),
                () -> assertEquals(List.of("Dana", "Omar", "Omar"), whole.stream().map(FriendChats.Line::from)
                        .toList()),
                () -> assertEquals(List.of(3L), later.stream().map(FriendChats.Line::number).toList()),
                () -> assertEquals(0, chats.unread("Dana", "Omar"), "read now"),
                () -> assertEquals(0, chats.unread("Dana", List.of("Omar", "Zed"))),
                () -> assertTrue(chats.read("Dana", "Zed", 0).isEmpty(), "no talk with Zed yet"));
    }

    /**
     * A muted friend can still write, but the player is not told about the new lines until the mute is taken off.
     */
    @Test
    void aMutedFriendIsNotCounted() {
        FriendChats chats = new FriendChats(folder);
        chats.mute("Dana", "Omar", true);
        chats.add("Omar", "Dana", "hello?");
        chats.add("Zed", "Dana", "hi");
        int muted = chats.unread("Dana", List.of("Omar", "Zed"));
        chats.mute("Dana", "omar", false);
        assertAll(
                () -> assertEquals(1, muted, "only the line of Zed"),
                () -> assertFalse(chats.isMuted("Dana", "Omar")),
                () -> assertFalse(chats.isMuted("Omar", "Dana"), "a mute is one-sided"),
                () -> assertEquals(2, chats.unread("Dana", List.of("Omar", "Zed"))));
    }

    /**
     * A talk keeps its newest lines, and everything comes back from the file: the lines in any language, what was
     * read and the mutes. The file does not hold the words as plain text.
     */
    @Test
    void theTalksComeBackFromTheFile() throws Exception {
        FriendChats chats = new FriendChats(folder);
        for (int i = 1; i <= FriendChats.LINES_KEPT + 5; i++) {
            chats.add("Dana", "Omar", "line " + i);
        }
        chats.add("Omar", "Dana", "שלום | مرحبا, привет: ok");
        chats.mute("Omar", "Dana", true);
        FriendChats again = new FriendChats(folder);
        List<FriendChats.Line> lines = again.read("Omar", "Dana", 0);
        String file = Files.readString(folder.resolve("chats.txt"));
        assertAll(
                () -> assertEquals(FriendChats.LINES_KEPT, lines.size()),
                () -> assertEquals("line 7", lines.get(0).text()),
                () -> assertEquals("שלום | مرحبا, привет: ok", lines.get(lines.size() - 1).text()),
                () -> assertEquals(FriendChats.LINES_KEPT + 6, lines.get(lines.size() - 1).number()),
                () -> assertTrue(again.isMuted("Omar", "Dana")),
                () -> assertEquals(1, again.unread("Dana", "Omar")),
                () -> assertEquals(FriendChats.LINES_KEPT + 7, again.add("Dana", "Omar", "next").number()),
                () -> assertFalse(file.contains("line 7")));
    }

    /**
     * A file that cannot be read is ignored: the server starts with no chats and writes a good file again.
     */
    @Test
    void aBrokenFileIsIgnored() throws Exception {
        Files.writeString(folder.resolve("chats.txt"), "L !!! x y z\nnonsense\nR a\n");
        FriendChats chats = new FriendChats(folder);
        chats.add("Dana", "Omar", "hello");
        assertEquals(1, new FriendChats(folder).read("Omar", "Dana", 0).size());
    }
}
