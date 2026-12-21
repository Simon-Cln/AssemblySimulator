package asmsim.core;

import java.util.List;

/**
 * One assembled instruction.
 *
 * @param line 1-based line in the source
 * @param text the instruction as written, comment removed
 */
public record Instruction(Opcode opcode, List<Operand> operands, int line, String text) {
    public Instruction {
        operands = List.copyOf(operands);
    }
}
