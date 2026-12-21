package asmsim.core;

import static asmsim.core.Register.T0;
import static asmsim.core.Register.T1;
import static asmsim.core.Register.T2;
import static asmsim.core.Register.T3;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MachineTest {

    private static Machine load(String source) {
        try {
            return new Machine(Assembler.assemble(source));
        } catch (AssemblyException e) {
            throw new AssertionError("unexpected assembly errors:\n" + e.getMessage());
        }
    }

    /** Runs code that must reach HLT. The data section declares A=7, B=-3, C=0 at addresses 0, 1, 2. */
    private static Machine run(String code) {
        Machine machine = load("#DATA\nA 7\nB -3\nC 0\n#CODE\n" + code + "\nHLT");
        machine.run(10_000);
        assertEquals(Machine.Status.HALTED, machine.status(), () -> String.valueOf(machine.error()));
        return machine;
    }

    /** Runs code that must fail with the given rule on the given line of {@code code} (1-based). */
    private static Machine fail(String code, String rule, int codeLine) {
        Machine machine = load("#DATA\nA 7\nB -3\nC 0\n#CODE\n" + code + "\nHLT");
        machine.run(10_000);
        assertEquals(Machine.Status.FAILED, machine.status());
        MachineError error = machine.error().orElseThrow();
        assertEquals(rule, error.rule());
        assertEquals(codeLine + 5, error.line());
        return machine;
    }

    @Test
    void m1_m2_m3_initialState() {
        Machine machine = load("#DATA\nA 7\nB -3\n#CODE\nHLT");
        for (Register register : Register.values()) {
            assertEquals(0, machine.register(register));
        }
        assertEquals(7, machine.memory(0));
        assertEquals(-3, machine.memory(1));
        assertEquals(0, machine.memory(500));
        assertEquals(List.of(), machine.stack());
        assertEquals(0, machine.pc());
        assertEquals(Machine.Status.RUNNING, machine.status());
    }

    @Test
    void lda() {
        Machine machine = run("LDA T0 42\nLDA T1 A\nLDA T2 T1\nLDA T3 A+1");
        assertEquals(42, machine.register(T0));
        assertEquals(7, machine.register(T1));
        assertEquals(7, machine.register(T2));
        assertEquals(-3, machine.register(T3));
    }

    @Test
    void str() {
        Machine machine = run("LDA T0 11\nSTR A T0\nSTR B 12\nSTR C A");
        assertEquals(11, machine.memory(0));
        assertEquals(12, machine.memory(1));
        assertEquals(11, machine.memory(2));
    }

    @Test
    void m2_memoryBeyondTheDeclaredVariablesReadsZeroAndCanBeWritten() {
        Machine machine = run("LDA T0 A+40\nSTR A+40 9\nLDA T1 A+40\nLDA T2 B+39");
        assertEquals(0, machine.register(T0));
        assertEquals(9, machine.register(T1));
        assertEquals(9, machine.register(T2));
        assertEquals(List.of(0, 1, 2, 40), List.copyOf(machine.memoryCells().keySet()));
    }

    @Test
    void pushAndPop() {
        Machine machine = run("LDA T0 5\nPUSH T0\nPUSH A\nPUSH -1\nPOP T1\nPOP T2");
        assertEquals(-1, machine.register(T1));
        assertEquals(7, machine.register(T2));
        assertEquals(List.of(5), machine.stack());
    }

    @Test
    void andOrNot() {
        Machine machine = run("LDA T0 12\nAND T0 10\nLDA T1 12\nOR T1 10\nLDA T2 0\nNOT T2\nLDA T3 5\nNOT T3");
        assertEquals(8, machine.register(T0));
        assertEquals(14, machine.register(T1));
        assertEquals(-1, machine.register(T2));
        assertEquals(-6, machine.register(T3));
    }

    @Test
    void addSubMul() {
        Machine machine = run("LDA T0 10\nADD T0 A\nLDA T1 10\nSUB T1 A\nLDA T2 10\nMUL T2 B\nLDA T3 2\nSUB T3 T0");
        assertEquals(17, machine.register(T0));
        assertEquals(3, machine.register(T1));
        assertEquals(-30, machine.register(T2));
        assertEquals(-15, machine.register(T3));
    }

    @Test
    void anInstructionCanUseTheSameRegisterTwice() {
        Machine machine = run("LDA T0 6\nADD T0 T0\nLDA T1 6\nSUB T1 T1\nLDA T2 6\nMUL T2 T2");
        assertEquals(12, machine.register(T0));
        assertEquals(0, machine.register(T1));
        assertEquals(36, machine.register(T2));
    }

    @Test
    void divTruncatesTowardZero() {
        Machine machine = run("LDA T0 15\nDIV T0 4\nLDA T1 -15\nDIV T1 4\nLDA T2 15\nDIV T2 -4\nLDA T3 3\nDIV T3 A");
        assertEquals(3, machine.register(T0));
        assertEquals(-3, machine.register(T1));
        assertEquals(-3, machine.register(T2));
        assertEquals(0, machine.register(T3));
    }

    @Test
    void modTakesTheSignOfTheDestination() {
        Machine machine = run("LDA T0 15\nMOD T0 4\nLDA T1 -15\nMOD T1 4\nLDA T2 15\nMOD T2 -4");
        assertEquals(3, machine.register(T0));
        assertEquals(-3, machine.register(T1));
        assertEquals(3, machine.register(T2));
    }

    @Test
    void incDec() {
        Machine machine = run("INC T0\nINC T0\nDEC T1");
        assertEquals(2, machine.register(T0));
        assertEquals(-1, machine.register(T1));
    }

    @Test
    void shifts() {
        Machine machine = run("LDA T0 3\nSRL T0 4\nLDA T1 48\nSRR T1 4\nLDA T2 -16\nSRR T2 2\nLDA T3 1\nSRL T3 31");
        assertEquals(48, machine.register(T0));
        assertEquals(3, machine.register(T1));
        assertEquals(-4, machine.register(T2));
        assertEquals(Integer.MIN_VALUE, machine.register(T3));
    }

    @Test
    void m5_arithmeticWrapsOn32Bits() {
        Machine machine = run("LDA T0 2147483647\nINC T0\nLDA T1 -2147483648\nDEC T1\n"
                + "LDA T2 65536\nMUL T2 65536\nLDA T3 -2147483648\nDIV T3 -1");
        assertEquals(Integer.MIN_VALUE, machine.register(T0));
        assertEquals(Integer.MAX_VALUE, machine.register(T1));
        assertEquals(0, machine.register(T2));
        assertEquals(Integer.MIN_VALUE, machine.register(T3));
    }

    /** T0 counts which of the branches were taken, one bit each. */
    private static int branches(String mnemonic, String left, String right) {
        Machine machine = run(mnemonic + " " + left + " " + right + " yes\nJMP end\nyes:\nLDA T0 1\nend:");
        return machine.register(T0);
    }

    @Test
    void beq() {
        assertEquals(1, branches("BEQ", "A", "7"));
        assertEquals(0, branches("BEQ", "A", "B"));
    }

    @Test
    void bne() {
        assertEquals(0, branches("BNE", "A", "7"));
        assertEquals(1, branches("BNE", "A", "B"));
    }

    @Test
    void bbg() {
        assertEquals(1, branches("BBG", "A", "B"));
        assertEquals(0, branches("BBG", "B", "A"));
        assertEquals(0, branches("BBG", "A", "A"));
    }

    @Test
    void bsm() {
        assertEquals(1, branches("BSM", "B", "A"));
        assertEquals(0, branches("BSM", "A", "B"));
        assertEquals(0, branches("BSM", "A", "A"));
    }

    @Test
    void branchOperandsCanBeAnyMixOfKinds() {
        // Version 1 read T3 when a constant was compared with a variable.
        assertEquals(1, branches("BEQ", "7", "A"));
        assertEquals(1, branches("BSM", "-5", "B"));
        assertEquals(1, branches("BEQ", "T3", "C"));
        assertEquals(1, branches("BBG", "A+1", "-4"));
    }

    @Test
    void jmpForwardAndBackward() {
        Machine machine = run("JMP start\nback:\nLDA T1 2\nJMP end\nstart:\nLDA T0 1\nJMP back\nend:");
        assertEquals(1, machine.register(T0));
        assertEquals(2, machine.register(T1));
    }

    @Test
    void m4_labelsTakeNoIndexAndPcStartsAtZero() {
        Machine machine = load("#CODE\na:\nb:\nINC T0\nc:\nHLT");
        assertEquals(0, machine.pc());
        machine.step();
        assertEquals(1, machine.pc());
        assertEquals(1, machine.steps());
    }

    @Test
    void m6_hltStopsAndPcStaysOnIt() {
        Machine machine = load("#CODE\nINC T0\nHLT\nINC T0");
        machine.run(100);
        assertEquals(Machine.Status.HALTED, machine.status());
        assertEquals(1, machine.pc());
        assertEquals(2, machine.steps());
        assertEquals(Machine.Status.HALTED, machine.step());
        assertEquals(1, machine.register(T0));
        assertEquals(2, machine.steps());
    }

    @Test
    void er1_divisionByZeroLeavesTheStateUntouched() {
        Machine machine = fail("LDA T0 9\nDIV T0 C", "E-R1", 2);
        assertEquals(9, machine.register(T0));
        assertEquals(1, machine.pc());
        assertEquals(1, machine.steps());
        fail("LDA T0 9\nMOD T0 T1", "E-R1", 2);
    }

    @Test
    void er2_popOnEmptyStack() {
        Machine machine = fail("LDA T0 9\nPUSH 1\nPOP T1\nPOP T0", "E-R2", 4);
        assertEquals(9, machine.register(T0));
    }

    @Test
    void er3_stackOverflow() {
        Machine machine = fail("loop:\nPUSH 1\nJMP loop", "E-R3", 2);
        assertEquals(Machine.STACK_LIMIT, machine.stack().size());
    }

    @Test
    void er4_shiftCountOutOfRange() {
        Machine machine = fail("LDA T0 1\nSRL T0 32", "E-R4", 2);
        assertEquals(1, machine.register(T0));
        fail("LDA T0 1\nSRR T0 B", "E-R4", 2);
    }

    @Test
    void er5_runningPastTheEnd() {
        Machine machine = load("#CODE\nINC T0");
        machine.run(100);
        assertEquals(Machine.Status.FAILED, machine.status());
        assertEquals("E-R5", machine.error().orElseThrow().rule());
        assertEquals(1, machine.register(T0));

        Machine empty = load("#CODE");
        assertEquals(Machine.Status.FAILED, empty.step());

        Machine jumpToEnd = load("#CODE\nJMP end\nHLT\nend:");
        jumpToEnd.run(100);
        assertEquals("E-R5", jumpToEnd.error().orElseThrow().rule());
    }

    @Test
    void m6_aFailedMachineDoesNotExecuteFurther() {
        Machine machine = fail("POP T0\nINC T1", "E-R2", 1);
        machine.run(100);
        assertEquals(0, machine.register(T1));
        assertEquals(0, machine.steps());
    }

    @Test
    void runStopsAtTheStepLimitAndCanBeResumed() {
        Machine machine = load("#CODE\nloop:\nINC T0\nBSM T0 10 loop\nHLT");
        assertEquals(Machine.Status.RUNNING, machine.run(6));
        assertEquals(6, machine.steps());
        assertEquals(3, machine.register(T0));
        assertEquals(Machine.Status.HALTED, machine.run(1_000));
        assertEquals(10, machine.register(T0));
    }

    @Test
    void resetRestoresTheInitialState() {
        Machine machine = run("LDA T0 5\nSTR A 99\nSTR A+10 1\nPUSH 3");
        machine.reset();
        assertEquals(Machine.Status.RUNNING, machine.status());
        assertEquals(0, machine.register(T0));
        assertEquals(7, machine.memory(0));
        assertEquals(List.of(0, 1, 2), List.copyOf(machine.memoryCells().keySet()));
        assertTrue(machine.stack().isEmpty());
        assertEquals(0, machine.pc());
        assertEquals(0, machine.steps());
        assertTrue(machine.error().isEmpty());
    }
}
