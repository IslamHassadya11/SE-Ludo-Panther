package view;

import model.QuestionBank;
import model.QuestionFile;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The windows of importing and exporting questions in Question Management (FR-65–68):
 * <ul>
 *     <li>choosing the CSV file or Excel workbook to import, or where to save the export and in which of the two
 *         formats (also used for the game history);</li>
 *     <li>the import window: how many questions were read, how many are new, how many are already in the bank, and
 *         every row with an error (its row number and what is wrong), then whether to add the questions or replace
 *         the whole bank. Import is offered only when the model allows it: replacing is refused if fewer than 30
 *         questions, or fewer than 10 of one difficulty, would be left (FR-67).</li>
 * </ul>
 * The window only shows what the model worked out; the controller does the import.
 */
public final class ImportDialog extends JDialog {

    private final JLabel readCount = new JLabel();
    private final JLabel newCount = new JLabel();
    private final JLabel duplicateCount = new JLabel();
    private final JLabel errorCount = new JLabel();
    private final JLabel refusal = new JLabel(" ");
    private final JRadioButton add = new JRadioButton(Assets.Texts.get("import.add"), true);
    private final JRadioButton replace = new JRadioButton(Assets.Texts.get("import.replace"));
    private final Widgets.Button importButton = new Widgets.Button(Assets.Texts.get("import.do"), Theme.neonPurple(), true);
    private final Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner;
    private QuestionBank.ImportPlan plan;
    private QuestionBank.ImportPlan chosen;

