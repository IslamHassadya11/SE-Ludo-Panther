package view;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the file window of the game: folders first and only files of the offered kinds, six on a page with keys
 * that turn the page, the keys of the kinds, opening a file that is there, and saving under the ending of the chosen
 * kind.
 */
class FileWindowTest {

    @TempDir
    Path folder;

    private static final List<FileWindow.Kind> KINDS = List.of(new FileWindow.Kind("CSV", "csv"),
            new FileWindow.Kind("Excel", "xlsx"));

    private void fill() throws Exception {
        Files.createDirectory(folder.resolve("Course material"));
        for (String name : List.of("b.csv", "a.csv", "c.xlsx", "d.csv", "e.xlsx", "f.csv", "g.csv", "notes.pdf",
                ".hidden.csv")) {
            Files.writeString(folder.resolve(name), "x".repeat(2048));
        }
    }

    /**
     * The folder comes first, then the files of the offered kinds by name, six on a page; the other files and the
     * hidden ones are not shown, and the keys turn the page and choose a kind.
     */
    @Test
    void theListShowsTheOfferedKindsInPages() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        fill();
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            FileWindow.Pane pane = new FileWindow.Pane(new JDialog(), KINDS, 0, null, 1f);
            pane.enter(folder);
            seen.add(pane.shownNames());
            seen.add(pane.pageText());
            seen.add(pane.hintText());
            seen.add(pane.pagerKeys().get(0).isEnabled());
            pane.pagerKeys().get(1).doClick();
            seen.add(pane.shownNames());
            seen.add(pane.pagerKeys().get(1).isEnabled());
            // The keys: CSV and Excel, CSV, Excel.
            seen.add(pane.kindKeys().size());
            pane.kindKeys().get(2).doClick();
            seen.add(pane.shownNames());
            seen.add(pane.hintText());
        });
        assertAll(
                () -> assertEquals(List.of("Course material", "a.csv", "b.csv", "c.xlsx", "d.csv", "e.xlsx"),
                        seen.get(0)),
                () -> assertEquals("Page 1 of 2", seen.get(1)),
                () -> assertEquals("Only CSV and Excel files are shown.", seen.get(2)),
                () -> assertEquals(false, seen.get(3), "there is no page before the first"),
                () -> assertEquals(List.of("f.csv", "g.csv"), seen.get(4)),
                () -> assertEquals(false, seen.get(5), "there is no page after the last"),
                () -> assertEquals(3, seen.get(6)),
                () -> assertEquals(List.of("Course material", "c.xlsx", "e.xlsx"), seen.get(7)),
                () -> assertEquals("Only Excel files are shown.", seen.get(8)),
                () -> assertEquals("2 KB", FileWindow.sizeText(2048)),
                () -> assertEquals("1.5 MB", FileWindow.sizeText(1536 * 1024)));
    }

    /**
     * Opening takes a file that is there and refuses a name that is not; a folder typed as the name is entered.
     */
    @Test
    void openingNeedsAFileThatIsThere() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        fill();
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            FileWindow.Pane pane = new FileWindow.Pane(new JDialog(), KINDS, 0, null, 1f);
            pane.choose(folder.resolve("nothing.csv"));
            pane.approve();
            seen.add(pane.chosen());
            seen.add(pane.hintText());
            pane.choose(folder.resolve("Course material"));
            pane.approve();
            seen.add(pane.folder());
            seen.add(pane.chosen());
            pane.choose(folder.resolve("d.csv"));
            seen.add(pane.folder());
            pane.approve();
            seen.add(pane.chosen());
        });
        assertAll(
                () -> assertNull(seen.get(0)),
                () -> assertEquals("There is no such file here.", seen.get(1)),
                () -> assertEquals(folder.resolve("Course material").toAbsolutePath().normalize(), seen.get(2)),
                () -> assertNull(seen.get(3)),
                () -> assertEquals(folder.toAbsolutePath().normalize(), seen.get(4)),
                () -> assertEquals(folder.resolve("d.csv").toAbsolutePath().normalize(), seen.get(5)));
    }

    /**
     * Saving gives the name the ending of the chosen kind, says where the file will go, and follows the kind keys.
     */
    @Test
    void savingGivesTheEndingOfTheChosenKind() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        List<FileWindow.Kind> kinds = List.of(new FileWindow.Kind("Excel", "xlsx"), new FileWindow.Kind("CSV", "csv"),
                new FileWindow.Kind("PDF", "pdf"));
        List<Object> seen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            FileWindow.Pane pane = new FileWindow.Pane(new JDialog(), kinds, 2, "lecturer_report.csv", 1f);
            pane.enter(folder);
            seen.add(pane.hintText());
            pane.kindKeys().get(0).doClick();
            seen.add(pane.hintText());
            pane.kindKeys().get(2).doClick();
            pane.approve();
            seen.add(pane.chosen());
            FileWindow.Pane other = new FileWindow.Pane(new JDialog(), kinds, 0, "x", 1f);
            other.choose(folder.resolve("games.csv"));
            seen.add(other.hintText());
            other.approve();
            seen.add(other.chosen());
        });
        String name = folder.getFileName().toString();
        assertAll(
                () -> assertEquals("It will be saved as lecturer_report.pdf in " + name + ".", seen.get(0)),
                () -> assertEquals("It will be saved as lecturer_report.xlsx in " + name + ".", seen.get(1)),
                () -> assertEquals(folder.resolve("lecturer_report.pdf").toAbsolutePath().normalize(), seen.get(2)),
                () -> assertEquals("It will be saved as games.csv in " + name + ".", seen.get(3),
                        "choosing a file chooses the kind of its ending"),
                () -> assertEquals(folder.resolve("games.csv").toAbsolutePath().normalize(), seen.get(4)));
    }
}
