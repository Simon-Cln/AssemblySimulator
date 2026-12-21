package asmsim;

import asmsim.core.Assembler;
import asmsim.core.AssemblyException;
import asmsim.core.Instruction;
import asmsim.core.Machine;
import asmsim.core.Program;
import asmsim.core.Register;
import asmsim.core.Variable;
import asmsim.ui.SimulatorApp;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Entry point: the graphical simulator without arguments, a command-line run with a file. */
public final class Main {

    private static final long DEFAULT_MAX_STEPS = 1_000_000;

    private static final String USAGE = """
            Usage:
              asmsim                               open the graphical simulator
              asmsim FILE [--trace] [--max-steps N]  run FILE and print the final state

            Exit status: 0 halted, 1 assembly error, 2 runtime error or step limit reached.""";

    private Main() {}

    public static void main(String[] args) {
        if (args.length == 0) {
            SimulatorApp.launchApp(args);
            return;
        }
        System.exit(runCli(args, System.out, System.err));
    }

    static int runCli(String[] args, PrintStream out, PrintStream err) {
        Path file = null;
        boolean trace = false;
        long maxSteps = DEFAULT_MAX_STEPS;
        try {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--trace" -> trace = true;
                    case "--max-steps" -> maxSteps = Long.parseLong(args[++i]);
                    case "-h", "--help" -> {
                        out.println(USAGE);
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("-") || file != null) {
                            throw new IllegalArgumentException();
                        }
                        file = Path.of(args[i]);
                    }
                }
            }
            if (file == null || maxSteps < 0) {
                throw new IllegalArgumentException();
            }
        } catch (RuntimeException e) {
            err.println(USAGE);
            return 64;
        }

        String source;
        try {
            source = Files.readString(file);
        } catch (IOException e) {
            err.println("cannot read " + file + ": " + e.getMessage());
            return 66;
        }

        Program program;
        try {
            program = Assembler.assemble(source);
        } catch (AssemblyException e) {
            for (var diagnostic : e.diagnostics()) {
                err.println(file + ": " + diagnostic);
            }
            return 1;
        }

        Machine machine = new Machine(program);
        while (machine.status() == Machine.Status.RUNNING && machine.steps() < maxSteps) {
            int pc = machine.pc();
            machine.step();
            if (trace && pc < program.instructions().size() && machine.error().isEmpty()) {
                Instruction instruction = program.instructions().get(pc);
                out.printf("%6d  pc=%-4d %-24s %s%n", machine.steps(), pc, instruction.text(), registers(machine));
            }
        }

        printState(machine, out);
        switch (machine.status()) {
            case HALTED -> {
                out.println("Halted after " + machine.steps() + " instructions.");
                return 0;
            }
            case FAILED -> err.println(file + ": " + machine.error().orElseThrow());
            case RUNNING -> err.println(file + ": stopped after " + maxSteps
                    + " instructions without reaching HLT (raise the limit with --max-steps)");
        }
        return 2;
    }

    private static String registers(Machine machine) {
        StringBuilder text = new StringBuilder();
        for (Register register : Register.values()) {
            text.append(register).append('=').append(machine.register(register)).append(' ');
        }
        return text.toString().stripTrailing();
    }

    private static void printState(Machine machine, PrintStream out) {
        out.println("Registers  " + registers(machine));
        Map<Integer, String> names = new HashMap<>();
        for (Variable variable : machine.program().variables()) {
            names.put(variable.address(), variable.name());
        }
        out.println("Memory");
        machine.memoryCells().forEach((address, value) ->
                out.printf("  [%d] %-12s %d%n", address, names.getOrDefault(address, ""), value));
        out.println("Stack (top first)  " + machine.stack().reversed());
    }
}
