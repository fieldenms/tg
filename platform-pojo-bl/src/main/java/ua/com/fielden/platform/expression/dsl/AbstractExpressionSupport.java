package ua.com.fielden.platform.expression.dsl;

import org.apache.commons.text.similarity.JaroWinklerSimilarity;
import ua.com.fielden.platform.dsl.*;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.expression.*;
import ua.com.fielden.platform.expression.ast.AstNode;
import ua.com.fielden.platform.expression.automata.SequenceRecognitionFailed;
import ua.com.fielden.platform.expression.dsl.ExpressionProperties.PropertyOwner;
import ua.com.fielden.platform.expression.dsl.ExpressionProperties.PropertyType;
import ua.com.fielden.platform.expression.exception.RecognitionException;
import ua.com.fielden.platform.expression.exception.semantic.DivisionByZeroException;
import ua.com.fielden.platform.expression.exception.semantic.IncompatibleOperandException;
import ua.com.fielden.platform.expression.exception.semantic.SemanticException;
import ua.com.fielden.platform.expression.exception.semantic.UnsupportedTypeException;
import ua.com.fielden.platform.reflection.TitlesDescsGetter;
import ua.com.fielden.platform.types.Money;

import java.util.*;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.stream.Stream;

import static java.util.Comparator.comparingDouble;
import static java.util.Comparator.comparingInt;
import static org.apache.commons.lang3.StringUtils.containsIgnoreCase;
import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.apache.commons.lang3.StringUtils.startsWithIgnoreCase;
import static ua.com.fielden.platform.expression.EgTokenCategory.*;
import static ua.com.fielden.platform.expression.ExpressionLexer.isWhitespace;

/// Support for the Expression Language in DSL text editors.
/// This is the language of calculated properties, which is compiled by [ExpressionText2ModelConverter].
///
/// An implementation specifies the type of entities that expressions refer to, which can depend on the values of the entity being edited.
/// As any other language support, it needs a security token, see [IDslSupport].
/// For example:
/// ```java
/// public class FormulaSupport extends AbstractExpressionSupport<Formula> {
///     @Override
///     protected Optional<Class<? extends AbstractEntity<?>>> contextType(final Formula formula, final CharSequence property) {
///         return Optional.of(Vehicle.class);
///     }
/// }
/// ```
///
/// A property is offered if users can see it elsewhere, and queries can use it: it is persistent or calculated, or belongs to a synthetic entity.
/// If a [Money] property is stored as several values, only its parts can be used, e.g., `price.amount`.
/// Queries cannot use the properties of a value that is a synthetic entity.
/// Properties that users cannot see are reported as non-existent.
/// The language itself accepts any property, incl. invisible ones, so expressions that come from users should be validated with [DslTextValidator], which refuses those with problems.
///
/// @param <T> the type of the entity with the property that holds an expression.
///
public abstract class AbstractExpressionSupport<T extends AbstractEntity<?>> implements IDslSupport<T> {

    public static final DslCompletionKind
            PROPERTY_KIND = new DslCompletionKind("Property", DslTokenKind.NAME),
            FUNCTION_KIND = new DslCompletionKind("Function", DslTokenKind.FUNCTION),
            KEYWORD_KIND = new DslCompletionKind("Keyword", DslTokenKind.KEYWORD);

