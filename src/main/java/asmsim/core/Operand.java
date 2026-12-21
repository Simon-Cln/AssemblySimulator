package asmsim.core;

/** A resolved operand: names have already been turned into addresses and indexes. */
public sealed interface Operand {

    record Reg(Register register) implements Operand {}

    /** The memory word at {@code address}, written {@code name} or {@code name+offset}. */
    record Mem(String name, int offset, int address) implements Operand {}

    record Const(int value) implements Operand {}

    /** A label and the instruction index it is bound to. */
    record Label(String name, int target) implements Operand {}
}
