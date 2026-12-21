# Assembly Simulator

A simulator for a small teaching architecture: four registers, a data memory,
a stack and 22 instructions. It assembles a program, then runs it at once or
one instruction at a time while showing the registers, the stack and the
memory.

The language and the machine are defined in [SPEC.md](SPEC.md).

## Requirements

A JDK, version 25 or later. Gradle is downloaded by the wrapper on first use.

On macOS with Homebrew:

```sh
brew install openjdk
export JAVA_HOME="$(brew --prefix openjdk)/libexec/openjdk.jdk/Contents/Home"
```

## Graphical simulator

```sh
./gradlew run
```

![The simulator running a loop, dark mode](docs/screenshot-dark.png)

- **Editor.** Syntax colouring and line numbers. The program is assembled as
  you type: lines with an error are marked in red and listed under
  *Messages*; click a message to go to its line.
- **Step** (F10) executes one instruction. The next instruction is marked in
  the editor.
- **Run** (F5) executes until `HLT` or an error. With the **Speed** slider on
  *Instant* it runs at once, and gives control back after one million
  instructions if the program loops forever. At a lower speed, from 1 to 100
  instructions per second, you watch the program run and the button becomes
  **Pause**.
- **Reset** puts the machine back in its initial state.
- **Registers** show each value in decimal and hexadecimal; **Memory** lists
  every word declared or written; the **Stack** has its top first. What the
  last action changed is highlighted.
- **Examples** loads one of the 14 bundled programs; **Open…** (Cmd/Ctrl+O)
  and **Save as…** (Cmd/Ctrl+S) work with your own files.
- **Light mode / Dark mode** switches the theme.

![Stepping through the factorial example, light mode](docs/screenshot-light.png)

JavaFX prints an "Unsupported JavaFX configuration" warning at start-up
because the application runs from the class path. It is harmless.

## Command line

```sh
./gradlew -q run --args="path/to/program.asm"
./gradlew -q run --args="path/to/program.asm --trace"
```

The final registers, memory and stack are printed. `--trace` also prints each
executed instruction, and `--max-steps N` changes the limit of one million
instructions. The exit status is 0 when the program halted, 1 on assembly
errors and 2 on a runtime error or when the limit was reached.

## A program

```
! Factorial of NUMBER
#DATA
RES 0
NUMBER 5

#CODE
LDA T0 1
LDA T1 NUMBER
loop:
MUL T0 T1
DEC T1
BNE T1 0 loop
STR RES T0
HLT
```

More in [src/main/resources/asmsim/examples](src/main/resources/asmsim/examples).

## Development

```sh
./gradlew build    # compile and run the tests
./gradlew test     # tests only
```

| Path | Content |
|---|---|
| `src/main/java/asmsim/core` | Assembler and machine, with no dependency on the interface |
| `src/main/java/asmsim/ui` | JavaFX interface, themed with AtlantaFX, editor from RichTextFX |
| `src/main/java/asmsim/Main.java` | Entry point and command line |
| `src/test/java` | Tests; their names start with the SPEC rule they check |

A change of behaviour starts in `SPEC.md`, then in a test, then in the code.

## History

The first version was written in 2022 for a computer architecture course by
Zhang, Calarn and Cocatrix. Version 2 is a rewrite from a specification; the
differences are listed at the end of [SPEC.md](SPEC.md).