    public static final String
            ERR_UNKNOWN_PROPERTY = "Property “%s” does not exist in %s.",
            ERR_UNUSABLE_PROPERTY = "Property “%s” cannot be used in expressions.",
            ERR_SEVERAL_PARTS = "Property “%s” has several parts. Use one of them, such as “%s”.",
            ERR_UNKNOWN_FUNCTION = "Function “%s” does not exist.",
            ERR_UNKNOWN_CHARACTER = "“%s” is not a part of the language.",
            ERR_WORD_FOR_OPERATOR = "Conditions are combined with && (and) and || (or).",
            ERR_UNCLOSED_TEXT = "The closing quotation mark is missing.",
            ERR_INVALID_TEXT = "This text has characters that are not supported.",
            ERR_UNCLOSED_DATE = "The closing apostrophe is missing.",
            ERR_INVALID_DATE = "This is not a date. Dates are written as '2001-12-31' or '2001-12-31 23:59:59'.",
            ERR_INCOMPLETE_NAME = "The name is not complete.",
            ERR_NUMBER_TOO_LARGE = "The number is too large.",
            ERR_SELF_OUTSIDE_COUNT = "SELF can only be used as COUNT(SELF).",
            ERR_TOO_DEEPLY_NESTED = "The expression is nested too deeply here.",
            ERR_INCOMPLETE = "The expression is not complete.",
            ERR_UNCLOSED_BRACKET = "The closing bracket is missing.",
            ERR_UNEXPECTED = "“%s” is not expected here.",
            ERR_INCOMPATIBLE_LEVELS = "Aggregated values, such as those of SUM, cannot be combined with individual ones.",
            ERR_INAPPLICABLE = "“%s” cannot be applied to values of these types.",
            ERR_DIVISION_BY_ZERO = "It is not possible to divide by zero.",
            ERR_INVALID_VALUE = "This value cannot be used here.",
            ERR_DATE_EXPECTED = "A date is expected here.";

    static final int
            MAX_NESTING = 50,
            MAX_PROBLEMS = 20;

    /// How similar a name should be to an unknown one to be suggested instead of it, where 1 means the same.
    /// Names with a mistype are above this limit, e.g., `MNTH` and `MONTH`, and those with different meanings are below it, e.g., `ABS` and `AVG`, or `taxAmount` and `amount`.
    private static final double MIN_SIMILARITY = 0.9;

    private static final List<DslCompletion> KEYWORDS = List.of(
            keyword("CASE", "Chooses a value by conditions.", "CASE WHEN qty > 10 THEN \"High\" ELSE \"Low\" END"),
            keyword("WHEN", "Precedes a condition in CASE.", "CASE WHEN qty > 10 THEN \"High\" ELSE \"Low\" END"),
            keyword("THEN", "Precedes the value for a condition in CASE.", "CASE WHEN qty > 10 THEN \"High\" ELSE \"Low\" END"),
            keyword("ELSE", "Precedes the value in CASE for when none of the conditions is satisfied.", "CASE WHEN qty > 10 THEN \"High\" ELSE \"Low\" END"),
            keyword("END", "Ends CASE.", "CASE WHEN qty > 10 THEN \"High\" ELSE \"Low\" END"),
            keyword("NOW", "The current date and time.", "DAYS(NOW, date)"),
            keyword("NULL", "No value, to compare with.", "date <> NULL"),
            keyword("TRUE", "The value of a boolean property that is ticked.", "active = TRUE"),
            keyword("FALSE", "The value of a boolean property that is not ticked.", "active = FALSE"),
            keyword("SELF", "The entity itself, to count entities.", "COUNT(SELF)"));

    /// Returns the type of entities that expressions refer to.
    /// If it is empty, e.g., because the user has not chosen it yet, names of properties are neither offered nor checked.
    ///
    /// @param entity    the entity being edited, with its unsaved changes.
    /// @param property  the name of the property with an expression.
    ///
    protected abstract Optional<Class<? extends AbstractEntity<?>>> contextType(T entity, CharSequence property);

    /// Checks an expression that is correct as far as the language is concerned, e.g., that it yields a value of a certain type.
    /// Returns the message to display if it is not suitable for `property`.
    ///
    /// @param expression  the root node, which provides the type and the model.
    /// @param entity      the entity being edited, with its unsaved changes.
    /// @param property    the name of the property with an expression.
    ///
    protected Optional<String> check(final AstNode expression, final T entity, final CharSequence property) {
        return Optional.empty();
    }

    // ---------------------------------------- Analysis ----------------------------------------

