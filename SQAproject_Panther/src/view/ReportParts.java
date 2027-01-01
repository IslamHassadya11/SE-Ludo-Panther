package view;

import model.ReportFile;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The parts the report screens share: the pills that choose a period or a page, the four export keys (Print, Excel,
 * CSV and PDF), the small painters of a number card, a bar and a box with a colored band, and the export itself.
 */
final class ReportParts {

    static final Color INK = new Color(0x1B1838);
    static final Color RED = new Color(0xEF4444);
    static final Color ORANGE = new Color(0xF59E0B);
    static final Color GREEN = new Color(0x22C55E);

    /** The four ways a report leaves the game. */
    enum Export {
        PRINT(new Color(0x3B82F6), null),
        EXCEL(new Color(0x16A34A), "xlsx"),
        CSV(new Color(0x0D9488), "csv"),
        PDF(new Color(0xEF4444), "pdf");

        final Color color;
        final String extension;

        Export(Color color, String extension) {
            this.color = color;
            this.extension = extension;
        }
    }

    /**
     * Only static helpers and small parts; no objects of this class are created.
     */
    private ReportParts() {
    }

    /**
     * @param wrong a share of wrong answers in percent
     * @return red for half or more, orange from 35, otherwise green
     */
    static Color colorOfWrong(int wrong) {
        return wrong >= 50 ? RED : wrong >= 35 ? ORANGE : GREEN;
    }

    // ------------------------------------------------------------------ the keys

    /**
     * A pill that chooses a period or a page: white with an ink frame; the chosen one has a color.
     */
    static final class Pill extends JButton {

        private final Color chosenFill;
        private boolean chosen;

        Pill(String text, Color chosenFill) {
            super(text);
            this.chosenFill = chosenFill;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.Fonts.baseFont(14, true));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
            repaint();
        }

