package asmsim.core;

import java.util.Optional;

/** The four general-purpose registers (SPEC M-1). */
public enum Register {
    T0, T1, T2, T3;

    /** Parses a register name, ignoring case. */
    public static Optional<Register> parse(String token) {
        for (Register register : values()) {
            if (register.name().equalsIgnoreCase(token)) {
                return Optional.of(register);
            }
        }
        return Optional.empty();
    }
}