    @Override
    public final DslAnalysis analyse(final T entity, final CharSequence property, final String text) {
        if (text.isBlank()) {
            return new DslAnalysis(List.of(), List.of());
        }
        final var maybeContext = contextType(entity, property);
        final var problems = new ArrayList<DslProblem>();
        final var tokens = scan(text, problems);
        checkOperators(tokens, text, problems);
        checkWords(tokens, text, problems);
        final boolean understood = problems.isEmpty();
        checkOperands(tokens, maybeContext, text, problems);

        // If some characters or words are not a part of the language, mistakes in the order of the remaining tokens would be misleading.
        if (understood) {
            findSyntaxProblem(tokens, text).ifPresent(problems::add);
        }
        if (problems.isEmpty()) {
            maybeContext.flatMap(context -> findSemanticProblem(context, entity, property, text)).ifPresent(problems::add);
        }

        return new DslAnalysis(
                problems.stream().sorted(comparingInt(problem -> problem.range().start())).limit(MAX_PROBLEMS).toList(),
                tokens.stream().map(token -> new DslToken(rangeOf(token, text), kindOf(token))).toList());
    }

    /// Splits `text` into tokens, resuming after what cannot be recognised.
    ///
    private static List<Token> scan(final String text, final List<DslProblem> problems) {
        final var tokens = new ArrayList<Token>();
        int offset = 0;
        while (problems.size() < MAX_PROBLEMS && skipWhitespace(text, offset) < text.length()) {
            final var lexer = new ExpressionLexer(text.substring(offset));
            try {
                for (var token = lexer.nextToken(); token.category != EOF; token = lexer.nextToken()) {
                    tokens.add(new Token(token.category, token.text, offset + token.beginIndex, offset + token.endIndex));
                }
                return tokens;
            } catch (final SequenceRecognitionFailed ex) {
                final var problem = describeUnrecognised(text, skipWhitespace(text, offset + ex.position()));
                problems.add(problem);
                offset = problem.range().end();
            }
        }
        return tokens;
    }

    private static DslProblem describeUnrecognised(final String text, final int start) {
        final char first = text.charAt(start);
        if (first == '"' || first == '\'') {
            final int closing = text.indexOf(first, start + 1);
            final boolean isText = first == '"';
            return closing < 0
                    ? new DslProblem(new DslRange(start, text.length()), isText ? ERR_UNCLOSED_TEXT : ERR_UNCLOSED_DATE)
                    : new DslProblem(new DslRange(start, closing + 1), isText ? ERR_INVALID_TEXT : ERR_INVALID_DATE);
        }
        if (isNamePart(first) && !Character.isDigit(first)) {
            return new DslProblem(new DslRange(start, endOfName(text, start)), ERR_INCOMPLETE_NAME);
        }
        if (text.startsWith("!=", start)) {
            return new DslProblem(new DslRange(start, start + 2), ERR_UNKNOWN_CHARACTER.formatted("!="), "<>");
        }
        final int end = text.offsetByCodePoints(start, 1);
        final var range = new DslRange(start, end);
        return switch (first) {
            case '&' -> new DslProblem(range, ERR_WORD_FOR_OPERATOR, "&&");
            case '|' -> new DslProblem(range, ERR_WORD_FOR_OPERATOR, "||");
            default -> new DslProblem(range, ERR_UNKNOWN_CHARACTER.formatted(text.substring(start, end)));
        };
    }

    /// Finds `==`, which is recognised as two tokens.
    ///
    private static void checkOperators(final List<Token> tokens, final String text, final List<DslProblem> problems) {
        for (int index = 1; index < tokens.size(); index++) {
            if (tokens.get(index - 1).category == EQ && tokens.get(index).category == EQ) {
                final var range = new DslRange(rangeOf(tokens.get(index - 1), text).start(), rangeOf(tokens.get(index), text).end());
                problems.add(new DslProblem(range, ERR_UNKNOWN_CHARACTER.formatted("=="), "="));
            }
        }
    }

