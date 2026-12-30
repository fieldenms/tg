package ua.com.fielden.platform.dsl;

import java.util.List;

/// The result of analysing a text.
///
/// @param problems  the problems, in the order of display.
/// @param tokens    the tokens, which determine the colours of the text.
///                  They should not overlap.
///                  Text outside of them, such as white space, has the default colour.
///
public record DslAnalysis(List<DslProblem> problems, List<DslToken> tokens) {

    public DslAnalysis {
        problems = List.copyOf(problems);
        tokens = List.copyOf(tokens);
    }

}
