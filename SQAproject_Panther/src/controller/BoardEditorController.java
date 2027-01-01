package controller;

import model.Admin;
import model.Board;
import model.BoardDesign;
import model.BoardLibrary;
import model.Dice;
import model.Game;
import model.Player;
import model.QuestionBank;
import model.Square;
import model.Surprise;
import view.Assets;
import view.BoardEditorPanel;
import view.BoardFileWindows;
import view.FileWindow;
import view.GamePanel;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Runs the board editor of the admin: takes what the admin does in its two panels to the board of the running test
 * game and to the library of saved boards, and opens its windows for boards that come in and go out. A board keeps
 * the numbers of its level: no more question squares, surprise squares and stars than the level has.
 */
final class BoardEditorController implements BoardEditorPanel.Listener {

    /**
     * What the editor needs from the rest of the program.
     */
    interface Host {

        /**
         * Test panel was pressed: the test panel comes back in the place of the editor.
         */
        void showTestPanel();

        /**
         * Starts a normal match on a board of the editor, with the players of the test game.
         *
         * @param design the board
         * @param setups the players
         */
        void play(BoardDesign design, List<Player.Setup> setups);

        /**
         * Asks the Panther server for a short share code of a board.
         *
         * @param shareCode the share code of the board
         * @param then      told the short code, or {@code null} if the server gave none
         */
        default void shortCodeFor(String shareCode, java.util.function.Consumer<String> then) {
            then.accept(null);
        }

        /**
         * Asks the Panther server for the board of a short share code.
         *
         * @param shortCode the short code
         * @param then      told the share code of the board, or {@code null} if the server gave none
         */
        default void shareCodeOf(String shortCode, java.util.function.Consumer<String> then) {
            then.accept(null);
        }
    }

    private final Admin admin;
    private final BoardLibrary library;
    private final Host host;
    private Game game;
    private GamePanel screen;
    private BoardEditorPanel.Tools tools;
    private BoardEditorPanel.Side side;

    /**
     * @param admin   the admin account, which knows whether the admin is logged in
     * @param library the saved boards
     * @param host    what the editor needs from the rest of the program
     */
    BoardEditorController(Admin admin, BoardLibrary library, Host host) {
        this.admin = admin;
        this.library = library;
        this.host = host;
    }

    /**
     * Opens the editor beside the board of a test game, in the place of the test panel.
     *
     * @param gameScreen the game screen
     * @param match      the running test game
     */
    void open(GamePanel gameScreen, Game match) {
        close();
        game = match;
        screen = gameScreen;
        tools = new BoardEditorPanel.Tools(match.state(), this);
        side = new BoardEditorPanel.Side(match.state(), this);
        gameScreen.setTestControls(tools);
        gameScreen.setEditorSide(side);
        gameScreen.setTestBanner(Assets.Texts.get("editor.banner"));
    }

    /**
     * Takes the editor off the screen; the game screen gets its own side back.
     */
    void close() {
        if (tools != null) {
            tools.close();
            side.close();
            screen.setEditorSide(null);
            screen.setTestBanner(null);
        }
        tools = null;
        side = null;
        game = null;
        screen = null;
    }

    /**
     * @return {@code true} while the editor is on the screen
     */
    boolean isOpen() {
        return tools != null;
    }

    /**
     * @return the panel with the name of the board and its keys, or {@code null} while the editor is closed
     */
    BoardEditorPanel.Side side() {
        return side;
    }

    private boolean mayEdit() {
        return game != null && !game.isOver() && game.isTestGame() && admin.isAdmin();
    }

    @Override
    public void squareChosen(Square square, Square.Type type, Game.Level questionLevel) {
        if (!mayEdit()) {
            return;
        }
        // A board never gets more of a kind than its level has; changing a square of the same kind adds nothing.
        BoardDesign now = BoardDesign.of("board", game.board());
        Game.Level level = game.level();
        boolean adds = square.type() != type;
        String full = type == Square.Type.QUESTION && adds && now.questions() >= level.questionSquares()
                ? Assets.Texts.get("editor.full.QUESTION", level.questionSquares())
                : type == Square.Type.SURPRISE && adds && now.surprises() >= level.surpriseSquares()
                ? Assets.Texts.get("editor.full.SURPRISE", level.surpriseSquares())
                : type == Square.Type.STAR && adds && now.stars() >= level.protectionSquares()
                ? Assets.Texts.get("editor.full.STAR", level.protectionSquares()) : null;
        if (full != null) {
            side.showNote(full, false);
            return;
        }
        Game.TestControls.Outcome outcome = game.testControls().changeSquare(square, type, questionLevel);
        if (!outcome.isDone()) {
            side.showNote(Assets.Texts.get(outcome == Game.TestControls.Outcome.NOT_NOW ? "editor.notNow"
                    : "editor.fixedSquare"), false);
        }
    }

