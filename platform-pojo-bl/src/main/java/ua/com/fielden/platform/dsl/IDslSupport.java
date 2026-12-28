package ua.com.fielden.platform.dsl;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.security.tokens.Template;

import java.util.List;

/// Support for a domain-specific language (DSL) in the editor of a property that holds text in that language.
/// An implementation is specified in the configuration of an Entity Master, with `asDslText`.
///
/// The editor calls it while the user types, to colour the text, to mark problems in it, and to offer completions.
/// It does not decide whether a value is acceptable, which remains up to the validators of the property.
///
/// Every implementation needs a security token, whose name consists of the simple name of the implementing class and `_CanExecute_Token`, see [Template#EXECUTE].
/// For example, `FormulaSupport` needs `FormulaSupport_CanExecute_Token`.
/// The editor remains an editor of plain text for users without this token, and for everyone if there is no such token.
/// This is the only token that is checked, so it should be granted together with the right to open the masters where the implementation is used.
///
/// Instances are created with the injector, one for every request, unless the implementation is a singleton.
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

    /// Analyses `text`, and returns the problems and the tokens in it.
    ///
    /// @param entity    the entity being edited, with its unsaved changes.
    ///                  The value of `property` in it is the one committed last, which can differ from `text`.
    /// @param property  the name of the property being edited, which tells apart the properties of an entity that share an implementation.
    /// @param text      the text in the editor; never `null`.
    ///
    DslAnalysis analyse(T entity, CharSequence property, String text);

    /// Returns what can be inserted at `caret`, in the order of display.
    ///
    /// The list should be limited to what matches the text before `caret`, as the editor displays all of it.
    ///
    /// @param entity    as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param property  as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param text      as in [#analyse(AbstractEntity, CharSequence, String)].
    /// @param caret     a position in `text`, from 0 to its length.
    ///
    List<DslCompletion> complete(T entity, CharSequence property, String text, int caret);

}
