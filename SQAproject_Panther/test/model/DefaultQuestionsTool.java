package model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * A tool for the team, not part of the game: the starting questions are kept encrypted in
 * {@code src/model/default_questions.dat}, so nobody can read the questions and their correct answers by opening the
 * game's JAR. To change them:
 * <ol>
 *     <li>{@code decrypt src/model/default_questions.dat questions.csv} writes the questions as a CSV table (the same
 *         table the admin exports), which Excel opens;</li>
 *     <li>edit the table;</li>
 *     <li>{@code encrypt questions.csv src/model/default_questions.dat} checks every question and writes the encrypted
 *         file again;</li>
 *     <li>delete {@code questions.csv}, so the answers do not lie around readable.</li>
 * </ol>
 * The questions of Practice ({@code src/model/practice_questions.dat}, read by {@link PracticeQuestions}) are kept in
 * the same way and are changed with the same two commands, with that file's name.
 * <p>Run it from the {@code Iteration3} folder with the compiled classes of the game and of the tests, for example
 * {@code java -cp out;test-out model.DefaultQuestionsTool decrypt ...}.
 */
public final class DefaultQuestionsTool {

    private DefaultQuestionsTool() {
    }

    /**
     * @param args {@code decrypt <dat> <csv>} or {@code encrypt <csv> <dat>}
     * @throws IOException if a file cannot be read or written, or the table has invalid rows
     */
    public static void main(String[] args) throws IOException {
        if (args.length != 3 || !List.of("decrypt", "encrypt").contains(args[0])) {
            System.out.println("Usage: DefaultQuestionsTool decrypt <default_questions.dat> <questions.csv>");
            System.out.println("       DefaultQuestionsTool encrypt <questions.csv> <default_questions.dat>");
            return;
        }
        Path from = Path.of(args[1]);
        Path to = Path.of(args[2]);
        if (args[0].equals("decrypt")) {
            Files.write(to, QuestionBank.DefaultQuestions.decrypt(Files.readAllBytes(from)));
            System.out.println("Wrote " + to + ". Delete it after encrypting it again.");
            return;
        }
        byte[] csv = Files.readAllBytes(from);
        QuestionFile.Contents contents = CsvQuestionFile.parse(Csv.decode(csv));
        if (!contents.problems().isEmpty()) {
            throw new IOException("The table has invalid rows, nothing was written: " + contents.problems());
        }
        Files.write(to, QuestionBank.DefaultQuestions.encrypt(csv));
        System.out.println("Encrypted " + contents.questions().size() + " questions into " + to + ".");
    }
}
