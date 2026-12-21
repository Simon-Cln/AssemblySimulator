package asmsim.ui;

import asmsim.core.Opcode;
import asmsim.core.OperandKind;
import asmsim.core.Register;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Finds the parts of a source that the editor colours. It never rejects a source. */
final class SyntaxHighlighter {

    /** A coloured range of the text, end exclusive. */
    record Span(int start, int end, String style) {}

    private static final Pattern INTEGER = Pattern.compile("[+-]?[0-9]+");

    private SyntaxHighlighter() {}

    /** Returns the coloured ranges of {@code text}, in order and without overlap. */
    static List<Span> highlight(String text) {
        List<Span> spans = new ArrayList<>();
        int lineStart = 0;
        while (lineStart <= text.length()) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) {
                lineEnd = text.length();
            }
            highlightLine(text, lineStart, lineEnd, spans);
            lineStart = lineEnd + 1;
        }
        return spans;
    }

    private static void highlightLine(String text, int lineStart, int lineEnd, List<Span> spans) {
        int comment = text.indexOf('!', lineStart);
        int codeEnd = comment >= 0 && comment < lineEnd ? comment : lineEnd;

        List<Span> tokens = new ArrayList<>();
        int i = lineStart;
        while (i < codeEnd) {
            if (Character.isWhitespace(text.charAt(i))) {
                i++;
                continue;
            }
            int start = i;
            while (i < codeEnd && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            tokens.add(new Span(start, i, null));
        }

        if (!tokens.isEmpty()) {
            String first = text.substring(tokens.get(0).start(), tokens.get(0).end());
            Optional<Opcode> opcode = Opcode.parse(first);
            if (first.startsWith("#")) {
                spans.add(styled(tokens.get(0), "section"));
            } else if (opcode.isPresent()) {
                spans.add(styled(tokens.get(0), "mnemonic"));
                List<OperandKind> signature = opcode.get().signature();
                for (int t = 1; t < tokens.size(); t++) {
                    boolean isLabel = t - 1 < signature.size() && signature.get(t - 1) == OperandKind.LABEL;
                    addOperand(text, tokens.get(t), isLabel, spans);
                }
            } else if (tokens.size() == 1) {
                spans.add(styled(tokens.get(0), "label"));
            } else {
                // A data declaration: NAME VALUE.
                spans.add(styled(tokens.get(0), "variable"));
                for (int t = 1; t < tokens.size(); t++) {
                    addOperand(text, tokens.get(t), false, spans);
                }
            }
        }
        if (codeEnd < lineEnd) {
            spans.add(new Span(codeEnd, lineEnd, "comment"));
        }
    }

    private static void addOperand(String text, Span token, boolean isLabel, List<Span> spans) {
        String word = text.substring(token.start(), token.end());
        if (isLabel) {
            spans.add(styled(token, "label"));
        } else if (Register.parse(word).isPresent()) {
            spans.add(styled(token, "register"));
        } else if (INTEGER.matcher(word).matches()) {
            spans.add(styled(token, "number"));
        } else {
            spans.add(styled(token, "variable"));
        }
    }

    private static Span styled(Span token, String style) {
        return new Span(token.start(), token.end(), style);
    }

    /** Style classes of a span, in the shape the editor expects. */
    static Collection<String> classes(Span span) {
        return List.of(span.style());
    }
}
