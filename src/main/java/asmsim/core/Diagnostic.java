package asmsim.core;

/**
 * An assembly error.
 *
 * @param line 1-based source line, or 0 when the error concerns the whole program
 * @param rule the SPEC rule that was broken, for instance {@code E-A4}
 */
public record Diagnostic(int line, String rule, String message) {
    @Override
    public String toString() {
        return (line > 0 ? "line " + line + ": " : "") + message + " [" + rule + "]";
    }
}
