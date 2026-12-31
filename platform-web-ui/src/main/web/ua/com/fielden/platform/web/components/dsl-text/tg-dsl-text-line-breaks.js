import { RangeSet, RangeValue, StateEffect, StateField, invertedEffects } from '/resources/polymer/lib/codemirror-lib.js';

/*
 * The code editor represents every line break as a single `\n`.
 * This module remembers the line breaks that were different in the original text, i.e., `\r\n` and `\r`.
 * So, displaying a text does not change it, and offsets of the server, which refer to the original text, can be converted.
 *
 * Below, a text is the original one with offsets, and a document is that of the code editor with positions.
 */

/**
 * A line break other than `\n`, which takes one position in a document.
 */
class LineBreak extends RangeValue {

    constructor (text) {
        super();
        this.text = text;
    }

    eq (other) {
        return other.text === this.text;
    }

}
// Text that is inserted right before or after a line break is not a part of it.
LineBreak.prototype.startSide = 1;
LineBreak.prototype.endSide = -1;

/**
 * Restores line breaks when their deletion is undone.
 * The value is an array of objects with the position and the text of a line break.
 */
const restoreLineBreaks = StateEffect.define({
    map: (breaks, mapping) => breaks.map(({ from, text }) => ({ from: mapping.mapPos(from, 1), text }))
});

/**
 * Calls `action` with the start and the end of every range that `changes` delete or replace.
 */
const forEachDeletedRange = (changes, action) => changes.iterChangedRanges((from, to) => {
    if (from < to) {
        action(from, to);
    }
}, true);

/**
 * Returns `breaks` after `changes`, without those that were deleted or replaced.
 */
const mapLineBreaks = (breaks, changes) => {
    forEachDeletedRange(changes, (start, end) => {
        breaks = breaks.update({ filterFrom: start, filterTo: end, filter: (from, to) => to <= start || end <= from });
    });
    return breaks.map(changes);
};

const lineBreaksField = StateField.define({
    create: () => RangeSet.empty,
    update: (breaks, { changes, effects }) => effects
        .filter(effect => effect.is(restoreLineBreaks))
        .reduce(
            (result, { value }) => result.update({ add: value.map(({ from, text }) => new LineBreak(text).range(from, from + 1)), sort: true }),
            mapLineBreaks(breaks, changes))
});

const undoDeletion = invertedEffects.of(({ changes, startState }) => {
    const deleted = [];
    forEachDeletedRange(changes, (start, end) => startState.field(lineBreaksField).between(start, end, (from, to, { text }) => {
        if (start < to && from < end) {
            deleted.push({ from, text });
        }
    }));
    return deleted.length > 0 ? [restoreLineBreaks.of(deleted)] : [];
});

/**
 * Returns an extension of the code editor that remembers the line breaks of `text`, which is the initial content of the document.
 */
export const lineBreaksOf = text => {
    const breaks = [];
    let shift = 0;
    for (const { 0: lineBreak, index } of text.matchAll(/\r\n?|\n/g)) {
        if (lineBreak !== '\n') {
            breaks.push(new LineBreak(lineBreak).range(index - shift, index - shift + 1));
        }
        shift += lineBreak.length - 1;
    }
    return [lineBreaksField.init(() => RangeSet.of(breaks)), undoDeletion];
};

/**
 * Returns the text for the document of `state`.
 */
export const textOf = state => {
    let text = '', last = 0;
    state.field(lineBreaksField).between(0, state.doc.length, (from, to, lineBreak) => {
        text += state.sliceDoc(last, from) + lineBreak.text;
        last = to;
    });
    return text + state.sliceDoc(last);
};

/**
 * Converts `position` in the document of `state` to an offset in the text.
 */
export const toOffset = (state, position) => {
    let shift = 0;
    state.field(lineBreaksField).between(0, position, (from, to, lineBreak) => {
        if (to <= position) {
            shift += lineBreak.text.length - 1;
        }
    });
    return position + shift;
};

/**
 * Converts `offset` in the text to a position in the document of `state`.
 * An offset within a line break becomes the position before it, and one after the text becomes the end of the document.
 */
export const toPosition = (state, offset) => {
    const breaks = state.field(lineBreaksField).iter();
    let shift = 0;
    for (; breaks.value !== null && breaks.from + shift + breaks.value.text.length <= offset; breaks.next()) {
        shift += breaks.value.text.length - 1;
    }
    const position = offset - shift;
    return Math.min(breaks.value !== null ? Math.min(position, breaks.from) : position, state.doc.length);
};
