package model;

import java.util.*;
import java.util.random.RandomGenerator;

/**
 * One multiple-choice question of the question bank (FR-42, FR-59, FR-65): text, four different answers, the index of
 * the correct one, an explanation, a difficulty, a topic and, for each wrong answer, why it is wrong (FR-44). The
 * English texts are the question itself; a question can also carry translations of all its texts into Hebrew, Arabic,
 * Russian and Spanish, which are shown in those languages ({@link #in(String)}). A text that has no translation is
 * shown in English.
 *
 * @param id           unique number given by the bank (FR-65)
 * @param text         the question, 10–300 characters
 * @param answers      exactly four different answers, 1–100 characters each
 * @param correctIndex index (0–3) of the correct answer
 * @param explanation  why the correct answer is right, 1–300 characters (FR-44)
 * @param level        question difficulty: decides the reward or penalty of 1, 2 or 3 steps (FR-43)
 * @param topic        curriculum topic (FR-59)
 * @param whyWrong     for each answer, in the same order, why it is wrong, 0–300 characters; the entry of the correct
 *                     answer is always empty, and an empty entry of a wrong answer means none was written (FR-44)
 * @param translations the translations of the texts, by language code ({@link #LANGUAGES}); may be empty
 */
public record Question(int id, String text, List<String> answers, int correctIndex, String explanation, Game.Level level,
                       Topic topic, List<String> whyWrong, Map<String, Translation> translations) {

    /**
     * The codes of the languages a question can be translated into: Hebrew, Arabic, Russian and Spanish. New languages
     * are added at the end, so the columns of an older question file are the first columns of a newer one.
     */
    public static final List<String> LANGUAGES = List.of("he", "ar", "ru", "es");

    /** Shortest allowed question text (FR-65). */
    public static final int TEXT_MIN = 10;
    /** Longest allowed question text (FR-65). */
    public static final int TEXT_MAX = 300;
    /** Number of answers of every question (FR-42). */
    public static final int ANSWER_COUNT = 4;
    /** Longest allowed answer (FR-65). */
    public static final int ANSWER_MAX = 100;
    /** Longest allowed explanation (FR-65). */
    public static final int EXPLANATION_MAX = 300;
    /** Longest allowed explanation of why one wrong answer is wrong (FR-44, FR-65). */
    public static final int WHY_WRONG_MAX = 300;

    /**
     * Trims the texts and checks every FR-65 rule. The explanation of the correct answer is always kept empty.
     *
     * @throws IllegalArgumentException with a list of the broken rules
     */
    public Question {
        text = text == null ? "" : text.strip();
        explanation = explanation == null ? "" : explanation.strip();
        answers = answers == null ? List.of() : answers.stream().map(a -> a == null ? "" : a.strip()).toList();
        whyWrong = normalizedWhyWrong(whyWrong, correctIndex);
        List<Problem> problems = problems(text, answers, correctIndex, explanation, level, topic, whyWrong);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("Invalid question: " + problems);
        }
        Map<String, Translation> kept = new TreeMap<>();
        if (translations != null) {
            for (Map.Entry<String, Translation> entry : translations.entrySet()) {
                if (LANGUAGES.contains(entry.getKey()) && entry.getValue() != null && !entry.getValue().isEmpty()) {
                    kept.put(entry.getKey(), entry.getValue());
                }
            }
        }
        translations = Collections.unmodifiableMap(kept);
    }

    /**
     * A question with explanations of its wrong answers but no translations.
     *
     * @param id           unique number given by the bank
     * @param text         the question
     * @param answers      exactly four different answers
     * @param correctIndex index (0–3) of the correct answer
     * @param explanation  why the correct answer is right
     * @param level        question difficulty
     * @param topic        curriculum topic
     * @param whyWrong     for each answer, why it is wrong
     */
    public Question(int id, String text, List<String> answers, int correctIndex, String explanation, Game.Level level,
                    Topic topic, List<String> whyWrong) {
        this(id, text, answers, correctIndex, explanation, level, topic, whyWrong, Map.of());
    }

    /**
     * The texts of a question in one other language. An empty text means it was not translated, so the English one
     * is shown.
     *
     * @param text        the question
     * @param answers     the four answers, in the same order as the English ones
     * @param explanation why the correct answer is right
     * @param whyWrong    for each answer, why it is wrong
     */
    public record Translation(String text, List<String> answers, String explanation, List<String> whyWrong) {

        /**
         * Trims every text and makes both lists four entries long.
         */
        public Translation {
            text = text == null ? "" : text.strip();
            explanation = explanation == null ? "" : explanation.strip();
            answers = fourTexts(answers);
            whyWrong = fourTexts(whyWrong);
        }

        /**
         * @return {@code true} if nothing is translated
         */
        public boolean isEmpty() {
            return text.isEmpty() && explanation.isEmpty() && answers.stream().allMatch(String::isEmpty)
                    && whyWrong.stream().allMatch(String::isEmpty);
        }

        /**
         * Four trimmed entries; missing ones are empty.
         */
        private static List<String> fourTexts(List<String> given) {
            List<String> result = new ArrayList<>();
            for (int i = 0; i < ANSWER_COUNT; i++) {
                String value = given != null && i < given.size() && given.get(i) != null ? given.get(i).strip() : "";
                result.add(value);
            }
            return List.copyOf(result);
        }
    }

    /**
     * The question in a language: every text that is translated into it, and the English text where there is no
     * translation. For English, or a language without a translation, the question itself.
     *
     * @param language a language code, such as "en" or "he"
     * @return the question to show in that language
     */
    public Question in(String language) {
        Translation t = translations.get(language);
        if (t == null) {
            return this;
        }
        List<String> shownAnswers = new ArrayList<>();
        List<String> shownWhyWrong = new ArrayList<>();
        for (int i = 0; i < ANSWER_COUNT; i++) {
            shownAnswers.add(t.answers().get(i).isEmpty() ? answers.get(i) : t.answers().get(i));
            shownWhyWrong.add(t.whyWrong().get(i).isEmpty() ? whyWrong(i) : t.whyWrong().get(i));
        }
        try {
            return new Question(id, t.text().isEmpty() ? text : t.text(), shownAnswers, correctIndex,
                    t.explanation().isEmpty() ? explanation : t.explanation(), level, topic, shownWhyWrong,
                    translations);
        } catch (IllegalArgumentException e) {
            // A translation that breaks a rule (for example two equal answers) is not shown.
            return this;
        }
    }

    /**
     * Checks the texts of a translation. Each text may be left empty (the English one is then shown); a text that is
     * written follows the length rule of its English text, and the four answers as they will be shown, translated or
     * English, must still differ.
     *
     * @param englishAnswers the four English answers
     * @param translation    the texts in another language
     * @return the broken rules, empty if the translation can be saved
     */
    public static List<Problem> translationProblems(List<String> englishAnswers, Translation translation) {
        List<Problem> problems = new ArrayList<>();
        int length = translation.text().length();
        if (length > 0 && (length < TEXT_MIN || length > TEXT_MAX)) {
            problems.add(Problem.TEXT_LENGTH);
        }
        if (translation.answers().stream().anyMatch(answer -> answer.length() > ANSWER_MAX)) {
            problems.add(Problem.ANSWER_LENGTH);
        }
        Set<String> shown = new HashSet<>();
        for (int i = 0; i < ANSWER_COUNT; i++) {
            String english = englishAnswers != null && i < englishAnswers.size() && englishAnswers.get(i) != null
                    ? englishAnswers.get(i).strip() : "";
            String answer = translation.answers().get(i).isEmpty() ? english : translation.answers().get(i);
            shown.add(answer.toLowerCase(Locale.ROOT));
        }
        if (shown.size() != ANSWER_COUNT) {
            problems.add(Problem.ANSWERS_NOT_DIFFERENT);
        }
        if (translation.explanation().length() > EXPLANATION_MAX) {
            problems.add(Problem.EXPLANATION_LENGTH);
        }
        if (translation.whyWrong().stream().anyMatch(why -> why.length() > WHY_WRONG_MAX)) {
            problems.add(Problem.WHY_WRONG_LENGTH);
        }
        return problems;
    }

    /**
     * @param newTranslations the translations, by language code
     * @return the same question with these translations
     */
    public Question withTranslations(Map<String, Translation> newTranslations) {
        return new Question(id, text, answers, correctIndex, explanation, level, topic, whyWrong, newTranslations);
    }

    /**
     * A question without explanations of the wrong answers, as kept in older bank files.
     *
     * @param id           unique number given by the bank
     * @param text         the question
     * @param answers      exactly four different answers
     * @param correctIndex index (0–3) of the correct answer
     * @param explanation  why the correct answer is right
     * @param level        question difficulty
     * @param topic        curriculum topic
     */
    public Question(int id, String text, List<String> answers, int correctIndex, String explanation, Game.Level level,
                    Topic topic) {
        this(id, text, answers, correctIndex, explanation, level, topic, List.of(), Map.of());
    }

    /**
     * @return the same question with another id (used when the bank gives a new question its number)
     */
    public Question withId(int newId) {
        return new Question(newId, text, answers, correctIndex, explanation, level, topic, whyWrong, translations);
    }

    /**
     * @param newWhyWrong for each answer, why it is wrong
     * @return the same question with these explanations of the wrong answers
     */
    public Question withWhyWrong(List<String> newWhyWrong) {
        return new Question(id, text, answers, correctIndex, explanation, level, topic, newWhyWrong, translations);
    }

    /**
     * @param index index of an answer, 0–3
     * @return why that answer is wrong; empty for the correct answer and when none was written
     */
    public String whyWrong(int index) {
        return index >= 0 && index < whyWrong.size() ? whyWrong.get(index) : "";
    }

    /**
     * @return {@code true} if every wrong answer has its own explanation
     */
    public boolean explainsEveryWrongAnswer() {
        for (int i = 0; i < ANSWER_COUNT; i++) {
            if (i != correctIndex && whyWrong(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Four trimmed entries, one per answer, with the entry of the correct answer empty.
     */
    private static List<String> normalizedWhyWrong(List<String> given, int correctIndex) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < ANSWER_COUNT; i++) {
            String value = given != null && i < given.size() && given.get(i) != null ? given.get(i).strip() : "";
            result.add(i == correctIndex ? "" : value);
        }
        return List.copyOf(result);
    }

    /**
     * @return the text of the correct answer
     */
    public String correctAnswer() {
        return answers.get(correctIndex);
    }

    /**
     * @return how many steps a right answer moves forward and a wrong answer moves back: 1, 2 or 3 (FR-43)
     */
    public int steps() {
        return level.answerSteps();
    }

    /**
     * Checks the FR-65 rules without creating a question, so the editor can show every problem at once.
     *
     * @param text        question text
     * @param answers     the answers (should be four)
     * @param correct     index of the correct answer
     * @param explanation explanation text
     * @param level       difficulty, must not be {@code null}
     * @param topic       topic, must not be {@code null}
     * @return the broken rules, empty if the question is valid
     */
    public static List<Problem> problems(String text, List<String> answers, int correct, String explanation,
                                         Game.Level level, Topic topic) {
        return problems(text, answers, correct, explanation, level, topic, List.of());
    }

    /**
     * Checks the FR-65 rules, including the explanations of the wrong answers, without creating a question.
     *
     * @param text        question text
     * @param answers     the answers (should be four)
     * @param correct     index of the correct answer
     * @param explanation explanation text
     * @param level       difficulty, must not be {@code null}
     * @param topic       topic, must not be {@code null}
     * @param whyWrong    for each answer, why it is wrong (the entry of the correct answer is not checked)
     * @return the broken rules, empty if the question is valid
     */
    public static List<Problem> problems(String text, List<String> answers, int correct, String explanation,
                                         Game.Level level, Topic topic, List<String> whyWrong) {
        List<Problem> problems = new ArrayList<>();
        int length = text == null ? 0 : text.strip().length();
        if (length < TEXT_MIN || length > TEXT_MAX) {
            problems.add(Problem.TEXT_LENGTH);
        }
        if (answers == null || answers.size() != ANSWER_COUNT) {
            problems.add(Problem.ANSWER_LENGTH);
        } else {
            Set<String> distinct = new HashSet<>();
            for (String answer : answers) {
                String a = answer == null ? "" : answer.strip();
                if (a.isEmpty() || a.length() > ANSWER_MAX) {
                    problems.add(Problem.ANSWER_LENGTH);
                    break;
                }
            }
            for (String answer : answers) {
                distinct.add(answer == null ? "" : answer.strip().toLowerCase(Locale.ROOT));
            }
            if (distinct.size() != ANSWER_COUNT) {
                problems.add(Problem.ANSWERS_NOT_DIFFERENT);
            }
        }
        if (correct < 0 || correct >= ANSWER_COUNT) {
            problems.add(Problem.NO_CORRECT_ANSWER);
        }
        int explained = explanation == null ? 0 : explanation.strip().length();
        if (explained < 1 || explained > EXPLANATION_MAX) {
            problems.add(Problem.EXPLANATION_LENGTH);
        }
        if (level == null) {
            problems.add(Problem.NO_LEVEL);
        }
        if (topic == null) {
            problems.add(Problem.NO_TOPIC);
        }
        if (whyWrong != null) {
            for (int i = 0; i < whyWrong.size(); i++) {
                String why = whyWrong.get(i) == null ? "" : whyWrong.get(i).strip();
                if (i != correct && why.length() > WHY_WRONG_MAX) {
                    problems.add(Problem.WHY_WRONG_LENGTH);
                    break;
                }
            }
        }
        return problems;
    }

    /**
     * The rules a question can break (FR-65). The screens turn each one into a translated message.
     */
    public enum Problem {
        /** The question text is not 10–300 characters long. */
        TEXT_LENGTH,
        /** An answer is empty or longer than 100 characters. */
        ANSWER_LENGTH,
        /** Two answers are the same. */
        ANSWERS_NOT_DIFFERENT,
        /** No correct answer is marked. */
        NO_CORRECT_ANSWER,
        /** The explanation is empty or longer than 300 characters. */
        EXPLANATION_LENGTH,
        /** No difficulty was chosen. */
        NO_LEVEL,
        /** No topic was chosen. */
        NO_TOPIC,
        /** An explanation of a wrong answer is longer than 300 characters. */
        WHY_WRONG_LENGTH
    }

    /**
     * The curriculum topics of the course (FR-59). Requirements, reviews and maintenance were added in iteration 3, so
     * the questions cover every topic of the course.
     */
    public enum Topic {
        AGILE,
        MVC,
        DESIGN_PATTERNS,
        QUALITY_ASSURANCE,
        SOFTWARE_DESIGN,
        REQUIREMENTS,
        REVIEWS,
        MAINTENANCE
    }

    /**
     * Where a game gets its questions from. The real game uses a {@link Deck} of the bank; tests pass fixed
     * questions.
     */
    @FunctionalInterface
    public interface Source {

        /**
         * @param level the difficulty of the question square (FR-42)
         * @return a question of that difficulty
         */
        Question next(Game.Level level);

        /**
         * A question of a difficulty and a topic, for the admin's test mode (NFR-30). This default suits fixed test
         * sources: it takes the next question of the difficulty and accepts it only if its topic fits.
         *
         * @param level the difficulty
         * @param topic the topic, or {@code null} for any topic
         * @return a question of that difficulty and topic
         * @throws NoSuchElementException if there is no question of that difficulty about that topic
         */
        default Question next(Game.Level level, Topic topic) {
            Question question = next(level);
            if (topic != null && question.topic() != topic) {
                throw new NoSuchElementException("No " + level + " question about " + topic);
            }
            return question;
        }
    }

    /**
     * The questions of one game (FR-45, FR-68): a copy of the bank taken when the game starts, so admin changes only
     * count from the next game. Each difficulty is shuffled and dealt without repeats; when all questions of a
     * difficulty were asked, that difficulty is shuffled again.
     */
    public static final class Deck implements Source {

        private final Map<Game.Level, List<Question>> all = new EnumMap<>(Game.Level.class);
        private final Map<Game.Level, Deque<Question>> remaining = new EnumMap<>(Game.Level.class);
        private final RandomGenerator rng;

        /**
         * @param questions the questions to deal from
         * @param rng       random source for shuffling
         */
        public Deck(Collection<Question> questions, RandomGenerator rng) {
            this.rng = Objects.requireNonNull(rng);
            for (Game.Level level : Game.Level.values()) {
                all.put(level, questions.stream().filter(q -> q.level() == level).toList());
                remaining.put(level, new ArrayDeque<>());
            }
        }

        @Override
        public Question next(Game.Level level) {
            Deque<Question> pile = remaining.get(level);
            if (pile.isEmpty()) {
                List<Question> shuffled = new ArrayList<>(all.get(level));
                if (shuffled.isEmpty()) {
                    throw new IllegalStateException("No " + level + " questions in the bank");
                }
                Collections.shuffle(shuffled, rng);
                pile.addAll(shuffled);
            }
            return pile.poll();
        }

        /**
         * Deals the next question of a difficulty about one topic: the first one of that topic still in the pile, so it
         * is not asked again soon. If the pile has none left, one of that topic is picked again at random.
         *
         * @param level the difficulty
         * @param topic the topic, or {@code null} for any topic
         * @return a question of that difficulty and topic
         * @throws NoSuchElementException if the bank has no question of that difficulty about that topic
         */
        @Override
        public Question next(Game.Level level, Topic topic) {
            if (topic == null) {
                return next(level);
            }
            for (Iterator<Question> it = remaining.get(level).iterator(); it.hasNext(); ) {
                Question q = it.next();
                if (q.topic() == topic) {
                    it.remove();
                    return q;
                }
            }
            List<Question> matching = all.get(level).stream().filter(q -> q.topic() == topic).toList();
            if (matching.isEmpty()) {
                throw new NoSuchElementException("No " + level + " question about " + topic);
            }
            return matching.get(rng.nextInt(matching.size()));
        }

        /**
         * @param level a difficulty
         * @param topic a topic
         * @return {@code true} if this deck has at least one question of that difficulty about that topic
         */
        public boolean has(Game.Level level, Topic topic) {
            return all.get(level).stream().anyMatch(q -> topic == null || q.topic() == topic);
        }
    }

    /**
     * The computer does not know the answer: it picks one of the four at random.
     *
     * @param question the question
     * @param rng      random source
     * @return the chosen answer index
     */
    public static int computerAnswer(Question question, RandomGenerator rng) {
        return rng.nextInt(question.answers().size());
    }
}
