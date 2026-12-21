package asmsim.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;

/** Executes a {@link Program} one instruction at a time (SPEC sections 1, 4 and 5). */
public final class Machine {

    public static final int STACK_LIMIT = 1024;

    public enum Status {
        /** The next call to {@link #step()} executes an instruction. */
        RUNNING,
        /** A {@code HLT} was executed. */
        HALTED,
        /** A runtime error occurred, see {@link #error()}. */
        FAILED
    }

    /** Signals a runtime error from inside an instruction, before any state changed. */
    private static final class Fault extends RuntimeException {
        final String rule;

        Fault(String rule, String message) {
            super(message, null, false, false);
            this.rule = rule;
        }
    }

    private final Program program;
    private final Map<Register, Integer> registers = new EnumMap<>(Register.class);
    private final SortedMap<Integer, Integer> memory = new TreeMap<>();
    private final List<Integer> stack = new ArrayList<>();
    private int pc;
    private long steps;
    private Status status;
    private MachineError error;

    public Machine(Program program) {
        this.program = program;
        reset();
    }

    /** Puts the machine back in its initial state, with the program's data reloaded. */
    public void reset() {
        for (Register register : Register.values()) {
            registers.put(register, 0);
        }
        memory.clear();
        for (Variable variable : program.variables()) {
            memory.put(variable.address(), variable.initialValue());
        }
        stack.clear();
        pc = 0;
        steps = 0;
        status = Status.RUNNING;
        error = null;
    }

    /** Executes one instruction, unless the machine has already stopped. */
    public Status step() {
        if (status != Status.RUNNING) {
            return status;
        }
        if (pc < 0 || pc >= program.instructions().size()) {
            return fail(new Fault("E-R5", "the program counter (" + pc + ") is outside the program:"
                    + " execution went past the last instruction without reaching HLT"), 0);
        }
        Instruction instruction = program.instructions().get(pc);
        try {
            execute(instruction);
            steps++;
        } catch (Fault fault) {
            return fail(fault, instruction.line());
        }
        return status;
    }

    /**
     * Executes instructions until the machine stops or {@code maxSteps} instructions have run.
     *
     * @return the status afterwards; still {@link Status#RUNNING} if the limit was reached
     */
    public Status run(long maxSteps) {
        for (long i = 0; i < maxSteps && status == Status.RUNNING; i++) {
            step();
        }
        return status;
    }

    private Status fail(Fault fault, int line) {
        error = new MachineError(fault.rule, fault.getMessage(), pc, line);
        status = Status.FAILED;
        return status;
    }

    private void execute(Instruction instruction) {
        List<Operand> operands = instruction.operands();
        int next = pc + 1;
        switch (instruction.opcode()) {
            case LDA -> set(operands.get(0), read(operands.get(1)));
            case STR -> memory.put(((Operand.Mem) operands.get(0)).address(), read(operands.get(1)));
            case PUSH -> {
                int value = read(operands.get(0));
                if (stack.size() >= STACK_LIMIT) {
                    throw new Fault("E-R3", "stack overflow: the stack already holds " + STACK_LIMIT + " values");
                }
                stack.add(value);
            }
            case POP -> {
                if (stack.isEmpty()) {
                    throw new Fault("E-R2", "POP on an empty stack");
                }
                set(operands.get(0), stack.remove(stack.size() - 1));
            }
            case AND -> set(operands.get(0), read(operands.get(0)) & read(operands.get(1)));
            case OR -> set(operands.get(0), read(operands.get(0)) | read(operands.get(1)));
            case NOT -> set(operands.get(0), ~read(operands.get(0)));
            case ADD -> set(operands.get(0), read(operands.get(0)) + read(operands.get(1)));
            case SUB -> set(operands.get(0), read(operands.get(0)) - read(operands.get(1)));
            case MUL -> set(operands.get(0), read(operands.get(0)) * read(operands.get(1)));
            case DIV -> set(operands.get(0), read(operands.get(0)) / divisor(operands.get(1), "DIV"));
            case MOD -> set(operands.get(0), read(operands.get(0)) % divisor(operands.get(1), "MOD"));
            case INC -> set(operands.get(0), read(operands.get(0)) + 1);
            case DEC -> set(operands.get(0), read(operands.get(0)) - 1);
            case SRL -> set(operands.get(0), read(operands.get(0)) << shiftCount(operands.get(1)));
            case SRR -> set(operands.get(0), read(operands.get(0)) >> shiftCount(operands.get(1)));
            case BEQ -> next = branch(read(operands.get(0)) == read(operands.get(1)), operands.get(2));
            case BNE -> next = branch(read(operands.get(0)) != read(operands.get(1)), operands.get(2));
            case BBG -> next = branch(read(operands.get(0)) > read(operands.get(1)), operands.get(2));
            case BSM -> next = branch(read(operands.get(0)) < read(operands.get(1)), operands.get(2));
            case JMP -> next = ((Operand.Label) operands.get(0)).target();
            case HLT -> {
                status = Status.HALTED;
                next = pc;
            }
        }
        pc = next;
    }

    private int branch(boolean condition, Operand label) {
        return condition ? ((Operand.Label) label).target() : pc + 1;
    }

    private int divisor(Operand operand, String mnemonic) {
        int value = read(operand);
        if (value == 0) {
            throw new Fault("E-R1", mnemonic + " by zero");
        }
        return value;
    }

    private int shiftCount(Operand operand) {
        int count = read(operand);
        if (count < 0 || count > 31) {
            throw new Fault("E-R4", "shift count " + count + " is outside 0..31");
        }
        return count;
    }

    private int read(Operand operand) {
        return switch (operand) {
            case Operand.Reg reg -> registers.get(reg.register());
            case Operand.Mem mem -> memory.getOrDefault(mem.address(), 0);
            case Operand.Const constant -> constant.value();
            case Operand.Label label -> throw new IllegalStateException("a label has no value: " + label.name());
        };
    }

    private void set(Operand destination, int value) {
        registers.put(((Operand.Reg) destination).register(), value);
    }

    // Read access to the state.

    public Program program() {
        return program;
    }

    public Status status() {
        return status;
    }

    /** The runtime error, present only when the status is {@link Status#FAILED}. */
    public Optional<MachineError> error() {
        return Optional.ofNullable(error);
    }

    public int pc() {
        return pc;
    }

    /** Number of instructions executed since the last reset. */
    public long steps() {
        return steps;
    }

    public int register(Register register) {
        return registers.get(register);
    }

    /** The memory word at {@code address}; words never written read as 0. */
    public int memory(int address) {
        return memory.getOrDefault(address, 0);
    }

    /** Every word that was declared or written, by address. */
    public SortedMap<Integer, Integer> memoryCells() {
        return Collections.unmodifiableSortedMap(new TreeMap<>(memory));
    }

    /** The stack, bottom first. */
    public List<Integer> stack() {
        return List.copyOf(stack);
    }
}
