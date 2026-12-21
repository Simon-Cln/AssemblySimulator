package asmsim.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Turns source text into a {@link Program} (SPEC sections 2, 3 and 5). */
public final class Assembler {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern INTEGER = Pattern.compile("[+-]?[0-9]+");
    private static final Pattern OFFSET = Pattern.compile("[0-9]+");

    private enum Section { NONE, DATA, CODE }

    /** A code line kept for the second pass, once every label is known. */
    private record PendingInstruction(Opcode opcode, List<String> operands, int line, String text) {}

    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<String, Variable> variables = new LinkedHashMap<>();
    private final Map<String, Integer> labels = new LinkedHashMap<>();
    private final List<PendingInstruction> pending = new ArrayList<>();

    private Assembler() {}

    /**
     * Assembles a source.
     *
     * @throws AssemblyException with every error found, if there is at least one
     */
    public static Program assemble(String source) throws AssemblyException {
        return new Assembler().run(source);
    }

    private Program run(String source) throws AssemblyException {
        readLines(source);
        List<Instruction> instructions = new ArrayList<>();
        for (PendingInstruction instruction : pending) {
            resolve(instruction, instructions);
        }
        if (!diagnostics.isEmpty()) {
            throw new AssemblyException(diagnostics);
        }
        return new Program(new ArrayList<>(variables.values()), instructions, labels);
    }

    // First pass: sections, variables, labels, and the shape of each instruction.

    private void readLines(String source) {
        Section section = Section.NONE;
        boolean dataSeen = false;
        boolean codeSeen = false;
        boolean contentBeforeSectionReported = false;

        String[] lines = source.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            int line = i + 1;
            String text = stripComment(lines[i]).strip();
            if (text.isEmpty()) {
                continue;
            }
            List<String> tokens = List.of(text.split("[ \\t]+"));
            String first = tokens.get(0);

            if (first.startsWith("#")) {
                boolean isData = text.equalsIgnoreCase("#DATA");
                boolean isCode = text.equalsIgnoreCase("#CODE");
                if (!isData && !isCode) {
                    error(line, "E-A3", "unknown section marker '" + text + "', expected #DATA or #CODE");
                } else if (isData ? dataSeen : codeSeen) {
                    error(line, "E-A1", "section " + text.toUpperCase() + " appears more than once");
                } else {
                    section = isData ? Section.DATA : Section.CODE;
                    dataSeen |= isData;
                    codeSeen |= isCode;
                }
                continue;
            }

            switch (section) {
                case NONE -> {
                    if (!contentBeforeSectionReported) {
                        error(line, "E-A1", "content before the first #DATA or #CODE marker");
                        contentBeforeSectionReported = true;
                    }
                }
                case DATA -> readDeclaration(tokens, line);
                case CODE -> readCodeLine(tokens, line, text);
            }
        }

