package asmsim.core;

import java.util.List;
import java.util.stream.Collectors;

/** Thrown when a source has one or more assembly errors (SPEC section 5). */
public class AssemblyException extends Exception {
    private final List<Diagnostic> diagnostics;

    public AssemblyException(List<Diagnostic> diagnostics) {
        super(diagnostics.stream().map(Diagnostic::toString).collect(Collectors.joining("\n")));
        this.diagnostics = List.copyOf(diagnostics);
    }

    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }
}
