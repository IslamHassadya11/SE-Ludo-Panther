package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Factory Method pattern (NFR-21) of the question files: each creator makes its own kind of file, and both
 * kinds save and read questions the same way. Also the rules of the CSV file used for import and export.
 */
class QuestionFileTest {

    @TempDir
    Path dir;

    private static final String HEADING = "id,level,topic,question,answer1,answer2,answer3,answer4,correct,explanation";

    /**
     * The CSV creator makes CSV files and the encrypted creator makes encrypted files.
     */
    @Test
    void eachCreatorMakesItsOwnKindOfFile() {
        assertInstanceOf(CsvQuestionFile.class, new QuestionFileCreator.Csv().createFile(dir.resolve("a.csv")));
        assertInstanceOf(EncryptedQuestionFile.class,
                new QuestionFileCreator.Encrypted(dir.resolve("k")).createFile(dir.resolve("b.dat")));
    }

    /**
     * The starting questions ship encrypted: the program holds no readable copy of them, so opening the JAR does not
     * show any question or answer, and a file that was changed is not accepted.
     */
    @Test
    void startingQuestionsShipEncrypted() throws IOException {
        assertNull(QuestionBank.class.getResourceAsStream("default_questions.csv"), "no readable copy in the program");
        byte[] shipped;
        try (var in = QuestionBank.class.getResourceAsStream(QuestionBank.DefaultQuestions.FILE)) {
            assertNotNull(in);
            shipped = in.readAllBytes();
        }
        String raw = new String(shipped, StandardCharsets.ISO_8859_1);
        for (Question q : QuestionBank.DefaultQuestions.all().subList(0, 10)) {
            assertFalse(raw.contains(q.text()), "question " + q.id() + " is not readable");
            assertFalse(raw.contains(q.answers().get(q.correctIndex())), "answer of " + q.id() + " is not readable");
        }
        byte[] changed = shipped.clone();
        changed[changed.length / 2] ^= 1;
        assertThrows(IOException.class, () -> QuestionBank.DefaultQuestions.decrypt(changed));
    }

    /**
     * A question file exported before Spanish was added (Hebrew, Arabic and Russian columns only) is still imported,
     * with its three translations.
     */
    @Test
    void anExportFromBeforeSpanishIsStillRead() throws IOException {
        List<Question> questions = QuestionBank.DefaultQuestions.all().subList(0, 3);
        Path file = dir.resolve("old.csv");
        new QuestionFileCreator.Csv().save(file, questions);
        int oldColumns = 14 + 10 * 3;
        List<List<String>> oldRows = Csv.rows(Csv.withoutBom(Files.readString(file, StandardCharsets.UTF_8))).stream()
                .map(row -> row.cells().subList(0, oldColumns)).toList();
        Files.writeString(file, Csv.text(oldRows), StandardCharsets.UTF_8);
        QuestionFile.Contents read = new QuestionFileCreator.Csv().load(file);
        assertTrue(read.problems().isEmpty(), read.problems().toString());
        assertEquals(3, read.questions().size());
        Question first = read.questions().get(0);
        assertEquals(List.of("ar", "he", "ru"), List.copyOf(first.translations().keySet()));
        assertEquals(questions.get(0).translations().get("he"), first.translations().get("he"));
    }