    @Override
    public void squarePainted(Square square, Integer rgb, boolean picture) {
        if (!mayEdit()) {
            return;
        }
        int place = game.board().sharedTrack().indexOf(square);
        // The start squares, the arrows and the home lanes keep the color of their player.
        if (place < 0 || square.type() == Square.Type.START || square.type() == Square.Type.ARROW) {
            side.showNote(Assets.Texts.get("editor.fixedSquare"), false);
            return;
        }
        game.testControls().changeLook(game.board().look().withSquare(place, rgb, picture));
    }

    @Override
    public void lookKindChosen(model.BoardLook.Kind kind, Integer rgb) {
        if (mayEdit()) {
            game.testControls().changeLook(game.board().look().withKind(kind, rgb));
        }
    }

    @Override
    public void lookCleared() {
        if (mayEdit()) {
            game.testControls().changeLook(model.BoardLook.NONE);
        }
    }

    @Override
    public void testPanelChosen() {
        host.showTestPanel();
    }

    /**
     * @param name the name typed for the board
     * @return the board on screen under that name, or empty after telling the admin what is wrong with the name
     */
    private Optional<BoardDesign> design(String name) {
        try {
            return Optional.of(BoardDesign.of(name, game.board()));
        } catch (IllegalArgumentException e) {
            side.showNote(Assets.Texts.get("editor.badName", BoardDesign.MAX_NAME), false);
            return Optional.empty();
        }
    }

    @Override
    public void saveChosen(String name) {
        if (!mayEdit()) {
            return;
        }
        design(name).filter(BoardDesign::isPlayable).ifPresent(design -> {
            try {
                library.save(design);
                side.showNote(Assets.Texts.get("editor.saved", design.name()), true);
            } catch (UncheckedIOException e) {
                side.showNote(Assets.Texts.get("editor.saveFailed"), false);
            }
        });
    }

    @Override
    public void playChosen(String name) {
        if (!mayEdit()) {
            return;
        }
        design(name).filter(BoardDesign::isPlayable).ifPresent(design -> {
            List<Player.Setup> setups = new ArrayList<>();
            for (Player player : game.players()) {
                setups.add(new Player.Setup(player.name(), player.color(), player.computer().orElse(null)));
            }
            host.play(design, setups);
        });
    }

    @Override
    public void exportChosen(String name) {
        if (!mayEdit()) {
            return;
        }
        Optional<BoardDesign> named = design(name);
        if (named.isEmpty()) {
            return;
        }
        BoardDesign design = named.get();
        Optional<BoardFileWindows.ExportChoice> choice = BoardFileWindows.askExport(screen, design, game.state(),
                library.boards().size());
        if (choice.isEmpty()) {
            return;
        }
        if (choice.get().how() == BoardFileWindows.How.CODE) {
            shareWithCode(design);
            return;
        }
        boolean one = choice.get().what() == BoardFileWindows.What.THIS_BOARD;
        exportToFile(design, one ? List.of(design) : library.boards());
    }

    @Override
    public void codeChosen(String name) {
        if (!mayEdit()) {
            return;
        }
        design(name).ifPresent(this::shareWithCode);
    }

    /**
     * Shares a board with a code: the Panther server keeps the board and gives a short code of six signs, which
     * goes into the box of the side panel. A share code exists only while the server answers; when it does not,
     * the board goes to a file instead.
     *
     * @param design the board
     */
    private void shareWithCode(BoardDesign design) {
        BoardEditorPanel.Side asked = side;
        String longCode = design.shareCode();
        asked.showNote(Assets.Texts.get("editor.codeAsked"), true);
        host.shortCodeFor(longCode, made -> {
            if (side != asked) {
                return;
            }
            if (made != null) {
                asked.showShortCode(made, longCode);
                asked.showNote(Assets.Texts.get("editor.shortCodeIsBelow"), true);
            } else {
                asked.showNote(Assets.Texts.get("editor.noServerCode"), false);
                exportToFile(design, List.of(design));
            }
        });
    }