    /// Finds words that are recognised as names of properties, but are not used as such.
    ///
    private static void checkWords(final List<Token> tokens, final String text, final List<DslProblem> problems) {
        for (int index = 0; index < tokens.size(); index++) {
            final var token = tokens.get(index);
            if (token.category == NAME) {
                final boolean isFunction = index + 1 < tokens.size() && tokens.get(index + 1).category == LPAREN;
                checkWord(token.text, isFunction, rangeOf(token, text)).ifPresent(problems::add);
            }
        }
    }

    private static Optional<DslProblem> checkWord(final String word, final boolean isFunction, final DslRange range) {
        if (word.equalsIgnoreCase(AND.name())) {
            return Optional.of(new DslProblem(range, ERR_WORD_FOR_OPERATOR, "&&"));
        }
        if (word.equalsIgnoreCase(OR.name())) {
            return Optional.of(new DslProblem(range, ERR_WORD_FOR_OPERATOR, "||"));
        }
        if (word.equalsIgnoreCase(SELF.name())) {
            return Optional.of(new DslProblem(range, ERR_SELF_OUTSIDE_COUNT));
        }
        if (isFunction) {
            final var functions = Arrays.stream(ExpressionFunction.values()).map(Enum::name).toList();
            return Optional.of(new DslProblem(range, ERR_UNKNOWN_FUNCTION.formatted(word), closest(word, functions)));
        }
        return Optional.empty();
    }

    /// Checks names of properties and numbers one by one, so that all mistakes in them are reported at once.
    ///
    private static void checkOperands(
            final List<Token> tokens,
            final Optional<Class<? extends AbstractEntity<?>>> maybeContext,
            final String text,
            final List<DslProblem> problems)
    {
        for (final var token : tokens) {
            final var range = rangeOf(token, text);
            if ((token.category == INT || token.category == DATE_CONST) && !fitsInteger(token.text)) {
                problems.add(new DslProblem(range, ERR_NUMBER_TOO_LARGE));
            }
            // Words that have been reported are not names of properties.
            else if (token.category == NAME && problems.stream().noneMatch(problem -> problem.range().equals(range))) {
                maybeContext.flatMap(context -> checkProperty(token.text, range, context)).ifPresent(problems::add);
            }
        }
    }

    private static boolean fitsInteger(final String text) {
        final var digits = text.replaceAll("\\D", "");
        return digits.length() <= 10 && Long.parseLong(digits) <= Integer.MAX_VALUE;
    }

    private static Optional<DslProblem> checkProperty(final String path, final DslRange range, final Class<?> context) {
        final var names = List.of(path.split("\\."));
        var owner = PropertyOwner.of(context);
        for (int index = 0; index < names.size(); index++) {
            final var name = names.get(index);
            if (!ExpressionProperties.exists(owner, name)) {
                final int position = index;
                final var replacement = closest(name, ExpressionProperties.namesIn(owner)).map(closest -> {
                    final var corrected = new ArrayList<>(names);
                    corrected.set(position, closest);
                    return String.join(".", corrected);
                });
                final var ownerTitle = index == 0 ? titleOf(context) : "“%s”".formatted(String.join(".", names.subList(0, index)));
                return Optional.of(new DslProblem(range, ERR_UNKNOWN_PROPERTY.formatted(name, ownerTitle), replacement));
            }
            if (!ExpressionProperties.isQueryable(owner, name)) {
                return Optional.of(new DslProblem(range, ERR_UNUSABLE_PROPERTY.formatted(name)));
            }
            owner = ExpressionProperties.ownerAt(owner, List.of(name)).orElseThrow();
        }
        if (owner.hasSeveralParts()) {
            final var part = "%s.%s".formatted(path, owner.parts().getFirst());
            return Optional.of(new DslProblem(range, ERR_SEVERAL_PARTS.formatted(names.getLast(), part), part));
        }
        return Optional.empty();
    }

    private static String titleOf(final Class<?> type) {
        return TitlesDescsGetter.getEntityTitle((Class<? extends AbstractEntity<?>>) type);
    }

