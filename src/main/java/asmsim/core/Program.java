package asmsim.core;

import java.util.List;
import java.util.Map;

/**
 * An assembled program, ready to be loaded in a {@link Machine}.
 *
 * @param labels label name to instruction index
 */
public record Program(List<Variable> variables, List<Instruction> instructions, Map<String, Integer> labels) {
    public Program {
        variables = List.copyOf(variables);
        instructions = List.copyOf(instructions);
        labels = Map.copyOf(labels);
    }
}
