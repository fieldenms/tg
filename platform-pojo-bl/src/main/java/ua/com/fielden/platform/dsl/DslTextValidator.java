package ua.com.fielden.platform.dsl;

import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.meta.MetaProperty;
import ua.com.fielden.platform.entity.validation.IBeforeChangeEventHandler;
import ua.com.fielden.platform.error.Result;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Set;

import static com.google.common.html.HtmlEscapers.htmlEscaper;
import static java.util.stream.Collectors.joining;
import static org.apache.logging.log4j.LogManager.getLogger;
import static ua.com.fielden.platform.error.Result.*;

/// A validator for properties with text in a domain-specific language, which refuses a text with problems.
///
/// The text is analysed by the same implementation of [IDslSupport] that is specified for the editor of the property, so the reasons for refusing a text are the problems that the editor marks.
/// Unlike the editor, the validator applies to every assignment of the property, and does not depend on the security token of the implementation.
///
/// For example:
/// ```java
/// @IsProperty(length = 255)
/// @MapTo
/// @Title("Formula")
/// @BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = FormulaSupport.class)))
/// private String formula;
/// ```
///
/// If the analysis depends on other properties of the entity, they should be annotated with `@Dependent("formula")`, so that the text is validated again when they change.
///
/// As any other validator, it is not applied when an entity is retrieved.
/// A text that has become incorrect since it was saved, e.g., because the language has changed, does not prevent saving other changes of the entity.
///
/// The message names the property by its title and tells the number of problems, which are listed in the extended message.
///
/// A missing value is accepted, as `@Required` is responsible for it.
/// A text that cannot be checked is refused, either because it is longer than [IDslSupport#maxSupportedLength], or because the implementation throws an exception, which is logged.
///
public class DslTextValidator implements IBeforeChangeEventHandler<String> {

    public static final String
            ERR_PROBLEM = "1 problem in %s.",
            ERR_PROBLEMS = "%s problems in %s.",
            ERR_TEXT_IS_TOO_LONG = "%s cannot be checked, as it is longer than %s characters.",
            ERR_SUPPORT_FAILED = "%s cannot be checked due to an error.";

    static final String
            ERR_NO_SUPPORT = "Parameter [support] of [DslTextValidator] is missing for [%s.%s].",
            ERR_SUPPORT_FAILED_FOR_PROPERTY = "Language support [%s] has failed for [%s.%s].";

    private static final Logger LOGGER = getLogger();

    /// The language support, which is assigned from the parameter with the same name.
    ///
    protected IDslSupport<?> support;

    @Override
    public Result handle(final MetaProperty<String> property, final String text, final Set<Annotation> mutatorAnnotations) {
        final var entity = property.getEntity();
        if (support == null) {
            throw new EntityDefinitionException(ERR_NO_SUPPORT.formatted(entity.getType().getSimpleName(), property.getName()));
        }
        if (text == null) {
            return successful();
        }
        final int maxLength = IDslSupport.maxSupportedLength(entity.getType(), property.getName());
        if (text.length() > maxLength) {
            return failuref(ERR_TEXT_IS_TOO_LONG, property.getTitle(), maxLength);
        }

        final List<DslProblem> problems;
        try {
            problems = analyse(entity, property.getName(), text);
        } catch (final RuntimeException | StackOverflowError failure) { // the latter is caused by a recursive parser for a text that is deeply nested
            LOGGER.error(() -> ERR_SUPPORT_FAILED_FOR_PROPERTY.formatted(support.getClass().getName(), entity.getType().getSimpleName(), property.getName()), failure);
            return failuref(ERR_SUPPORT_FAILED, property.getTitle());
        }
        if (problems.isEmpty()) {
            return successful();
        }
        return failureEx(problems.size() == 1 ? ERR_PROBLEM.formatted(property.getTitle()) : ERR_PROBLEMS.formatted(problems.size(), property.getTitle()),
                         // Messages are plain text, which can quote the text being validated, while an extended message is displayed as HTML.
                         problems.stream().map(problem -> htmlEscaper().escape(problem.message())).collect(joining("<br>")));
    }

    @SuppressWarnings("unchecked")
    private List<DslProblem> analyse(final AbstractEntity<?> entity, final String property, final String text) {
        return ((IDslSupport<AbstractEntity<?>>) support).analyse(entity, property, text).problems();
    }

}