    /// Returns the candidate that is most similar to `name`, if any of them is similar enough.
    ///
    private static Optional<String> closest(final String name, final List<String> candidates) {
        final ToDoubleFunction<String> similarity = candidate -> new JaroWinklerSimilarity().apply(name.toLowerCase(), candidate.toLowerCase());
        return candidates.stream()
                .filter(candidate -> similarity.applyAsDouble(candidate) >= MIN_SIMILARITY)
                .max(comparingDouble(similarity));
    }

    private static Optional<DslProblem> findSyntaxProblem(final List<Token> tokens, final String text) {
        final var maybeTooDeep = findTooDeeplyNested(tokens);
        if (maybeTooDeep.isPresent()) {
            return maybeTooDeep.map(token -> new DslProblem(rangeOf(token, text), ERR_TOO_DEEPLY_NESTED));
        }

        final var parser = new ExpressionParser(tokens.toArray(Token[]::new));
        try {
            parser.parse();
            return Optional.empty();
        }
        // If tokens run out in the middle of a rule, the parser can throw a runtime exception.
        catch (final RecognitionException | RuntimeException ex) {
            if (parser.getFurthestPosition() < tokens.size()) {
                final var token = tokens.get(parser.getFurthestPosition());
                return Optional.of(new DslProblem(rangeOf(token, text), ERR_UNEXPECTED.formatted(token.text.trim())));
            }
            return Optional.of(findUnclosedBracket(tokens)
                                       .map(token -> new DslProblem(rangeOf(token, text), ERR_UNCLOSED_BRACKET))
                                       .orElseGet(() -> new DslProblem(rangeOf(tokens.getLast(), text), ERR_INCOMPLETE)));
        }
    }

    /// Finds the first token that exceeds the supported nesting, as the parser descends one level at a time.
    ///
    private static Optional<Token> findTooDeeplyNested(final List<Token> tokens) {
        int level = 0;
        for (final var token : tokens) {
            if (token.category == LPAREN || token.category == CASE) {
                level++;
            }
            else if (token.category == RPAREN || token.category == END) {
                level--;
            }
            if (level > MAX_NESTING) {
                return Optional.of(token);
            }
        }
        return Optional.empty();
    }

    /// Finds the innermost opening bracket without a closing one.
    ///
    private static Optional<Token> findUnclosedBracket(final List<Token> tokens) {
        final var opened = new ArrayDeque<Token>();
        for (final var token : tokens) {
            if (token.category == LPAREN) {
                opened.push(token);
            }
            else if (token.category == RPAREN) {
                opened.poll();
            }
        }
        return Optional.ofNullable(opened.peek());
    }

    private Optional<DslProblem> findSemanticProblem(
            final Class<? extends AbstractEntity<?>> context,
            final T entity,
            final CharSequence property,
            final String text)
    {
        try {
            return check(new ExpressionText2ModelConverter(context, text).convert(), entity, property)
                    .map(message -> new DslProblem(trim(text, 0, text.length()), message));
        } catch (final SemanticException ex) {
            return Optional.of(new DslProblem(rangeOf(ex.token(), text), describe(ex)));
        } catch (final RecognitionException ex) {
            return Optional.of(new DslProblem(trim(text, 0, text.length()), ex.getMessage()));
        }
    }

    private static String describe(final SemanticException ex) {
        if (ex instanceof IncompatibleOperandException) {
            return ERR_INCOMPATIBLE_LEVELS;
        }
        if (ex instanceof DivisionByZeroException) {
            return ERR_DIVISION_BY_ZERO;
        }
        if (ex instanceof UnsupportedTypeException unsupported && unsupported.getExpectedType().filter(Date.class::equals).isPresent()) {
            return ERR_DATE_EXPECTED;
        }
        return switch (kindOf(ex.token())) {
            case OPERATOR, FUNCTION, KEYWORD -> ERR_INAPPLICABLE.formatted(ex.token().text.trim());
            default -> ERR_INVALID_VALUE;
        };
    }

    // ---------------------------------------- Completion ----------------------------------------

