package ua.com.fielden.platform.entity.validation.test_entities;

import ua.com.fielden.platform.dsl.*;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.annotation.mutator.BeforeChange;
import ua.com.fielden.platform.entity.annotation.mutator.ClassParam;
import ua.com.fielden.platform.entity.annotation.mutator.Handler;

import java.util.ArrayList;
import java.util.List;

import static ua.com.fielden.platform.entity.annotation.IsProperty.MAX_LENGTH;

/// An entity for testing of [DslTextValidator].
///
@KeyType(String.class)
public class EntityWithDslTextValidation extends AbstractEntity<String> {

    /// A language that consists of the words separated by spaces, which should be the value of [#getWord()] each.
    ///
    public static class WordSupport implements IDslSupport<EntityWithDslTextValidation> {

        public static final String TEXT_TO_THROW = "throw", TEXT_TO_OVERFLOW_STACK = "overflow";

        /// The names of properties and the texts that were analysed.
        ///
        public static final List<String> CALLS = new ArrayList<>();

        @Override
        public DslAnalysis analyse(final EntityWithDslTextValidation entity, final CharSequence property, final String text) {
            CALLS.add(property + ": " + text);
            if (text.equals(TEXT_TO_THROW)) {
                throw new IllegalStateException("A detail for the log.");
            }
            if (text.equals(TEXT_TO_OVERFLOW_STACK)) {
                analyse(entity, property, text);
            }
            final var problems = new ArrayList<DslProblem>();
            int start = 0;
            for (final String word : text.split(" ")) {
                if (!word.isEmpty() && !word.equals(entity.getWord())) {
                    problems.add(new DslProblem(new DslRange(start, start + word.length()), "“%s” is not known.".formatted(word)));
                }
                start += word.length() + 1;
            }
            return new DslAnalysis(problems, List.of());
        }

        @Override
        public List<DslCompletion> complete(final EntityWithDslTextValidation entity, final CharSequence property, final String text, final int caret) {
            throw new UnsupportedOperationException();
        }

    }

    @IsProperty(length = 20)
    @BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = WordSupport.class)))
    private String text;

    @IsProperty(length = MAX_LENGTH)
    @BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = WordSupport.class)))
    private String unlimitedText;

    @IsProperty
    @BeforeChange(@Handler(DslTextValidator.class)) // an invalid declaration, as there is no language support
    private String textWithoutSupport;

    @IsProperty
    @Dependent("text")
    private String word;

    @Observable
    public EntityWithDslTextValidation setWord(final String word) {
        this.word = word;
        return this;
    }

    public String getWord() {
        return word;
    }

    @Observable
    public EntityWithDslTextValidation setTextWithoutSupport(final String textWithoutSupport) {
        this.textWithoutSupport = textWithoutSupport;
        return this;
    }

    public String getTextWithoutSupport() {
        return textWithoutSupport;
    }

    @Observable
    public EntityWithDslTextValidation setUnlimitedText(final String unlimitedText) {
        this.unlimitedText = unlimitedText;
        return this;
    }

    public String getUnlimitedText() {
        return unlimitedText;
    }

    @Observable
    public EntityWithDslTextValidation setText(final String text) {
        this.text = text;
        return this;
    }

    public String getText() {
        return text;
    }

}
