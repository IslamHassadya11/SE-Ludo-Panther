package model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The boards the admin saved in the board editor, kept in one text file in the data folder, one board on a line. It
 * also writes and reads board files, which hold one or more boards and can be sent to a friend or kept as a backup.
 */
public final class BoardLibrary {

    /** The name of the file of saved boards in the data folder. */
    public static final String FILE = "boards.txt";
    /** The ending of a board file. */
    public static final String EXTENSION = ".board";
    /** The first line of a board file. */
    private static final String HEADER = "PANTHER LUDO BOARDS 1";

    private final Path file;

    /**
     * @param folder the data folder
     */
    public BoardLibrary(Path folder) {
        this.file = folder.resolve(FILE);
    }

    /**
     * @return the saved boards, in the order they were saved; lines that are not boards are left out
     */
    public List<BoardDesign> boards() {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return List.of();
        }
    }

    private static List<BoardDesign> parse(List<String> lines) {
        List<BoardDesign> boards = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.equals(HEADER)) {
                continue;
            }
            try {
                boards.add(BoardDesign.decode(line));
            } catch (IllegalArgumentException e) {
                // A damaged line: the other boards are still read.
            }
        }
        return boards;
    }

    /**
     * @param name the name of a board
     * @return the saved board with that name, whatever the case of its letters
     */
    public Optional<BoardDesign> find(String name) {
        return boards().stream().filter(b -> b.name().equalsIgnoreCase(name.strip())).findFirst();
    }

    /**
     * Saves a board. A saved board with the same name is replaced and keeps its place.
     *
     * @param design the board
     * @throws UncheckedIOException if the file cannot be written
     */
    public void save(BoardDesign design) {
        List<BoardDesign> boards = new ArrayList<>(boards());
        boolean replaced = false;
        for (int i = 0; i < boards.size(); i++) {
            if (boards.get(i).name().equalsIgnoreCase(design.name())) {
                boards.set(i, design);
                replaced = true;
            }
        }
        if (!replaced) {
            boards.add(design);
        }
        write(file, boards, false);
    }

    /**
     * Saves a board next to the boards that are there: if its name is taken it gets the next free number after its
     * name, as in "Haifa Run 2".
     *
     * @param design the board
     * @return the board as it was saved, under its new name if it got one
     * @throws UncheckedIOException if the file cannot be written
     */
    public BoardDesign saveAsNew(BoardDesign design) {
        BoardDesign kept = design.named(freeName(design.name()));
        save(kept);
        return kept;
    }

    /**
     * @param name the name a board should get
     * @return that name if no saved board has it, otherwise the name with the next free number after it
     */
    public String freeName(String name) {
        if (find(name).isEmpty()) {
            return name.strip();
        }
        for (int number = 2; ; number++) {
            String ending = " " + number;
            String base = name.strip();
            if (base.length() + ending.length() > BoardDesign.MAX_NAME) {
                base = base.substring(0, BoardDesign.MAX_NAME - ending.length()).stripTrailing();
            }
            if (find(base + ending).isEmpty()) {
                return base + ending;
            }
        }
    }

    /**
     * Writes boards to a board file.
     *
     * @param target the file to write
     * @param boards the boards
     * @throws UncheckedIOException if the file cannot be written
     */
    public static void export(Path target, List<BoardDesign> boards) {
        write(target, boards, true);
    }

    /**
     * Reads the boards of a board file.
     *
     * @param source the file
     * @return its boards
     * @throws IOException              if the file cannot be read
     * @throws IllegalArgumentException if the file is not a board file or has no board in it
     */
    public static List<BoardDesign> read(Path source) throws IOException {
        List<String> lines = Files.readAllLines(source, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).strip().equals(HEADER)) {
            throw new IllegalArgumentException("Not a board file");
        }
        List<BoardDesign> boards = parse(lines);
        if (boards.isEmpty()) {
            throw new IllegalArgumentException("The board file has no board in it");
        }
        return boards;
    }

    private static void write(Path target, List<BoardDesign> boards, boolean header) {
        List<String> lines = new ArrayList<>();
        if (header) {
            lines.add(HEADER);
        }
        boards.forEach(board -> lines.add(board.encode()));
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.write(target, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