    /// Completions that match the typed text better come first, starting with the name that is typed in full.
    /// Those that match it equally well are ordered by [Suitability] where an argument of a function starts, e.g., dates come first after `MONTH(`.
    ///
    @Override
    public final List<DslCompletion> complete(final T entity, final CharSequence property, final String text, final int caret) {
        if (isInLiteral(text, caret)) {
            return List.of();
        }
        final int start = startOfName(text, caret);
        final var typed = text.substring(start, caret);
        if (typed.startsWith(".") || typed.contains("..") || !typed.isEmpty() && Character.isDigit(typed.charAt(0))) {
            return List.of();
        }

        // The part of the name after the next dot is kept.
        int end = caret;
        while (end < text.length() && text.charAt(end) != '.' && isNamePart(text.charAt(end))) {
            end++;
        }
        final var range = new DslRange(start, end);
        final int dot = typed.lastIndexOf('.');
        final var path = dot < 0 ? "" : typed.substring(0, dot + 1);
        final var name = new TypedName(typed.substring(dot + 1), text.substring(start + dot + 1, end));

        final var argument = argumentAt(text, start, end);
        final var properties = contextType(entity, property).stream().flatMap(context -> completeProperty(context, path, name, range, argument));
        if (dot >= 0) {
            return inOrder(properties);
        }
        final int next = skipWhitespace(text, end);
        final boolean isBracketNext = next < text.length() && text.charAt(next) == '(';
        final var functions = Arrays.stream(ExpressionFunction.values())
                .flatMap(function -> match(name, function.name(), "", Suitability.of(function, argument.kinds), () -> completionOf(function, range, isBracketNext)));
        final var keywords = KEYWORDS.stream()
                .flatMap(keyword -> match(name, keyword.text(), "", Suitability.of(keyword, argument.kinds), () -> new DslCompletion(range, keyword.text(), keyword.label(), KEYWORD_KIND, keyword.type(), keyword.description(), keyword.example(), keyword.alias())));
        return inOrder(Stream.of(properties, functions, keywords).flatMap(matches -> matches));
    }

    private static List<DslCompletion> inOrder(final Stream<Match> matches) {
        return matches.sorted(comparingInt(Match::rank).thenComparing(Match::suitability)).map(Match::completion).toList();
    }

    /// Arguments of functions start after these characters.
    /// Nothing is offered inside quotes, and there are no other brackets and separators in the language.
    ///
    @Override
    public final String triggerCharacters() {
        return "(,";
    }

    private static Stream<Match> completeProperty(final Class<?> context, final String path, final TypedName typed, final DslRange range, final Argument argument) {
        final var parents = path.isEmpty() ? List.<String> of() : List.of(path.split("\\."));
        return ExpressionProperties.ownerAt(PropertyOwner.of(context), parents).stream()
                .flatMap(owner -> ExpressionProperties.namesIn(owner).stream()
                        .flatMap(name -> match(typed, name, ExpressionProperties.title(owner, name), Suitability.of(owner, path, name, argument), () -> completionOf(owner, path, name, range))));
    }

    private static DslCompletion completionOf(final PropertyOwner owner, final String path, final String name, final DslRange range) {
        final var text = path + name;
        return new DslCompletion(range, text, text, PROPERTY_KIND, ExpressionProperties.typeOf(owner, name).map(PropertyType::title), ExpressionProperties.description(owner, name), Optional.empty(),
                                 Optional.of(ExpressionProperties.title(owner, name)).filter(title -> !isBlank(title)));
    }

    private static DslCompletion completionOf(final ExpressionFunction function, final DslRange range, final boolean isBracketNext) {
        return new DslCompletion(range, isBracketNext ? function.name() : function.name() + "(", FUNCTION_KIND)
                .withLabel("%s(%s)".formatted(function.name(), function.parameters))
                .withType(function.type)
                .withDescription(function.description)
                .withExample(function.example);
    }

    private static DslCompletion keyword(final String text, final String description, final String example) {
        return new DslCompletion(DslRange.at(0), text, KEYWORD_KIND).withDescription(description).withExample(example);
    }