    /**
     * The starting questions are read from their data file: 85 valid questions numbered from 1, enough of every
     * level, each with its Hebrew, Arabic, Russian and Spanish texts.
     */
    @Test
    void startingQuestionsComeFromTheirDataFile() {
        List<Question> questions = QuestionBank.DefaultQuestions.all();
        assertEquals(85, questions.size());
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            assertEquals(i + 1, q.id());
            for (String language : Question.LANGUAGES) {
                assertFalse(q.translations().get(language).isEmpty(), "question " + q.id() + " in " + language);
            }
        }
        for (Game.Level level : Game.Level.values()) {
            assertTrue(questions.stream().filter(q -> q.level() == level).count() >= QuestionBank.MIN_PER_LEVEL,
                    level.name());
        }
    }

    /**
     * Both kinds of file give back exactly the questions that were saved, with the explanations of wrong answers.
     */
    @Test
    void bothKindsGiveBackTheSavedQuestions() throws IOException {
        List<Question> questions = QuestionBank.DefaultQuestions.all();
        for (QuestionFileCreator creator : List.of(new QuestionFileCreator.Csv(),
                new QuestionFileCreator.Encrypted(dir.resolve("questions.key")))) {
            Path file = dir.resolve("questions-" + creator.getClass().getSimpleName());
            creator.save(file, questions);
            QuestionFile.Contents read = creator.load(file);
            assertTrue(read.problems().isEmpty());
            assertEquals(questions.size(), read.questions().size());
            for (int i = 0; i < questions.size(); i++) {
                Question a = questions.get(i);
                Question b = read.questions().get(i);
                assertEquals(a.text(), b.text());
                assertEquals(a.answers(), b.answers());
                assertEquals(a.correctIndex(), b.correctIndex());
                assertEquals(a.explanation(), b.explanation());
                assertEquals(a.whyWrong(), b.whyWrong());
                assertEquals(a.level(), b.level());
                assertEquals(a.topic(), b.topic());
            }
        }
    }

    /**
     * Commas, quotes and line breaks inside a value survive the CSV file; the file starts with a byte order mark.
     */
    @Test
    void csvKeepsCommasQuotesAndLineBreaks() throws IOException {
        Question tricky = new Question(1, "Which one, \"A\" or \"B\",\nis right?", List.of("A, really", "\"B\"", "C\nD",
                "E"), 0, "Because, \"A\".", Game.Level.MEDIUM, Question.Topic.AGILE,
                List.of("", "B is quoted, but wrong", "C\nD is two lines", "E is plain"));
        Path file = dir.resolve("tricky.csv");
        new QuestionFileCreator.Csv().save(file, List.of(tricky));
        assertEquals((byte) 0xEF, Files.readAllBytes(file)[0], "UTF-8 byte order mark for Excel");
        Question read = new QuestionFileCreator.Csv().load(file).questions().get(0);
        assertEquals(tricky.text(), read.text());
        assertEquals(tricky.answers(), read.answers());
        assertEquals(tricky.explanation(), read.explanation());
        assertEquals(tricky.whyWrong(), read.whyWrong());
    }

    /**
     * Hebrew, Arabic and Russian questions are kept letter for letter.
     */
    @Test
    void csvKeepsEveryAlphabet() throws IOException {
        Question q = new Question(1, "מה עושה ה-Model? ما هو Model؟ Что делает Model?", List.of("שומר נתונים",
                "يرسم", "Рисует", "Nothing"), 0, "Модель хранит данные.", Game.Level.EASY, Question.Topic.MVC);
        Path file = dir.resolve("languages.csv");
        new QuestionFileCreator.Csv().save(file, List.of(q));
        Question read = new QuestionFileCreator.Csv().load(file).questions().get(0);
        assertEquals(q.text(), read.text());
        assertEquals(q.answers(), read.answers());
        assertEquals(q.explanation(), read.explanation());
    }

    /**
     * Every bad row is named with its row number and reason; the good rows are still read.
     */
    @Test
    void badRowsAreNamedAndGoodRowsAreRead() throws IOException {
        String text = String.join("\n", HEADING,
                "1,Easy,MVC,Which MVC part holds the rules?,Model,View,Controller,Router,1,The Model.",
                "2,Easy,MVC,Too few columns,Model,View",
                "3,Expert,MVC,Which MVC part holds the rules?,Model,View,Controller,Router,1,The Model.",
                "4,Easy,Cooking,Which MVC part holds the rules?,Model,View,Controller,Router,1,The Model.",
                "5,Easy,MVC,Which MVC part draws the screen?,Model,View,Controller,Router,5,The View.",
                "6,Easy,MVC,Which MVC part draws the screen?,Model,View,Controller,Router,0,The View.",
                "7,Easy,MVC,Which MVC part draws the screen?,Model,View,Controller,Router,two,The View.",
                "8,Easy,MVC,Short?,Model,View,Controller,Router,2,The View.",
                "9,Hard,design patterns,Which pattern notifies observers?,Observer,Factory,Facade,Builder,1,Observer.");
        QuestionFile.Contents read = parse(text);
        assertEquals(2, read.questions().size(), "rows 2 and 10 are valid");
        List<QuestionFile.RowProblem> p = read.problems();
        assertAll(
                () -> assertEquals(7, p.size()),
                () -> assertEquals(3, p.get(0).row()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.COLUMN_COUNT, p.get(0).reason()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.UNKNOWN_LEVEL, p.get(1).reason()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.UNKNOWN_TOPIC, p.get(2).reason()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.CORRECT_NOT_1_TO_4, p.get(3).reason()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.CORRECT_NOT_1_TO_4, p.get(4).reason()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.CORRECT_NOT_1_TO_4, p.get(5).reason()),
                () -> assertEquals(9, p.get(6).row()),
                () -> assertEquals(QuestionFile.RowProblem.Reason.INVALID_QUESTION, p.get(6).reason()),
                () -> assertTrue(p.get(6).broken().contains(Question.Problem.TEXT_LENGTH)),
                () -> assertEquals(Question.Topic.DESIGN_PATTERNS, read.questions().get(1).topic(),
                        "topics as on the screen"),
                () -> assertEquals(0, read.questions().get(0).correctIndex(), "the file counts answers from 1"));
    }

    /**
     * A value with a line break makes the next row start one line later; the row number follows the file.
     */
    @Test
    void rowNumbersFollowTheLinesOfTheFile() throws IOException {
        String text = String.join("\n", HEADING,
                "1,Easy,MVC,\"Which MVC part\nholds the rules?\",Model,View,Controller,Router,1,The Model.",
                "2,Easy,MVC,Which MVC part holds the rules?,Model,View,Controller,Router,9,The Model.");
        QuestionFile.Contents read = parse(text);
        assertEquals(1, read.questions().size());
        assertEquals(4, read.problems().get(0).row());
    }

    /**
     * A file without the explanations of wrong answers is still a question file; blank rows are ignored.
     */
    @Test
    void shortHeadingAndBlankRowsAreAccepted() throws IOException {
        QuestionFile.Contents read = parse(HEADING + "\n\n1,Hard,Agile,Who may cancel a Sprint in Scrum?,"
                + "Any developer,The Scrum Master,The customer,The Product Owner,4,Only the Product Owner.\n\n");
        assertEquals(1, read.questions().size());
        assertTrue(read.questions().get(0).whyWrong().stream().allMatch(String::isEmpty));
    }

    /**
     * An empty file, a file with another heading and a file that is not text are not question files.
     */
    @Test
    void otherFilesAreNotQuestionFiles() throws IOException {
        assertEquals(QuestionFile.NotAQuestionFileException.Reason.EMPTY, notQuestions("".getBytes()));
        assertEquals(QuestionFile.NotAQuestionFileException.Reason.EMPTY, notQuestions("\n\n".getBytes()));
        assertEquals(QuestionFile.NotAQuestionFileException.Reason.WRONG_HEADING,
                notQuestions("name,score\nIslam,3".getBytes(StandardCharsets.UTF_8)));
        assertEquals(QuestionFile.NotAQuestionFileException.Reason.NOT_TEXT,
                notQuestions(new byte[]{0x50, 0x4B, 0x03, 0x04, (byte) 0xC3, 0x28, (byte) 0xFF}));
    }

    /**
     * A missing file cannot be read.
     */
    @Test
    void missingFileCannotBeRead() {
        assertThrows(IOException.class, () -> new QuestionFileCreator.Csv().load(dir.resolve("missing.csv")));
    }

    /**
     * The encrypted file detects a change.
     */
    @Test
    void encryptedFileDetectsAChange() throws IOException {
        Path key = dir.resolve("questions.key");
        Path file = dir.resolve("questions.dat");
        new QuestionFileCreator.Encrypted(key).save(file, QuestionBank.DefaultQuestions.all());
        byte[] data = Files.readAllBytes(file);
        data[data.length - 5] ^= 1;
        Files.write(file, data);
        QuestionBank.UnreadableException changed = assertThrows(QuestionBank.UnreadableException.class,
                () -> new QuestionFileCreator.Encrypted(key).load(file));
        assertEquals(QuestionBank.UnreadableException.Reason.CHANGED, changed.reason());
    }

    /**
     * The encrypted file is not read without its key.
     */
    @Test
    void encryptedFileNeedsItsKey() throws IOException {
        Path key = dir.resolve("questions.key");
        Path file = dir.resolve("questions.dat");
        new QuestionFileCreator.Encrypted(key).save(file, QuestionBank.DefaultQuestions.all());
        Files.delete(key);
        QuestionBank.UnreadableException missing = assertThrows(QuestionBank.UnreadableException.class,
                () -> new QuestionFileCreator.Encrypted(key).load(file));
        assertEquals(QuestionBank.UnreadableException.Reason.KEY_MISSING, missing.reason());
    }

    /**
     * The question database keeps every question with its translations and the explanations of the wrong answers.
     */
    @Test
    void databaseKeepsEveryQuestion() throws IOException {
        Path key = dir.resolve("questions.key");
        Path db = dir.resolve("questions-db");
        List<Question> all = QuestionBank.DefaultQuestions.all();
        new QuestionFileCreator.Database(key).save(db, all);
        assertEquals(all, new QuestionFileCreator.Database(key).load(db).questions());
        List<Question> fewer = all.subList(0, 40);
        new QuestionFileCreator.Database(key).save(db, fewer);
        assertEquals(fewer, new QuestionFileCreator.Database(key).load(db).questions(), "a save replaces every row");
    }

    /**
     * The question database is not read with the key of another database.
     */
    @Test
    void databaseRefusesAWrongKey() throws IOException, java.sql.SQLException {
        Path key = dir.resolve("questions.key");
        Path db = dir.resolve("questions-db");
        new QuestionFileCreator.Database(key).save(db, QuestionBank.DefaultQuestions.all());
        Path otherKey = dir.resolve("other.key");
        FileProtection.createKey(otherKey, new java.security.SecureRandom());
        QuestionBank.UnreadableException wrong = assertThrows(QuestionBank.UnreadableException.class,
                () -> new QuestionFileCreator.Database(otherKey).load(db));
        assertEquals(QuestionBank.UnreadableException.Reason.KEY_MISSING, wrong.reason());
    }

    /**
     * The question database is not read without its key.
     */
    @Test
    void databaseNeedsItsKey() throws IOException, java.sql.SQLException {
        Path key = dir.resolve("questions.key");
        Path db = dir.resolve("questions-db");
        new QuestionFileCreator.Database(key).save(db, QuestionBank.DefaultQuestions.all());
        Files.delete(key);
        QuestionBank.UnreadableException missing = assertThrows(QuestionBank.UnreadableException.class,
                () -> new QuestionFileCreator.Database(key).load(db));
        assertEquals(QuestionBank.UnreadableException.Reason.KEY_MISSING, missing.reason());
    }

    /**
     * A question changed in the database with another tool is detected by the seal.
     */
    @Test
    void databaseDetectsAQuestionChangedOutsideTheGame() throws Exception {
        Path key = dir.resolve("questions.key");
        Path db = dir.resolve("questions-db");
        new QuestionFileCreator.Database(key).save(db, QuestionBank.DefaultQuestions.all());
        java.lang.reflect.Method password = DatabaseQuestionFile.class.getDeclaredMethod("bootPassword",
                javax.crypto.SecretKey.class);
        password.setAccessible(true);
        String boot = (String) password.invoke(null, FileProtection.readKey(key).orElseThrow());
        String url = "jdbc:derby:" + db.toAbsolutePath();
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(url + ";bootPassword=" + boot);
             java.sql.Statement s = c.createStatement()) {
            s.executeUpdate("UPDATE QUESTIONS SET CORRECT = 1 WHERE ID = 2");
        }
        try {
            java.sql.DriverManager.getConnection(url + ";shutdown=true");
        } catch (java.sql.SQLException closed) {
            // Derby answers a shutdown with an exception.
        }
        QuestionBank.UnreadableException changed = assertThrows(QuestionBank.UnreadableException.class,
                () -> new QuestionFileCreator.Database(key).load(db));
        assertEquals(QuestionBank.UnreadableException.Reason.CHANGED, changed.reason());
    }

    /**
     * Levels are read in any letter case, with spaces around them.
     */
    @Test
    void levelsAreReadInAnyCase() {
        assertEquals(Game.Level.MEDIUM, CsvQuestionFile.parseLevel(" medium ").orElseThrow());
        assertEquals(Game.Level.HARD, CsvQuestionFile.parseLevel("HARD").orElseThrow());
        assertTrue(CsvQuestionFile.parseLevel("").isEmpty());
    }

    /**
     * Topics are read in any letter case, with spaces or underscores.
     */
    @Test
    void topicsAreReadInAnyCase() {
        assertEquals(Question.Topic.QUALITY_ASSURANCE, CsvQuestionFile.parseTopic("Quality assurance").orElseThrow());
        assertEquals(Question.Topic.SOFTWARE_DESIGN, CsvQuestionFile.parseTopic("software_design").orElseThrow());
        assertTrue(CsvQuestionFile.parseTopic("Cooking").isEmpty());
    }

    /**
     * Topics are written to the file as they are named on the screen.
     */
    @Test
    void topicsAreWrittenAsOnTheScreen() {
        assertEquals("Design patterns", CsvQuestionFile.topicName(Question.Topic.DESIGN_PATTERNS));
        assertEquals("MVC", CsvQuestionFile.topicName(Question.Topic.MVC));
    }

    /**
     * Reads CSV text through a file.
     */
    private QuestionFile.Contents parse(String text) throws IOException {
        Path file = dir.resolve("in.csv");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return new QuestionFileCreator.Csv().load(file);
    }

    /**
     * @return why a file with these bytes is not a question file
     */
    private QuestionFile.NotAQuestionFileException.Reason notQuestions(byte[] bytes) throws IOException {
        Path file = dir.resolve("other.csv");
        Files.write(file, bytes);
        return assertThrows(QuestionFile.NotAQuestionFileException.class,
                () -> new QuestionFileCreator.Csv().load(file)).reason();
    }
}