        boolean isChosen() {
            return chosen;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(getText()) + 34, 36);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, 31, 31, 31));
            g2.setColor(chosen ? chosenFill : Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, 31, 31, 31));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, 31, 31, 31));
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(chosen ? INK : Popups.Question.letters());
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f, 16.5f + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }

    /**
     * An export key: its small picture (a printer, or a sheet with the kind of file) and its word in leaning comic
     * capitals, on its color.
     */
    static final class ExportKey extends JButton {

        private final Export kind;

        ExportKey(Export kind) {
            super(Assets.Texts.get("report.export." + kind.name()).toUpperCase(Locale.ROOT));
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("report.exportTip." + kind.name()));
        }

        @Override
        public Dimension getPreferredSize() {
            Font font = Theme.Fonts.comicFont(18f, getText()).deriveFont(Font.ITALIC);
            return new Dimension(getFontMetrics(font).stringWidth(getText()) + 62, 38);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int down = getModel().isPressed() ? 2 : 0;
            g2.setColor(Theme.mix(kind.color, Color.BLACK, 0.6));
            g2.fill(new RoundRectangle2D.Double(1, 5, w - 2, 31, 12, 12));
            g2.setPaint(new GradientPaint(0, 0, Theme.mix(kind.color, Color.WHITE, 0.78), 0, 34, kind.color));
            g2.fill(new RoundRectangle2D.Double(1, 1 + down, w - 2, 31, 12, 12));
            // The picture: a white sheet, with the printer's slot or the kind of file under it.
            double x = 14;
            double y = 7 + down;
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Double(x, y, 16, kind == Export.PRINT ? 12 : 14, 4, 4));
            if (kind == Export.PRINT) {
                g2.setColor(kind.color.darker());
                g2.fill(new RoundRectangle2D.Double(x + 3, y + 4, 10, 4, 2, 2));
                g2.setColor(Color.WHITE);
                g2.fill(new RoundRectangle2D.Double(x + 3, y + 10, 10, 8, 2, 2));
            } else {
                g2.setFont(Theme.Fonts.baseFont(6, true));
                FontMetrics tm = g2.getFontMetrics();
                String tag = kind.extension.toUpperCase(Locale.ROOT);
                g2.drawString(tag, (float) (x + 8 - tm.stringWidth(tag) / 2.0), (float) (y + 21));
            }
            g2.setFont(Theme.Fonts.comicFont(18f, getText()).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            float tx = 40;
            float ty = 16.5f + down + (fm.getAscent() - fm.getDescent()) / 2f;
            g2.setColor(new Color(0, 0, 0, 90));
            g2.drawString(getText(), tx + 1, ty + 1.5f);
            g2.setColor(Color.WHITE);
            g2.drawString(getText(), tx, ty);
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ the painters

    /**
     * Paints a number card: the number in leaning comic letters in its color, its label under it, on a white card
     * with an ink frame and a shadow in the color.
     */
    static void numberCard(Graphics2D g2, double x, double y, double w, double h, String number, String label,
                           Color color) {
        g2.setColor(color);
        g2.fill(new RoundRectangle2D.Double(x + 3, y + 4, w - 3, h - 4, 10, 10));
        g2.setColor(Popups.Question.face());
        g2.fill(new RoundRectangle2D.Double(x, y, w - 3, h - 4, 10, 10));
        g2.setColor(INK);
        g2.setStroke(new BasicStroke(2.2f));
        g2.draw(new RoundRectangle2D.Double(x, y, w - 3, h - 4, 10, 10));
        Font font = Theme.Fonts.comicFont((float) (h * 0.42), number).deriveFont(Font.ITALIC);
        FontMetrics fm = g2.getFontMetrics(font);
        if (fm.stringWidth(number) > w - 20) {
            font = font.deriveFont((float) (font.getSize2D() * (w - 20) / fm.stringWidth(number)));
            fm = g2.getFontMetrics(font);
        }
        g2.setFont(font);
        g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : Theme.mix(color, Color.BLACK, 0.85));
        g2.drawString(number, (float) (x + (w - 3 - fm.stringWidth(number)) / 2), (float) (y + h * 0.5));
        g2.setFont(Theme.Fonts.baseFont((int) Math.max(10, h * 0.17), true));
        FontMetrics lm = g2.getFontMetrics();
        g2.setColor(Popups.Question.letters());
        g2.drawString(label, (float) (x + (w - 3 - lm.stringWidth(label)) / 2), (float) (y + h * 0.8));
    }

    /**
     * Paints a bar with round ends and an ink frame, filled from where reading starts up to a share of its width.
     */
    static void bar(Graphics2D g2, double x, double y, double w, double h, double share, Color fill, Color rest,
                    boolean ltr) {
        RoundRectangle2D whole = new RoundRectangle2D.Double(x, y, w, h, h, h);
        Shape clip = g2.getClip();
        g2.setColor(rest);
        g2.fill(whole);
        g2.clip(whole);
        double filled = w * Math.max(0, Math.min(1, share));
        g2.setColor(fill);
        g2.fill(new java.awt.geom.Rectangle2D.Double(ltr ? x : x + w - filled, y, filled, h));
        g2.setClip(clip);
        g2.setColor(INK);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(whole);
    }

    /**
     * Paints a box with an ink frame and, if it has a title, a colored band along its top with the title in white
     * leaning comic capitals.
     *
     * @return how high the band is
     */
    static double box(Graphics2D g2, double x, double y, double w, double h, String title, Color from, Color to,
                      Color shadow, boolean ltr) {
        RoundRectangle2D frame = new RoundRectangle2D.Double(x, y, w, h, 12, 12);
        if (shadow != null) {
            g2.setColor(shadow);
            g2.fill(new RoundRectangle2D.Double(x, y + 5, w, h, 12, 12));
        }
        g2.setColor(Popups.Question.face());
        g2.fill(frame);
        double band = 0;
        if (title != null) {
            band = 30;
            Shape clip = g2.getClip();
            g2.clip(frame);
            g2.setPaint(new GradientPaint((float) x, 0, from, (float) (x + w), 0, to));
            g2.fill(new java.awt.geom.Rectangle2D.Double(x, y, w, band));
            g2.setClip(clip);
            g2.setColor(INK);
            g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + band - 1, w, 2));
            String text = title.toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(18f, text).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            float ty = (float) (y + band / 2 + (fm.getAscent() - fm.getDescent()) / 2.0);
            float tx = (float) (ltr ? x + 14 : x + w - 14 - fm.stringWidth(text));
            g2.setColor(new Color(0, 0, 0, 110));
            g2.drawString(text, tx + 1.5f, ty + 1.5f);
            g2.setColor(Color.WHITE);
            g2.drawString(text, tx, ty);
        }
        g2.setColor(INK);
        g2.setStroke(new BasicStroke(2.2f));
        g2.draw(frame);
        return band;
    }

    /**
     * Draws a text at the reading side of a room; a text that is too long is cut with three dots.
     */
    static void text(Graphics2D g2, String text, double x, double baseline, double room, boolean ltr) {
        FontMetrics fm = g2.getFontMetrics();
        String shown = text;
        while (fm.stringWidth(shown) > room && shown.length() > 3) {
            shown = shown.substring(0, shown.length() - 2).stripTrailing() + "…";
        }
        g2.drawString(shown, (float) (ltr ? x : x + room - fm.stringWidth(shown)), (float) baseline);
    }

    /**
     * Breaks a text into lines that fit a width, at most a given number of lines; what does not fit ends with three
     * dots.
     */
    static List<String> wrap(FontMetrics fm, String text, double width, int most) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (fm.stringWidth(longer) <= width || line.isEmpty()) {
                line = new StringBuilder(longer);
            } else {
                lines.add(line.toString());
                line = new StringBuilder(word);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        if (lines.size() > most) {
            String last = lines.get(most - 1);
            lines = new ArrayList<>(lines.subList(0, most));
            lines.set(most - 1, last.length() > 3 ? last.substring(0, last.length() - 1).stripTrailing() + "…" : last);
        }
        return lines;
    }

    // ------------------------------------------------------------------ the export

    /**
     * Sends a report out: to the printer, or to a file of the chosen kind that the file window asks for.
     *
     * @param parent a component of the report screen
     * @param kind   the way out
     * @param title  the title of the report
     * @param name   the suggested file name, without an ending
     * @param rows   makes the numbers of the report, row by row
     * @param pages  makes the pages of the report as pictures
     * @return the line that says what happened, or empty if the admin cancelled
     */
    static Optional<String> export(Component parent, Export kind, String title, String name,
                                   Supplier<List<List<String>>> rows, Supplier<List<BufferedImage>> pages) {
        if (kind == Export.PRINT) {
            return print(parent, title, pages.get());
        }
        // The window opens on the kind of the key that was pressed, and the kind can still be changed in it. The
        // last kind of the list is a picture of the pages.
        List<Export> kinds = List.of(Export.PDF, Export.EXCEL, Export.CSV);
        List<FileWindow.Kind> choices = new ArrayList<>();
        for (Export each : kinds) {
            choices.add(new FileWindow.Kind(Assets.Texts.get("report.export." + each.name()), each.extension));
        }
        choices.add(new FileWindow.Kind(Assets.Texts.get("report.export.PICTURE"), PICTURE));
        Optional<Path> target = FileWindow.save(parent, title, name, choices, Math.max(0, kinds.indexOf(kind)));
        if (target.isEmpty()) {
            return Optional.empty();
        }
        String file = target.get().getFileName().toString().toLowerCase(Locale.ROOT);
        if (file.endsWith("." + PICTURE)) {
            return Optional.of(writePicture(target.get(), pages.get()));
        }
        Export chosen = kind;
        for (Export each : kinds) {
            if (file.endsWith("." + each.extension)) {
                chosen = each;
            }
        }
        return Optional.of(write(target.get(), chosen, title, rows, pages));
    }

    /**
     * Sends a report out and says what happened in a message card over the screen. An empty report is not sent
     * out at all: the card says that there is nothing in it yet.
     *
     * @param owner  the screen of the report
     * @param empty  {@code true} if the report has nothing in it yet
     * @param export sends the report out and returns the line that says what happened, or empty if it was cancelled
     * @param note   takes that line, for the small line of the screen
     */
    static void exportWithMessage(javax.swing.JComponent owner, boolean empty, Supplier<Optional<String>> export,
                                  java.util.function.Consumer<String> note) {
        if (empty) {
            MessageCard.show(owner, Assets.Texts.get("report.empty.title").toUpperCase(Locale.ROOT),
                    Assets.Texts.get("report.empty.line"), null, null);
            return;
        }
        export.get().ifPresent(line -> {
            note.accept(line);
            boolean noPrinter = line.equals(Assets.Texts.get("print.none"));
            boolean failed = noPrinter || line.equals(Assets.Texts.get("report.saveFailed"))
                    || line.equals(Assets.Texts.get("report.printFailed"));
            MessageCard.show(owner, Assets.Texts.get(failed ? "report.failed.title" : "report.done.title")
                    .toUpperCase(Locale.ROOT), line, noPrinter ? Assets.Texts.get("print.noneFix")
                    : failed ? Assets.Texts.get("report.failed.fix") : null, null);
        });
    }

    /**
     * Sends a report out to a file whose kind the admin chooses in the file window of the game: a PDF file, an
     * Excel workbook or a CSV file.
     *
     * @param parent a component of the screen, for the windows
     * @param title  the title of the report
     * @param name   the suggested file name, without an ending
     * @param rows   makes the numbers of the report, row by row
     * @param pages  makes the pages of the report as pictures
     * @return the line that says what happened, or empty if the admin cancelled
     */
    static Optional<String> exportAny(Component parent, String title, String name,
                                      Supplier<List<List<String>>> rows, Supplier<List<BufferedImage>> pages) {
        List<Export> kinds = List.of(Export.PDF, Export.EXCEL, Export.CSV);
        List<FileWindow.Kind> choices = new ArrayList<>();
        for (Export kind : kinds) {
            choices.add(new FileWindow.Kind(Assets.Texts.get("report.export." + kind.name()), kind.extension));
        }
        choices.add(new FileWindow.Kind(Assets.Texts.get("report.export.PICTURE"), PICTURE));
        Optional<Path> target = FileWindow.save(parent, title, name, choices, 0);
        if (target.isEmpty()) {
            return Optional.empty();
        }
        String file = target.get().getFileName().toString().toLowerCase(Locale.ROOT);
        if (file.endsWith("." + PICTURE)) {
            return Optional.of(writePicture(target.get(), pages.get()));
        }
        Export chosen = Export.PDF;
        for (Export kind : kinds) {
            if (file.endsWith("." + kind.extension)) {
                chosen = kind;
            }
        }
        return Optional.of(write(target.get(), chosen, title, rows, pages));
    }

    /** The ending of a report that is saved as a picture. */
    static final String PICTURE = "png";

    /**
     * Writes the pages of a report into one picture file, one page under the other.
     *
     * @param target the file
     * @param pages  the pages as pictures
     * @return the line that says what happened
     */
    static String writePicture(Path target, List<BufferedImage> pages) {
        try {
            if (pages.isEmpty()) {
                return Assets.Texts.get("report.saveFailed");
            }
            int wide = 0;
            int high = 0;
            for (BufferedImage page : pages) {
                wide = Math.max(wide, page.getWidth());
                high += page.getHeight();
            }
            BufferedImage all = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = all.createGraphics();
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, wide, high);
            int y = 0;
            for (BufferedImage page : pages) {
                g2.drawImage(page, (wide - page.getWidth()) / 2, y, null);
                y += page.getHeight();
            }
            g2.dispose();
            if (!ImageIO.write(all, PICTURE, target.toFile())) {
                return Assets.Texts.get("report.saveFailed");
            }
            return Assets.Texts.get("report.saved", target.getFileName());
        } catch (IOException | RuntimeException e) {
            return Assets.Texts.get("report.saveFailed");
        }
    }

    /**
     * Writes a report to a file of one kind.
     *
     * @return the line that says what happened
     */
    private static String write(Path target, Export kind, String title, Supplier<List<List<String>>> rows,
                                Supplier<List<BufferedImage>> pages) {
        try {
            List<ReportFile.Page> pictures = new ArrayList<>();
            if (kind == Export.PDF) {
                for (BufferedImage page : pages.get()) {
                    ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                    ImageIO.write(page, "jpg", jpeg);
                    pictures.add(new ReportFile.Page(jpeg.toByteArray(), page.getWidth(), page.getHeight()));
                }
            }
            ReportFile.write(target, title, kind == Export.PDF ? List.of() : rows.get(), pictures);
            return Assets.Texts.get("report.saved", target.getFileName());
        } catch (IOException | RuntimeException e) {
            return Assets.Texts.get("report.saveFailed");
        }
    }

    /**
     * Prints a report. The print window of the game asks which printer of the computer takes it and how many
     * copies; a computer with no printer gets a line that says so, and nothing is sent.
     *
     * @param parent a component of the report screen
     * @param title  the title of the report
     * @param pages  the pages of the report as pictures
     * @return the line that says what happened, or empty if the print was cancelled
     */
    private static Optional<String> print(Component parent, String title, List<BufferedImage> pages) {
        javax.print.PrintService[] services;
        try {
            services = PrinterJob.lookupPrintServices();
        } catch (RuntimeException e) {
            services = new javax.print.PrintService[0];
        }
        if (services.length == 0) {
            return Optional.of(Assets.Texts.get("print.none"));
        }
        List<String> names = new ArrayList<>();
        for (javax.print.PrintService service : services) {
            names.add(service.getName());
        }
        javax.print.PrintService usual = javax.print.PrintServiceLookup.lookupDefaultPrintService();
        int usually = usual == null ? 0 : Math.max(0, names.indexOf(usual.getName()));
        Optional<PrintWindow.Choice> choice = PrintWindow.ask(parent, title, pages.isEmpty() ? null : pages.get(0),
                pages.size(), names, usually);
        if (choice.isEmpty()) {
            return Optional.empty();
        }
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName(title);
        Printable printable = (graphics, format, index) -> {
            if (index >= pages.size()) {
                return Printable.NO_SUCH_PAGE;
            }
            BufferedImage page = pages.get(index);
            double scale = Math.min(format.getImageableWidth() / page.getWidth(),
                    format.getImageableHeight() / page.getHeight());
            Graphics2D g2 = (Graphics2D) graphics;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.translate(format.getImageableX(), format.getImageableY());
            g2.drawImage(page, 0, 0, (int) (page.getWidth() * scale), (int) (page.getHeight() * scale), null);
            return Printable.PAGE_EXISTS;
        };
        try {
            job.setPrintService(services[choice.get().printer()]);
            job.setCopies(choice.get().copies());
            PageFormat format = job.defaultPage();
            format.setOrientation(PageFormat.LANDSCAPE);
            job.setPrintable(printable, format);
            job.print();
            return Optional.of(Assets.Texts.get("report.printed"));
        } catch (PrinterException | RuntimeException e) {
            return Optional.of(Assets.Texts.get("report.printFailed"));
        }
    }
}
