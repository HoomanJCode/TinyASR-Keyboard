package io.github.hoomanjcode.tinyasrkeyboard;

import android.icu.text.BreakIterator;
import android.os.SystemClock;

import java.util.regex.Pattern;

/** Verifies literal edits against a small region in one editor. Only the completed word is saved. */
final class ManualCorrection {
    private static final int MAX_WORD = 24;
    private static final int ANCHOR = 8;
    private static final Pattern LETTERS = Pattern.compile("[\\p{L}\\p{M}\\u200c]+");
    private Pending pending;

    private static final class Pending {
        final LanguageEditor owner;
        final String layout, original, left, right;
        final int start;
        final long opened = SystemClock.elapsedRealtime();
        String word;
        int caret;
        boolean typed;

        Pending(LanguageEditor editor, String layout, int start, int end) {
            owner = editor;
            this.layout = layout;
            this.start = start;
            left = editor.before.substring(Math.max(0, editor.before.length() - (editor.start - start) - ANCHOR),
                    editor.before.length() - (editor.start - start));
            right = editor.after.substring(end - editor.end, Math.min(editor.after.length(), end - editor.end + ANCHOR));
            original = word = region(editor, start, end);
            caret = editor.start;
        }

        boolean matches(LanguageEditor editor, String layout, String expected, String trailing) {
            if (editor == null || !owner.ownedBy(editor) || !this.layout.equals(layout)
                    || SystemClock.elapsedRealtime() - opened >= 30_000) return false;
            int from = start - left.length();
            int to = start + expected.length() + trailing.length() + right.length();
            if (left.length() < ANCHOR && from != 0) return false;
            if (right.length() < ANCHOR && to != (long) editor.end + editor.after.length()) return false;
            return (left + expected + trailing + right).equals(region(editor, from, to));
        }
    }

    boolean active() { return pending != null; }

    void reset() { pending = null; }

    private static String region(LanguageEditor editor, int from, int to) {
        int offset = editor.start - editor.before.length();
        String window = editor.before + editor.selected + editor.after;
        if (from < offset || to < from || to - offset > window.length()) return null;
        return window.substring(from - offset, to - offset);
    }

    private static boolean wordCharacter(int cp) {
        int type = Character.getType(cp);
        return Character.isLetterOrDigit(cp) || type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK || cp == 0x200c;
    }

    private static boolean space(int cp) {
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp);
    }

    private static Pending open(LanguageEditor editor, String layout, boolean replacing) {
        int i = editor.before.length(), j = 0;
        while (i > 0 && wordCharacter(editor.before.codePointBefore(i)))
            i -= Character.charCount(editor.before.codePointBefore(i));
        while (j < editor.after.length() && wordCharacter(editor.after.codePointAt(j)))
            j += Character.charCount(editor.after.codePointAt(j));
        if (i == 0 ? editor.start != editor.before.length() : !space(editor.before.codePointBefore(i)))
            return null;
        if (j == editor.after.length() && j >= MAX_WORD) return null;
        if (j < editor.after.length() && !space(editor.after.codePointAt(j))) {
            int punctuation = editor.after.codePointAt(j);
            int next = j + Character.charCount(punctuation);
            if (".,،!?؟؛;。".indexOf(punctuation) < 0
                    || next < editor.after.length() && !space(editor.after.codePointAt(next))) return null;
        }
        if (!replacing && (j == 0 || i == editor.before.length())) return null;
        int start = editor.start - editor.before.length() + i;
        int end = editor.end + j;
        String word = region(editor, start, end);
        if (word == null || word.length() > MAX_WORD || word.length() < 2
                || !Character.isLetter(word.codePointAt(0)) || !LETTERS.matcher(word).matches()
                || RecentClip.privateValue(word)) return null;
        return new Pending(editor, layout, start, end);
    }

    boolean editing(LanguageEditor editor, String layout) {
        if (pending != null && !pending.matches(editor, layout, pending.word, "")) reset();
        return pending != null;
    }

    /** Call only after a successful literal key write and with the exact UTF-16 deletion range. */
    boolean edited(LanguageEditor before, LanguageEditor after, String layout, int deleted, String letters) {
        if (before == null || after == null || !letters.isEmpty() && !LETTERS.matcher(letters).matches()) {
            reset();
            return false;
        }
        editing(before, layout);
        if (pending == null)
            pending = open(before, layout, deleted > 0 || before.start != before.end);
        if (pending == null) return false;
        Pending edit = pending;
        int from = before.start - deleted - edit.start;
        int to = before.end - edit.start;
        if (from < 0 || to < from || to > edit.word.length()) {
            reset();
            return false;
        }
        BreakIterator graphemes = BreakIterator.getCharacterInstance();
        graphemes.setText(edit.word);
        if (!graphemes.isBoundary(from) || !graphemes.isBoundary(to)) {
            reset();
            return false;
        }
        String revised = edit.word.substring(0, from) + letters + edit.word.substring(to);
        int caret = edit.start + from + letters.length();
        if (revised.length() > MAX_WORD || after.start != caret || after.end != caret
                || !edit.matches(after, layout, revised, "")) {
            reset();
            return false;
        }
        edit.word = revised;
        edit.typed |= !letters.isEmpty();
        edit.caret = caret;
        return true;
    }

    void boundary(LanguageEditor before, LanguageEditor after, String layout, String delimiter, PersonalWords words) {
        if (!editing(before, layout)) return;
        Pending edit = pending;
        if (before.start == before.end && before.start == edit.start + edit.word.length()
                && after != null && after.start == before.start + delimiter.length() && after.start == after.end
                && edit.matches(after, layout, edit.word, delimiter)) remember(edit, words);
        reset();
    }

    void selection(LanguageEditor editor, String layout, PersonalWords words) {
        if (!editing(editor, layout)) return;
        Pending edit = pending;
        if (editor.start == edit.caret && editor.end == edit.caret) return;
        int end = edit.start + edit.word.length();
        if (editor.start == editor.end && (editor.start < edit.start || editor.start > end)) {
            remember(edit, words);
            reset();
        } else if (editor.start < edit.start || editor.end > end) reset();
    }

    private static void remember(Pending edit, PersonalWords words) {
        if (edit.typed) words.rememberCorrection(edit.layout, edit.original, edit.word);
    }
}
