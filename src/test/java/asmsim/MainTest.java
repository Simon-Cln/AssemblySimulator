package asmsim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    @TempDir
    Path directory;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int cli(String source, String... options) throws IOException {
        Path file = directory.resolve("program.asm");
        Files.writeString(file, source);
        String[] args = new String[options.length + 1];
        args[0] = file.toString();
        System.arraycopy(options, 0, args, 1, options.length);
        return Main.runCli(args, new PrintStream(out), new PrintStream(err));
    }

    @Test
    void aHaltedProgramPrintsItsStateAndExitsWithZero() throws IOException {
        assertEquals(0, cli("#DATA\nRES 0\n#CODE\nLDA T0 6\nMUL T0 7\nSTR RES T0\nPUSH 1\nPUSH 2\nHLT"));
        String text = out.toString();
        assertTrue(text.contains("T0=42"), text);
        assertTrue(text.contains("RES"), text);
        assertTrue(text.contains("[2, 1]"), text);
        assertTrue(text.contains("Halted after 6 instructions."), text);
        assertEquals("", err.toString());
    }

    @Test
    void traceListsEveryExecutedInstruction() throws IOException {
        assertEquals(0, cli("#CODE\nINC T0\nINC T0\nHLT", "--trace"));
        assertEquals(2, out.toString().lines().filter(line -> line.contains("INC T0")).count());
    }

    @Test
    void assemblyErrorsExitWithOne() throws IOException {
        assertEquals(1, cli("#CODE\nFOO T0\nJMP nowhere"));
        assertEquals(2, err.toString().lines().count());
        assertTrue(err.toString().contains("line 2"), err.toString());
    }

    @Test
    void runtimeErrorsExitWithTwo() throws IOException {
        assertEquals(2, cli("#CODE\nPOP T0\nHLT"));
        assertTrue(err.toString().contains("E-R2"), err.toString());
    }

    @Test
    void theStepLimitStopsAnInfiniteLoop() throws IOException {
        assertEquals(2, cli("#CODE\nloop:\nJMP loop", "--max-steps", "50"));
        assertTrue(err.toString().contains("50 instructions"), err.toString());
    }

    @Test
    void badUsage() {
        assertEquals(64, Main.runCli(new String[] {"--nope"}, new PrintStream(out), new PrintStream(err)));
        assertEquals(66, Main.runCli(new String[] {directory.resolve("missing.asm").toString()},
                new PrintStream(out), new PrintStream(err)));
    }
}
