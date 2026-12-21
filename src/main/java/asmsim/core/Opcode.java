package asmsim.core;

import static asmsim.core.OperandKind.DST;
import static asmsim.core.OperandKind.LABEL;
import static asmsim.core.OperandKind.MEM;
import static asmsim.core.OperandKind.VAL;

import java.util.List;
import java.util.Optional;

/** The instruction set and the operands each instruction takes (SPEC section 4). */
public enum Opcode {
    LDA(DST, VAL),
    STR(MEM, VAL),
    PUSH(VAL),
    POP(DST),
    AND(DST, VAL),
    OR(DST, VAL),
    NOT(DST),
    ADD(DST, VAL),
    SUB(DST, VAL),
    MUL(DST, VAL),
    DIV(DST, VAL),
    MOD(DST, VAL),
    INC(DST),
    DEC(DST),
    SRL(DST, VAL),
    SRR(DST, VAL),
    BEQ(VAL, VAL, LABEL),
    BNE(VAL, VAL, LABEL),
    BBG(VAL, VAL, LABEL),
    BSM(VAL, VAL, LABEL),
    JMP(LABEL),
    HLT;

    private final List<OperandKind> signature;

    Opcode(OperandKind... signature) {
        this.signature = List.of(signature);
    }

    public List<OperandKind> signature() {
        return signature;
    }

    /** Parses a mnemonic, ignoring case. */
    public static Optional<Opcode> parse(String token) {
        for (Opcode opcode : values()) {
            if (opcode.name().equalsIgnoreCase(token)) {
                return Optional.of(opcode);
            }
        }
        return Optional.empty();
    }
}