        if (!codeSeen) {
            error(0, "E-A1", "the program has no #CODE section");
        }
    }

    private static String stripComment(String line) {
        int comment = line.indexOf('!');
        return comment < 0 ? line : line.substring(0, comment);
    }

    private void readDeclaration(List<String> tokens, int line) {
        if (tokens.size() != 2) {
            error(line, "E-A2", "a data declaration is written 'NAME VALUE'");
            return;
        }
        String name = tokens.get(0);
        if (!isValidName(name)) {
            error(line, "E-A2", "'" + name + "' is not a valid variable name");
            return;
        }
        if (variables.containsKey(name)) {
            error(line, "E-A2", "variable '" + name + "' is already declared on line "
                    + variables.get(name).line());
            return;
        }
        Integer value = parseInteger(tokens.get(1), line);
        // The variable is recorded even when its value is wrong, so that later
        // references to it are not reported a second time as undeclared.
        variables.put(name, new Variable(name, variables.size(), value == null ? 0 : value, line));
    }

    private void readCodeLine(List<String> tokens, int line, String text) {
        String first = tokens.get(0);
        var opcode = Opcode.parse(first);
        if (opcode.isPresent()) {
            List<String> operands = tokens.subList(1, tokens.size());
            int expected = opcode.get().signature().size();
            if (operands.size() != expected) {
                error(line, "E-A4", opcode.get() + " takes " + expected
                        + (expected == 1 ? " operand" : " operands") + ", found " + operands.size());
                return;
            }
            pending.add(new PendingInstruction(opcode.get(), operands, line, String.join(" ", tokens)));
            return;
        }

        if (tokens.size() == 1) {
            String name = first.endsWith(":") ? first.substring(0, first.length() - 1) : first;
            if (isValidName(name)) {
                if (labels.containsKey(name)) {
                    error(line, "E-A6", "label '" + name + "' is already defined");
                } else {
                    labels.put(name, pending.size());
                }
                return;
            }
            error(line, "E-A3", "'" + text + "' is neither an instruction nor a valid label");
            return;
        }
        error(line, "E-A3", "unknown instruction '" + first + "'");
    }

    // Second pass: operands.

    private void resolve(PendingInstruction instruction, List<Instruction> instructions) {
        List<OperandKind> signature = instruction.opcode().signature();
        List<Operand> operands = new ArrayList<>();
        boolean valid = true;
        for (int i = 0; i < signature.size(); i++) {
            Operand operand = resolveOperand(instruction.operands().get(i), signature.get(i),
                    instruction.opcode(), instruction.line());
            if (operand == null) {
                valid = false;
            } else {
                operands.add(operand);
            }
        }
        if (valid) {
            instructions.add(new Instruction(instruction.opcode(), operands, instruction.line(), instruction.text()));
        } else {
            // Keep indexes aligned with the labels; the program is rejected anyway.
            instructions.add(null);
        }
    }

    /** Returns the operand, or null after reporting an error. */
    private Operand resolveOperand(String token, OperandKind kind, Opcode opcode, int line) {
        var register = Register.parse(token);
        boolean isInteger = INTEGER.matcher(token).matches();

        switch (kind) {
            case DST -> {
                if (register.isPresent()) {
                    return new Operand.Reg(register.get());
                }
            }
            case MEM -> {
                if (register.isEmpty() && !isInteger) {
                    return resolveMemory(token, line);
                }
            }
            case VAL -> {
                if (register.isPresent()) {
                    return new Operand.Reg(register.get());
                }
                if (isInteger) {
                    Integer value = parseInteger(token, line);
                    return value == null ? null : new Operand.Const(value);
                }
                return resolveMemory(token, line);
            }
            case LABEL -> {
                if (IDENTIFIER.matcher(token).matches()) {
                    Integer target = labels.get(token);
                    if (target == null) {
                        error(line, "E-A6", "label '" + token + "' is not defined");
                        return null;
                    }
                    return new Operand.Label(token, target);
                }
            }
        }
        error(line, "E-A4", opcode + " expects " + kind.description() + " here, found '" + token + "'");
        return null;
    }

    private Operand resolveMemory(String token, int line) {
        int plus = token.indexOf('+');
        String name = plus < 0 ? token : token.substring(0, plus);
        int offset = 0;
        if (plus >= 0) {
            String offsetText = token.substring(plus + 1);
            if (!OFFSET.matcher(offsetText).matches()) {
                error(line, "E-A4", "'" + token + "' is not a valid operand, expected NAME or NAME+n");
                return null;
            }
            Integer parsed = parseInteger(offsetText, line);
            if (parsed == null) {
                return null;
            }
            offset = parsed;
        }
        if (!IDENTIFIER.matcher(name).matches()) {
            error(line, "E-A4", "'" + token + "' is not a valid operand");
            return null;
        }
        Variable variable = variables.get(name);
        if (variable == null) {
            error(line, "E-A6", "variable '" + name + "' is not declared");
            return null;
        }
        long address = (long) variable.address() + offset;
        if (address > Integer.MAX_VALUE) {
            error(line, "E-A5", "the address of '" + token + "' does not fit in 32 bits");
            return null;
        }
        return new Operand.Mem(name, offset, (int) address);
    }

    private Integer parseInteger(String token, int line) {
        if (!INTEGER.matcher(token).matches()) {
            error(line, "E-A5", "'" + token + "' is not an integer");
            return null;
        }
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException e) {
            error(line, "E-A5", "'" + token + "' does not fit in a signed 32-bit integer");
            return null;
        }
    }

    private static boolean isValidName(String name) {
        return IDENTIFIER.matcher(name).matches()
                && Register.parse(name).isEmpty()
                && Opcode.parse(name).isEmpty();
    }

    private void error(int line, String rule, String message) {
        diagnostics.add(new Diagnostic(line, rule, message));
    }
}