    /**
     * @param owner    the admin window
     * @param fileName name of the chosen file
     * @param contents what was read from it
     * @param planner  works out what an import would do in each mode
     */
    private ImportDialog(Window owner, String fileName, QuestionFile.Contents contents,
                         Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner) {
        super(owner, Assets.Texts.get("import.title"), ModalityType.APPLICATION_MODAL);
        this.planner = planner;
        JPanel content = new JPanel(new GridBagLayout());
        content.setBackground(Theme.surface());
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(3, 0, 3, 0);

        JLabel title = new JLabel(Assets.Texts.get("import.title"));
        title.setFont(Theme.Fonts.comicFont(30f, title.getText()));
        title.setForeground(Theme.text());
        content.add(title, c);
        c.gridy++;
        content.add(label(Assets.Texts.get("import.file", fileName), Theme.textMuted(), Theme.Fonts.BASE), c);

        style(readCount, Theme.text());
        style(newCount, Theme.success());
        style(duplicateCount, Theme.textMuted());
        style(errorCount, Theme.error());
        for (JLabel count : List.of(readCount, newCount, duplicateCount, errorCount)) {
            c.gridy++;
            content.add(count, c);
        }
        readCount.setText(Assets.Texts.get("import.read", contents.questions().size() + contents.problems().size()));
        errorCount.setText(Assets.Texts.get("import.errors", contents.problems().size()));

        if (!contents.problems().isEmpty()) {
            c.gridy++;
            content.add(problemList(contents.problems()), c);
        }

        c.gridy++;
        c.insets = new Insets(12, 0, 3, 0);
        content.add(label(Assets.Texts.get("import.how"), Theme.text(), Theme.Fonts.BOLD), c);
        c.insets = new Insets(3, 0, 3, 0);
        ButtonGroup group = new ButtonGroup();
        for (JRadioButton mode : List.of(add, replace)) {
            mode.setOpaque(false);
            mode.setForeground(Theme.text());
            mode.setFont(Theme.Fonts.BASE);
            group.add(mode);
            mode.addActionListener(e -> update());
            c.gridy++;
            content.add(mode, c);
        }
        c.gridy++;
        content.add(label(Assets.Texts.get("import.replaceRule", QuestionBank.MIN_TOTAL, QuestionBank.MIN_PER_LEVEL),
                Theme.textMuted(), Theme.Fonts.SMALL), c);
        refusal.setForeground(Theme.error());
        refusal.setFont(Theme.Fonts.BOLD);
        c.gridy++;
        content.add(refusal, c);

        c.gridy++;
        c.insets = new Insets(12, 0, 0, 0);
        content.add(buttonsRow(), c);

        update();
        setContentPane(Widgets.ScreenFit.wrapInScroll(content, Theme.surface()));
        Assets.Texts.applyOrientation(this);
        pack();
        setMinimumSize(new Dimension(Math.max(520, getWidth()), getHeight()));
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /**
     * @param problems the rows of the file that cannot be imported
     * @return a list that says for each of these rows what is wrong with it
     */
    private static JScrollPane problemList(List<QuestionFile.RowProblem> problems) {
        DefaultListModel<String> lines = new DefaultListModel<>();
        for (QuestionFile.RowProblem problem : problems) {
            lines.addElement(rowProblem(problem));
        }
        JList<String> list = new JList<>(lines);
        list.setFont(Theme.Fonts.BASE);
        list.setForeground(Theme.error());
        list.setBackground(Theme.surfaceHighlight());
        list.setVisibleRowCount(Math.min(6, lines.size()));
        return new JScrollPane(list);
    }

    /**
     * @return the row with Cancel and Import
     */
    private JPanel buttonsRow() {
        Widgets.Button cancel = new Widgets.Button(Assets.Texts.get("common.cancel"), Theme.neonCyan(), false);
        cancel.addActionListener(e -> dispose());
        importButton.addActionListener(e -> {
            chosen = plan;
            dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(importButton);
        return buttons;
    }

    /**
     * Shows what an import would do and lets the admin choose how to import.
     *
     * @param parent   a component of the admin screen
     * @param fileName name of the chosen file
     * @param contents what was read from it
     * @param planner  works out what an import would do in each mode
     * @return the import the admin confirmed, or empty if cancelled
     */
    public static Optional<QuestionBank.ImportPlan> show(Component parent, String fileName,
                                                         QuestionFile.Contents contents,
                                                         Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner) {
        ImportDialog dialog = new ImportDialog(Widgets.ScreenFit.windowOf(parent), fileName, contents, planner);
        dialog.setVisible(true);
        return Optional.ofNullable(dialog.chosen);
    }

    /**
     * Asks which CSV file to import.
     *
     * @param parent a component of the admin screen
     * @return the chosen file, or empty if cancelled
     */
    public static Optional<Path> chooseImportFile(Component parent) {
        return chooseFileToOpen(parent, Assets.Texts.get("import.chooseTitle"));
    }

    /**
     * Asks where to save the exported questions, as CSV or Excel.
     *
     * @param parent a component of the admin screen
     * @return the file to write, or empty if cancelled
     */
    public static Optional<Path> chooseExportFile(Component parent) {
        return chooseFileToSave(parent, Assets.Texts.get("export.chooseTitle"), Assets.Texts.get("export.defaultName"));
    }

    /**
     * Asks which CSV file or Excel workbook to import. The chooser shows both kinds at first, and each kind alone on
     * request.
     *
     * @param parent a component of the screen
     * @param title  the title of the chooser
     * @return the chosen file, or empty if cancelled
     */
    public static Optional<Path> chooseFileToOpen(Component parent, String title) {
        JFileChooser chooser = new JFileChooser();
        FileNameExtensionFilter both = new FileNameExtensionFilter(Assets.Texts.get("import.files"), "csv", "xlsx");
        chooser.addChoosableFileFilter(both);
        chooser.addChoosableFileFilter(csvFilter());
        chooser.addChoosableFileFilter(excelFilter());
        chooser.setFileFilter(both);
        chooser.setDialogTitle(title);
        return chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION
                ? Optional.of(chooser.getSelectedFile().toPath()) : Optional.empty();
    }

    /**
     * Asks where to save an export, as a CSV file or an Excel workbook. The kind follows the chosen file type; a name
     * without an extension gets the one of that type. Replacing an existing file is asked first.
     *
     * @param parent      a component of the screen
     * @param title       the title of the chooser
     * @param defaultName the suggested file name, ending in .csv
     * @return the file to write, or empty if cancelled
     */
    public static Optional<Path> chooseFileToSave(Component parent, String title, String defaultName) {
        JFileChooser chooser = new JFileChooser();
        chooser.setAcceptAllFileFilterUsed(false);
        FileNameExtensionFilter csv = csvFilter();
        FileNameExtensionFilter excel = excelFilter();
        chooser.addChoosableFileFilter(csv);
        chooser.addChoosableFileFilter(excel);
        chooser.setFileFilter(csv);
        chooser.setDialogTitle(title);
        chooser.setSelectedFile(new File(defaultName));
        // Choosing the other file type changes the extension of the suggested name.
        chooser.addPropertyChangeListener(JFileChooser.FILE_FILTER_CHANGED_PROPERTY, e -> {
            File current = chooser.getSelectedFile();
            String name = current != null ? current.getName() : defaultName;
            chooser.setSelectedFile(new File(withExtension(name, e.getNewValue() == excel ? "xlsx" : "csv")));
        });
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return Optional.empty();
        }
        File file = chooser.getSelectedFile();
        boolean excelChosen = chooser.getFileFilter() == excel;
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (!file.getName().contains(".") || (excelChosen && lower.endsWith(".csv"))) {
            file = new File(file.getParentFile(), withExtension(file.getName(), excelChosen ? "xlsx" : "csv"));
        }
        if (file.exists() && !Popups.Message.confirm(parent, Assets.Texts.get("export.overwrite", file.getName()))) {
            return Optional.empty();
        }
        return Optional.of(file.toPath());
    }

    /**
     * @return the name with this extension instead of its own (.csv or .xlsx)
     */
    static String withExtension(String name, String extension) {
        String base = name.replaceFirst("(?i)\\.(csv|xlsx)$", "");
        return base + "." + extension;
    }

    /**
     * @param problem a row that could not be read
     * @return its row number and what is wrong, in the player's language
     */
    public static String rowProblem(QuestionFile.RowProblem problem) {
        String reason = problem.reason() == QuestionFile.RowProblem.Reason.INVALID_QUESTION
                ? String.join(" ", problem.broken().stream().map(p -> Assets.Texts.get("editor.problem." + p.name(),
                model.Question.TEXT_MIN, model.Question.TEXT_MAX, model.Question.ANSWER_MAX,
                model.Question.EXPLANATION_MAX)).toList())
                : Assets.Texts.get("import.reason." + problem.reason().name());
        return Assets.Texts.get("import.row", problem.row(), reason);
    }

    /**
     * Works out the import for the chosen mode and shows what it would do.
     */
    private void update() {
        plan = planner.apply(replace.isSelected() ? QuestionBank.ImportMode.REPLACE : QuestionBank.ImportMode.ADD);
        newCount.setText(Assets.Texts.get(replace.isSelected() ? "import.willReplace" : "import.new", plan.toAdd().size()));
        duplicateCount.setText(Assets.Texts.get("import.duplicates", plan.duplicates()));
        boolean allowed = plan.allowed() == QuestionBank.DeleteCheck.ALLOWED && !plan.toAdd().isEmpty();
        refusal.setText(plan.allowed() == QuestionBank.DeleteCheck.TOO_FEW_TOTAL
                ? Assets.Texts.get("import.tooFewTotal", QuestionBank.MIN_TOTAL)
                : plan.allowed() == QuestionBank.DeleteCheck.TOO_FEW_AT_LEVEL
                ? Assets.Texts.get("import.tooFewLevel", QuestionBank.MIN_PER_LEVEL)
                : plan.toAdd().isEmpty() ? Assets.Texts.get("import.nothingNew") : " ");
        importButton.setEnabled(allowed);
    }

    /**
     * Font and color of a count line.
     */
    private static void style(JLabel label, Color color) {
        label.setFont(Theme.Fonts.BOLD);
        label.setForeground(color);
    }

    /**
     * A label in a color and font.
     */
    private static JLabel label(String text, Color color, Font font) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(font);
        return label;
    }

    /**
     * @return the file type of CSV files
     */
    private static FileNameExtensionFilter csvFilter() {
        return new FileNameExtensionFilter(Assets.Texts.get("import.csvFiles"), "csv");
    }

    /**
     * @return the file type of Excel workbooks
     */
    private static FileNameExtensionFilter excelFilter() {
        return new FileNameExtensionFilter(Assets.Texts.get("import.excelFiles"), "xlsx");
    }
}