    /// Matches what was typed with a name, or else with its title.
    ///
    /// The first completion is the selected one, so the name that is typed in full comes first, preferably in the same case, e.g., function `YEAR` rather than property `year`.
    /// It is followed by names that start with what was typed, then by those that contain it, and then by those whose titles do.
    ///
    private static Stream<Match> match(final TypedName typed, final String name, final String title, final Suitability suitability, final Supplier<DslCompletion> completion) {
        final int rank = name.equals(typed.whole) ? 0
                : name.equalsIgnoreCase(typed.whole) ? 1
                : startsWithIgnoreCase(name, typed.beforeCaret) ? 2
                : containsIgnoreCase(name, typed.beforeCaret) ? 3
                : containsIgnoreCase(title, typed.beforeCaret) ? 4
                : -1;
        return rank < 0 ? Stream.empty() : Stream.of(new Match(rank, suitability, completion.get()));
    }

    private record Match(int rank, Suitability suitability, DslCompletion completion) {}

    /// The name at the caret, or that part of a dot-notated name which a completion replaces.
    ///
    /// @param beforeCaret  the beginning of the name, which completions have to match.
    /// @param whole        the name with what follows the caret.
    ///
    private record TypedName(String beforeCaret, String whole) {}

    /// How suitable a completion is for an argument of a function, from the most suitable to the least.
    /// Where no argument starts, all completions are equally suitable.
    ///
    private enum Suitability {
        /// A value of a kind that the function accepts.
        VALUE,
        /// Such a value that is already another argument of the function, e.g., `DAYS(date, date)` is always 0.
        REPEATED_VALUE,
        /// An entity, which may have properties with such values.
        ENTITY_WITH_VALUES,
        /// A function or `CASE` that can return such a value.
        CALCULATION,
        OTHER;

        static Suitability of(final PropertyOwner owner, final String path, final String name, final Argument argument) {
            final var kind = ExpressionProperties.typeOf(owner, name).map(PropertyType::kind);
            return kind.filter(argument.kinds::contains).isPresent() ? argument.otherProperties.contains(path + name) ? REPEATED_VALUE : VALUE
                    : !argument.kinds.isEmpty() && kind.filter(ValueKind.ENTITY::equals).isPresent() ? ENTITY_WITH_VALUES
                    : OTHER;
        }

        static Suitability of(final ExpressionFunction function, final Set<ValueKind> kinds) {
            return function.canReturn(kinds) ? CALCULATION : OTHER;
        }

        static Suitability of(final DslCompletion keyword, final Set<ValueKind> kinds) {
            return switch (keyword.text()) {
                case "NOW" -> kinds.contains(ValueKind.DATE) ? VALUE : OTHER;
                case "SELF" -> kinds.contains(ValueKind.ENTITY) ? VALUE : OTHER;
                case "CASE" -> kinds.isEmpty() ? OTHER : CALCULATION;
                default -> OTHER;
            };
        }
    }

    /// The argument of a function that starts where completions are offered.
    ///
    /// @param kinds            the kinds of values that the function accepts, which is empty if no argument starts there.
    /// @param otherProperties  the names of properties that are other arguments of the same function.
    ///
    private record Argument(Set<ValueKind> kinds, Set<String> otherProperties) {
        static final Argument NONE = new Argument(Set.of(), Set.of());
    }

    /// Returns the argument that starts at `start`, possibly after brackets for grouping, e.g., `SUM((`.
    /// The result is [Argument#NONE] anywhere else, such as after an operator or in `CASE`.
    ///
    /// @param end  the end of the name that a completion replaces, which is not one of the other arguments.
    ///
    private static Argument argumentAt(final String text, final int start, final int end) {
        final var tokens = scan(text.substring(0, start), new ArrayList<>());
        if (tokens.isEmpty() || !precedesArgument(tokens.getLast())) {
            return Argument.NONE;
        }
        int closed = 0;
        for (int index = tokens.size() - 1; index > 0; index--) {
            final var category = categoryOf(tokens.get(index));
            if (category == RPAREN) {
                closed++;
            }
            else if (category == LPAREN && closed > 0) {
                closed--;
            }
            else if (category == LPAREN && !precedesArgument(tokens.get(index - 1))) {
                final var arguments = Stream.concat(tokens.stream().skip(index), scan(text.substring(end), new ArrayList<>()).stream()).toList();
                return ExpressionFunction.of(categoryOf(tokens.get(index - 1)))
                        .map(function -> new Argument(function.accepts, propertiesIn(arguments)))
                        .orElse(Argument.NONE);
            }
        }
        return Argument.NONE;
    }

