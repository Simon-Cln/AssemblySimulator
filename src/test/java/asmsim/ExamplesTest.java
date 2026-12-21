package asmsim;

import static asmsim.core.Register.T0;
import static asmsim.core.Register.T1;
import static asmsim.core.Register.T2;
import static asmsim.core.Register.T3;
import static org.junit.jupiter.api.Assertions.assertEquals;

import asmsim.core.Assembler;
import asmsim.core.AssemblyException;
import asmsim.core.Machine;
import asmsim.core.Variable;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Runs every bundled example and checks the result worked out by hand from the SPEC. */
class ExamplesTest {

    private static Machine run(String name) {
        Machine machine;
        try {
            machine = new Machine(Assembler.assemble(Examples.source(name)));
        } catch (AssemblyException e) {
            throw new AssertionError(name + " does not assemble:\n" + e.getMessage());
        }
        machine.run(100_000);
        assertEquals(Machine.Status.HALTED, machine.status(), () -> name + ": " + machine.error());
        return machine;
    }

    private static int variable(Machine machine, String name) {
        Variable variable = machine.program().variables().stream()
                .filter(v -> v.name().equals(name)).findFirst().orElseThrow();
        return machine.memory(variable.address());
    }

    @Test
    void everyListedExampleExistsAndHalts() {
        assertEquals(14, Examples.names().size());
        Examples.names().forEach(ExamplesTest::run);
    }

    @Test
    void e01_jumpAndStack() {
        Machine machine = run("01-jump-and-stack");
        assertEquals(-20, variable(machine, "RES"));
        assertEquals(14, machine.register(T1));
        assertEquals(List.of(-10, 15, 14), machine.stack());
    }

    @Test
    void e02_branchEqual() {
        Machine machine = run("02-branch-equal");
        assertEquals(-29, variable(machine, "B"));
        assertEquals(0, machine.register(T0));
    }

    @Test
    void e03_functionAndStack() {
        Machine machine = run("03-function-and-stack");
        assertEquals(18, machine.register(T0));
        assertEquals(4, machine.register(T1));
        assertEquals(List.of(), machine.stack());
    }

    @Test
    void e04_whileLoop() {
        Machine machine = run("04-while-loop");
        assertEquals(82, machine.register(T0));
        assertEquals(0, machine.register(T3));
    }

    @Test
    void e05_branchSmaller() {
        assertEquals(1, variable(run("05-branch-smaller"), "RES"));
    }

    @Test
    void e06_memoryOffsets() {
        Machine machine = run("06-memory-offsets");
        assertEquals(9, machine.register(T0));
        assertEquals(0, machine.register(T1));
        assertEquals(6, machine.register(T2));
        assertEquals(12, variable(machine, "DAR"));
        assertEquals(9, variable(machine, "RES"));
    }

    @Test
    void e07_and() {
        assertEquals(1, variable(run("07-and"), "RES"));
    }

    @Test
    void e08_mul() {
        Machine machine = run("08-mul");
        assertEquals(21, variable(machine, "RES"));
        assertEquals(3, machine.register(T1));
        assertEquals(List.of(21), machine.stack());
    }

    @Test
    void e09_div() {
        assertEquals(5, variable(run("09-div"), "RES"));
    }

    @Test
    void e10_modEven() {
        Machine machine = run("10-mod-even");
        assertEquals(0, variable(machine, "RES"));
        assertEquals(0, machine.register(T0));
    }

    @Test
    void e11_factorial() {
        assertEquals(120, variable(run("11-factorial"), "res"));
    }

    @Test
    void e12_fibonacci() {
        assertEquals(34, variable(run("12-fibonacci"), "res"));
    }

    @Test
    void e13_compare() {
        Machine machine = run("13-compare");
        assertEquals(6, variable(machine, "RES"));
        assertEquals(-2, machine.register(T1));
    }

    @Test
    void e14_sumLoop() {
        Machine machine = run("14-sum-loop");
        assertEquals(50, variable(machine, "S"));
        assertEquals(5, machine.register(T2));
    }
}
