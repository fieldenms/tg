package ua.com.fielden.platform.dsl;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.security.tokens.Template;

import java.util.List;

import static ua.com.fielden.platform.entity.annotation.IsProperty.DEFAULT_LENGTH;
import static ua.com.fielden.platform.entity.annotation.IsProperty.MAX_LENGTH;
import static ua.com.fielden.platform.reflection.AnnotationReflector.getPropertyAnnotationOptionally;

/// Support for a domain-specific language (DSL) in the editor of a property that holds text in that language.
/// An implementation is specified in the configuration of an Entity Master, with `asDslText`.
///
/// The editor calls it while the user types, to colour the text, to mark problems in it, and to offer completions.
/// It does not decide whether a value is acceptable, which remains up to the validators of the property.
/// [DslTextValidator] is a validator that uses the same implementation to refuse a text with problems.
///
/// Every implementation needs a security token, whose name consists of the simple name of the implementing class and `_CanExecute_Token`, see [Template#EXECUTE].
/// For example, `FormulaSupport` needs `FormulaSupport_CanExecute_Token`.
/// The editor remains an editor of plain text for users without this token, and for everyone if there is no such token.
/// This is the only token that is checked, so it should be granted together with the right to open the masters where the implementation is used.
///
/// Instances are created with the injector, one for every request, unless the implementation is a singleton.
/// [DslTextValidator] uses one instance for each property that it validates, and shares it between all entities of the same type, and thus threads.
/// Therefore, an implementation should not keep any state between calls.
///
/// An implementation should observe the following:
///
/// - The text is what the user has typed so far, so it is often incomplete or incorrect.
///   This includes an empty text, and one that is deeply nested.
/// - It only reads data, as calls are not a part of saving, and happen at any time while the user types.
/// - It responds quickly, as the user waits for completions and marks.
///   Regular expressions should not be prone to excessive backtracking, as the text is arbitrary.
/// - The values of an entity that has not been saved come from the client, incl. references to other entities.
///   Data that is found by such values should be retrieved with the data filter, so that names and descriptions do not disclose what the user may not see.
/// - Everything that is returned is displayed as text, so HTML has no effect.
///
/// If an implementation throws an exception, it is logged, and the editor continues as a plain text editor.
///
/// @param <T> the type of the entity with the property.
///            It can be a supertype of the entities of the masters where the implementation is used.
///
public interface IDslSupport<T extends AbstractEntity<?>> {

    /// The limit for properties that do not limit the length of their values.
    ///
    int DEFAULT_SUPPORTED_LENGTH = 20_000;

    /// Returns the length of the longest text of a property that is passed to its language support.
    /// It is the length declared for the property, or [#DEFAULT_SUPPORTED_LENGTH] if there is no limit.
    ///
    /// The editor does not request support for a longer text, the server refuses such requests, and [DslTextValidator] refuses such a text.
    ///
    static int maxSupportedLength(final Class<? extends AbstractEntity<?>> entityType, final CharSequence property) {
        return getPropertyAnnotationOptionally(IsProperty.class, entityType, property.toString())
               .map(IsProperty::length)
               .filter(length -> length > DEFAULT_LENGTH && length < MAX_LENGTH)
               .orElse(DEFAULT_SUPPORTED_LENGTH);
    }

    /// Analyses `text`, and returns the problems and the tokens in it.
    ///
    /// @param entity    the entity being edited, with its unsaved changes.
    ///                  The value of `property` in it is the last one that was committed and accepted by validators, which can differ from `text`.
    /// @param property  the name of the property being edited, which tells apart the properties of an entity that share an implementation.
    /// @param text      the text in the editor; never `null`.
    ///
    DslAnalysis analyse(T entity, CharSequence property, String text);

    /// Returns what can be inserted at `caret`, in the order of display.
    /// The first completion is the selected one, which Enter inserts, so a name that is typed in full should come first, even if a longer one is more suitable.
    ///
    /// The list should be limited to what matches the text before `caret`, as the editor displays all of it.
    /// While the user goes on typing, the editor narrows it down by [DslCompletion#text()] and [DslCompletion#alias()] until it receives the next one.
    /// Therefore, a completion that is found by something other than its text should have that as its alias.
    ///
    /// Completions are requested while a name is typed, after one of [#triggerCharacters()], and whenever the user asks for them.
    ///
    /// @param entity    as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param property  as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param text      as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param caret     a position in `text`, from 0 to its length.
    ///
    List<DslCompletion> complete(T entity, CharSequence property, String text, int caret);

    /// Returns the characters after which the editor requests completions, to offer what can follow.
    /// These are opening brackets and quotes, and separators, such as a comma between arguments.
    /// They can be typed, or come with an inserted completion, such as `min(`, and be followed by whitespace.
    /// A quote that closes another one on the same line has no such effect.
    ///
    /// By default, these are a comma, and all common brackets and quotes.
    /// An implementation should return only those that are a part of the language and have something to offer after them, as this saves requests.
    ///
    default String triggerCharacters() {
        return "([{,\"'`";
    }

}