    /// Returns the names of properties that arguments start with, e.g., `date` in `(date, MIN(initDate))`.
    /// For dates, these are the arguments that are properties, as there are no operations with dates.
    ///
    /// @param tokens  the arguments with the opening bracket, and possibly with what follows the closing one.
    ///
    private static Set<String> propertiesIn(final List<Token> tokens) {
        final var names = new HashSet<String>();
        int depth = 0;
        for (int index = 0; index < tokens.size(); index++) {
            final var category = categoryOf(tokens.get(index));
            if (category == LPAREN) {
                depth++;
            }
            else if (category == RPAREN) {
                depth--;
                if (depth == 0) {
                    break;
                }
            }
            else if (category == NAME && depth == 1 && precedesArgument(tokens.get(index - 1))) {
                names.add(tokens.get(index).text);
            }
        }
        return names;
    }

    private static boolean precedesArgument(final Token token) {
        return categoryOf(token) == LPAREN || categoryOf(token) == COMMA;
    }

    // ---------------------------------------- Text ----------------------------------------

    private static boolean isInLiteral(final String text, final int caret) {
        char quote = 0;
        for (int index = 0; index < caret; index++) {
            final char symbol = text.charAt(index);
            if (quote == 0 && (symbol == '"' || symbol == '\'')) {
                quote = symbol;
            }
            else if (symbol == quote) {
                quote = 0;
            }
        }
        return quote != 0;
    }

    private static boolean isNamePart(final char symbol) {
        return symbol >= 'a' && symbol <= 'z' || symbol >= 'A' && symbol <= 'Z' || symbol >= '0' && symbol <= '9' || symbol == '_' || symbol == '.';
    }

    private static int startOfName(final String text, final int end) {
        int start = end;
        while (start > 0 && isNamePart(text.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    private static int endOfName(final String text, final int start) {
        int end = start;
        while (end < text.length() && isNamePart(text.charAt(end))) {
            end++;
        }
        return end;
    }

    private static int skipWhitespace(final String text, final int start) {
        int position = start;
        while (position < text.length() && isWhitespace(text.charAt(position))) {
            position++;
        }
        return position;
    }

    /// Returns the range of `token` without the whitespace around it, which the lexer includes.
    ///
    private static DslRange rangeOf(final Token token, final String text) {
        return trim(text, token.beginIndex, token.endIndex);
    }

    private static DslRange trim(final String text, final int start, final int end) {
        final int first = Math.min(skipWhitespace(text, start), end);
        int last = end;
        while (last > first && isWhitespace(text.charAt(last - 1))) {
            last--;
        }
        return new DslRange(first, last);
    }

    private static EgTokenCategory categoryOf(final Token token) {
        return EgTokenCategory.byIndex(token.category.getIndex());
    }

    private static DslTokenKind kindOf(final Token token) {
        final var category = categoryOf(token);
        return switch (category) {
            case INT, DECIMAL, DATE_CONST -> DslTokenKind.NUMBER;
            case STRING, DATE -> DslTokenKind.STRING;
            case NAME -> DslTokenKind.NAME;
            case CASE, WHEN, THEN, ELSE, END, NOW, NULL, TRUE, FALSE, SELF -> DslTokenKind.KEYWORD;
            case DAY_DIFF -> DslTokenKind.FUNCTION;
            default -> ExpressionFunction.of(category).isPresent() ? DslTokenKind.FUNCTION : DslTokenKind.OPERATOR;
        };
    }

}
