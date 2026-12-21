package asmsim.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import asmsim.Examples;
import asmsim.ui.SyntaxHighlighter.Span;
import java.util.List;
import org.junit.jupiter.api.Test;

class SyntaxHighlighterTest {

    /** Renders spans as "style:text" so that expectations stay readable. */
    private static List<String> styled(String text) {
        return SyntaxHighlighter.highlight(text).stream()
                .map(span -> span.style() + ":" + text.substring(span.start(), span.end()))
                .toList();
    }

    @Test
    void sectionsDeclarationsAndComments() {
        assertEquals(List.of("comment:! header", "section:#DATA", "variable:RES", "number:-4", "comment:! result"),
                styled("! header\n#DATA\nRES -4 ! result"));
    }

    @Test
    void instructionsWithEachKindOfOperand() {
        assertEquals(List.of("mnemonic:lda", "register:t0", "variable:A+2"), styled("  lda t0 A+2"));
        assertEquals(List.of("mnemonic:STR", "variable:RES", "number:17"), styled("STR RES 17"));
        assertEquals(List.of("mnemonic:BEQ", "register:T3", "number:0", "label:END"), styled("BEQ T3 0 END"));
        assertEquals(List.of("mnemonic:JMP", "label:loop"), styled("JMP\tloop"));
        assertEquals(List.of("mnemonic:HLT"), styled("HLT"));
    }

    @Test
    void aLoneWordIsALabel() {
        assertEquals(List.of("label:loop:", "label:END"), styled("loop:\nEND"));
    }

    @Test
    void incompleteOrWrongSourceIsStillHighlighted() {
        assertEquals(List.of(), styled(""));
        assertEquals(List.of("mnemonic:LDA"), styled("LDA"));
        assertEquals(List.of("mnemonic:HLT", "register:T0", "number:1"), styled("HLT T0 1"));
        assertEquals(List.of("variable:FOO", "number:1", "variable:x"), styled("FOO 1 x"));
    }

    @Test
    void spansAreOrderedAndNeverOverlapOnEveryExample() {
        for (String name : Examples.names()) {
            String text = Examples.source(name);
            int position = 0;
            for (Span span : SyntaxHighlighter.highlight(text)) {
                assertTrue(span.start() >= position && span.end() > span.start() && span.end() <= text.length(),
                        name + ": " + span);
                position = span.end();
            }
        }
    }
}
