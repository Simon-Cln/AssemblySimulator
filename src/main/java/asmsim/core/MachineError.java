package asmsim.core;

/**
 * A runtime error (SPEC section 5).
 *
 * @param rule the SPEC rule, for instance {@code E-R1}
 * @param line 1-based source line of the faulty instruction, or 0 when there is none
 */
public record MachineError(String rule, String message, int pc, int line) {
    @Override
    public String toString() {
        return (line > 0 ? "line " + line + ": " : "") + message + " [" + rule + "]";
    }
}
