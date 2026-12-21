package asmsim.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class AssemblerTest {

    private static Program assemble(String source) {
        try {
            return Assembler.assemble(source);
        } catch (AssemblyException e) {
            throw new AssertionError("unexpected assembly errors:\n" + e.getMessage());
        }
    }

    private static List<Diagnostic> errors(String source) {
        return assertThrows(AssemblyException.class, () -> Assembler.assemble(source)).diagnostics();
    }

    /** Asserts that the source has exactly one error, with this rule and line. */
    private static void assertError(String source, String rule, int line) {
        List<Diagnostic> diagnostics = errors(source);
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(rule, diagnostics.get(0).rule(), diagnostics.toString());
        assertEquals(line, diagnostics.get(0).line(), diagnostics.toString());
    }

    @Test
    void p1_whitespaceAroundAndBetweenTokensIsFree() {
        Program program = assemble("#DATA\n  A \t 5  \n#CODE\n\tLDA   T0\tA \n HLT");
        assertEquals(5, program.variables().get(0).initialValue());
        assertEquals("LDA T0 A", program.instructions().get(0).text());
    }

    @Test
    void p1_windowsLineEndingsAreAccepted() {
        assertEquals(2, assemble("#CODE\r\nINC T0\r\nHLT\r\n").instructions().size());
    }

    @Test
    void p2_commentsCanStartAnywhere() {
        Program program = assemble("! header\n#DATA ! data\nA 1 ! one\n\n#CODE\n  ! indented\nHLT ! stop");
        assertEquals(1, program.variables().size());
        assertEquals("HLT", program.instructions().get(0).text());
    }

    @Test
    void p3_sectionMarkersIgnoreCase() {
        assertEquals(1, assemble("#data\nA 1\n#CoDe\nHLT").instructions().size());
    }

    @Test
    void p3_dataSectionIsOptionalAndOrderIsFree() {
        assertEquals(0, assemble("#CODE\nHLT").variables().size());
        assertEquals(1, assemble("#CODE\nHLT\n#DATA\nA 1").variables().size());
    }

    @Test
    void p3_singleLetterLabelsAreNotMistakenForSections() {
        // Version 1 treated any line contained in "#data" or "#code" as a marker.
        Program program = assemble("#DATA\nA 1\n#CODE\nJMP D\nD\nHLT");
        assertEquals(1, program.labels().get("D"));
    }

    @Test
    void ea1_missingCodeSection() {
        assertError("#DATA\nA 1", "E-A1", 0);
    }

    @Test
    void ea1_duplicatedSection() {
        assertError("#CODE\nHLT\n#code\nHLT", "E-A1", 3);
    }

    @Test
    void ea1_contentBeforeFirstMarkerIsReportedOnce() {
        assertError("LDA T0 1\nHLT\n#CODE\nHLT", "E-A1", 1);
    }

    @Test
    void p4_namesAreCaseSensitive() {
        Program program = assemble("#DATA\nvar 1\nVAR 2\n#CODE\nHLT");
        assertEquals(List.of("var", "VAR"), program.variables().stream().map(Variable::name).toList());
    }

    @Test
    void p5_integers() {
        Program program = assemble("#DATA\nA 09\nB -2147483648\nC +7\n#CODE\nHLT");
        assertEquals(List.of(9, Integer.MIN_VALUE, 7),
                program.variables().stream().map(Variable::initialValue).toList());
    }

    @Test
    void ea5_integerOutOfRangeOrMalformed() {
        assertError("#DATA\nA 2147483648\n#CODE\nHLT", "E-A5", 2);
        assertError("#DATA\nA twelve\n#CODE\nHLT", "E-A5", 2);
        assertError("#CODE\nLDA T0 99999999999\nHLT", "E-A5", 2);
    }

    @Test
    void p6_variablesGetConsecutiveAddresses() {
        Program program = assemble("#DATA\nA 5\nB 6\nC 7\n#CODE\nHLT");
        assertEquals(List.of(0, 1, 2), program.variables().stream().map(Variable::address).toList());
    }

    @Test
    void ea2_badDeclarations() {
        assertError("#DATA\nA\n#CODE\nHLT", "E-A2", 2);
        assertError("#DATA\nA 1 2\n#CODE\nHLT", "E-A2", 2);
        assertError("#DATA\n1A 1\n#CODE\nHLT", "E-A2", 2);
        assertError("#DATA\nA 1\nA 2\n#CODE\nHLT", "E-A2", 3);
    }

    @Test
    void ea2_reservedNames() {
        assertError("#DATA\nt0 1\n#CODE\nHLT", "E-A2", 2);
        assertError("#DATA\nadd 1\n#CODE\nHLT", "E-A2", 2);
    }

    @Test
    void p7_labelsWithOrWithoutColonBindToTheNextInstruction() {
        Program program = assemble("#CODE\nstart\nINC T0\nloop:\nINC T1\nHLT\nend:");
        assertEquals(0, program.labels().get("start"));
        assertEquals(1, program.labels().get("loop"));
        assertEquals(3, program.labels().get("end"));
        assertEquals(3, program.instructions().size());
    }

    @Test
    void p7_labelsAndVariablesHaveSeparateNamespaces() {
        Program program = assemble("#DATA\nX 1\n#CODE\nX:\nLDA T0 X\nJMP X");
        assertEquals(0, program.labels().get("X"));
    }

    @Test
    void ea6_duplicateLabel() {
        assertError("#CODE\nL\nL:\nHLT", "E-A6", 3);
    }

    @Test
    void p8_mnemonicsAndRegistersIgnoreCase() {
        Program program = assemble("#CODE\nlda t0 1\nLdA T1 2\nhlt");
        assertEquals(Opcode.LDA, program.instructions().get(0).opcode());
        assertEquals(new Operand.Reg(Register.T0), program.instructions().get(0).operands().get(0));
        assertEquals(Opcode.HLT, program.instructions().get(2).opcode());
    }

    @Test
    void ea3_unknownLines() {
        assertError("#CODE\nFOO T0 1\nHLT", "E-A3", 2);
        assertError("#CODE\nhabdkqsbdq,nsd\nHLT", "E-A3", 2);
        assertError("#CODE\nHLT:\nHLT", "E-A3", 2);
        assertError("#STACK\n#CODE\nHLT", "E-A3", 1);
    }

    @Test
    void ea4_wrongOperandCount() {
        assertError("#CODE\nLDA T0\nHLT", "E-A4", 2);
        assertError("#CODE\nHLT T0", "E-A4", 2);
        assertError("#CODE\nJMP", "E-A4", 2);
    }

    @Test
    void ea4_wrongOperandKind() {
        assertError("#DATA\nA 1\n#CODE\nLDA A 1\nHLT", "E-A4", 4);
        assertError("#CODE\nADD 5 T0\nHLT", "E-A4", 2);
        assertError("#CODE\nSTR T0 1\nHLT", "E-A4", 2);
        assertError("#CODE\nSTR 3 1\nHLT", "E-A4", 2);
        assertError("#CODE\nJMP 3\nHLT", "E-A4", 2);
        assertError("#DATA\nA 1\n#CODE\nLDA T0 A+x\nHLT", "E-A4", 4);
        assertError("#DATA\nA 1\n#CODE\nLDA T0 A+-1\nHLT", "E-A4", 4);
    }

    @Test
    void ea6_undeclaredVariableAndUndefinedLabel() {
        assertError("#CODE\nLDA T0 X\nHLT", "E-A6", 2);
        assertError("#CODE\nLDA T0 T4\nHLT", "E-A6", 2);
        assertError("#CODE\nJMP nowhere\nHLT", "E-A6", 2);
        assertError("#CODE\nBEQ T0 T1 nowhere\nHLT", "E-A6", 2);
    }

    @Test
    void p9_labelsCanBeUsedBeforeTheirDefinition() {
        Program program = assemble("#CODE\nJMP end\nINC T0\nend:\nHLT");
        assertEquals(new Operand.Label("end", 2), program.instructions().get(0).operands().get(0));
    }

    @Test
    void operandsAreResolved() {
        Program program = assemble("#DATA\nA 1\nB 2\n#CODE\nSTR B+3 -4\nBEQ A T2 l\nl:\nHLT");
        assertEquals(List.of(new Operand.Mem("B", 3, 4), new Operand.Const(-4)),
                program.instructions().get(0).operands());
        assertEquals(List.of(new Operand.Mem("A", 0, 0), new Operand.Reg(Register.T2), new Operand.Label("l", 2)),
                program.instructions().get(1).operands());
    }

    @Test
    void allErrorsAreReportedTogetherWithTheirLines() {
        List<Diagnostic> diagnostics = errors("#DATA\nA x\n#CODE\nFOO 1\nLDA T0\nJMP nowhere\nLDA T0 A");
        assertEquals(List.of(2, 4, 5, 6), diagnostics.stream().map(Diagnostic::line).sorted().toList());
        assertTrue(diagnostics.stream().allMatch(d -> d.toString().startsWith("line " + d.line() + ": ")));
    }
}
