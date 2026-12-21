package asmsim.core;

/** What an instruction accepts at a given operand position (SPEC section 3). */
public enum OperandKind {
    /** A register that receives the result. */
    DST("a register"),
    /** A memory word: {@code NAME} or {@code NAME+n}. */
    MEM("a variable"),
    /** Anything readable: register, memory word or constant. */
    VAL("a register, a variable or a constant"),
    /** A label defined in the code section. */
    LABEL("a label");

    private final String description;

    OperandKind(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