    /**
     * Writes boards to a board file the user picks.
     *
     * @param design the board on screen, which names the file when it is the only one
     * @param boards the boards to write
     */
    private void exportToFile(BoardDesign design, List<BoardDesign> boards) {
        boolean one = boards.size() == 1 && boards.get(0) == design;
        String suggested = (one ? design.name() : Assets.Texts.get("boards.fileNameAll"))
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "_") + BoardLibrary.EXTENSION;
        Optional<Path> target = FileWindow.save(screen, Assets.Texts.get("boards.export.title"),
                Assets.Texts.get("boards.fileKind"), BoardLibrary.EXTENSION.substring(1), suggested);
        if (target.isEmpty()) {
            return;
        }
        try {
            BoardLibrary.export(target.get(), boards);
            side.showNote(Assets.Texts.get(boards.size() == 1 ? "editor.exportedOne" : "editor.exported",
                    boards.size(), target.get().getFileName()), true);
        } catch (UncheckedIOException e) {
            side.showNote(Assets.Texts.get("editor.exportFailed"), false);
        }
    }

    @Override
    public void importFileChosen() {
        if (!mayEdit()) {
            return;
        }
        Optional<Path> source = FileWindow.open(screen, Assets.Texts.get("boards.import.title"),
                Assets.Texts.get("boards.fileKind"), BoardLibrary.EXTENSION.substring(1));
        if (source.isEmpty()) {
            return;
        }
        try {
            for (BoardDesign design : BoardLibrary.read(source.get())) {
                bringIn(design, source.get().getFileName().toString());
            }
        } catch (IOException | IllegalArgumentException e) {
            side.showNote(Assets.Texts.get("editor.notABoardFile"), false);
        }
    }

    @Override
    public void importCodeChosen() {
        if (!mayEdit()) {
            return;
        }
        BoardFileWindows.askCode(screen).ifPresent(code -> {
            if (model.SharedBoards.looksShort(code)) {
                // A short code: the Panther server knows the board it stands for.
                BoardEditorPanel.Side asked = side;
                host.shareCodeOf(model.SharedBoards.tidy(code), found -> {
                    if (side != asked) {
                        return;
                    }
                    if (found == null) {
                        asked.showNote(Assets.Texts.get("editor.unknownShortCode"), false);
                    } else {
                        openShareCode(found);
                    }
                });
                return;
            }
            openShareCode(code);
        });
    }

    /**
     * Opens the board of a share code, or says that the text is no share code of a board.
     */
    private void openShareCode(String code) {
        try {
            bringIn(BoardDesign.fromShareCode(code, Assets.Texts.get("boards.sharedName")),
                    Assets.Texts.get("boards.fromCode"));
        } catch (IllegalArgumentException e) {
            side.showNote(Assets.Texts.get("editor.badCode"), false);
        }
    }

    /**
     * Shows a board that comes in, keeps it the way the admin chooses, and puts it on the board on screen when it
     * is of the level of the test game.
     */
    private void bringIn(BoardDesign design, String source) {
        boolean taken = library.find(design.name()).isPresent();
        Optional<BoardFileWindows.ImportChoice> choice = BoardFileWindows.askImport(screen, design, preview(design),
                source, taken, library.freeName(design.name()));
        if (choice.isEmpty()) {
            return;
        }
        try {
            BoardDesign kept = design;
            if (choice.get() == BoardFileWindows.ImportChoice.KEEP_BOTH) {
                kept = library.saveAsNew(design);
            } else {
                library.save(design);
            }
            if (game.testControls().applyDesign(kept).isDone()) {
                side.setBoardName(kept.name());
                side.showNote(Assets.Texts.get("editor.imported", kept.name()), true);
            } else {
                side.showNote(Assets.Texts.get("editor.importedOtherLevel", kept.name(),
                        Assets.Texts.level(kept.level())), true);
            }
        } catch (UncheckedIOException e) {
            side.showNote(Assets.Texts.get("editor.saveFailed"), false);
        }
    }

    /**
     * @param design a board
     * @return a match of four players on that board, only for its picture
     */
    static Game.State preview(BoardDesign design) {
        SplittableRandom rng = new SplittableRandom(1);
        Board board = Board.build(design.level(), rng);
        design.applyTo(board);
        List<Player.Setup> players = new ArrayList<>();
        for (int i = 0; i < Board.Seat.values().length; i++) {
            players.add(new Player.Setup("P" + (i + 1), Player.Color.PRESETS.get(i)));
        }
        return Game.testGame(design.level(), board, players, Dice.forLevel(design.level(), rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES),
                level -> QuestionBank.startingQuestions().get(0), () -> Surprise.BACK_THREE, rng,
                Clock.systemUTC()).state();
    }
}
