# Assembly Simulator — Specification

Version 2.0. This document is the reference: the implementation and the tests
follow it. Each rule carries an identifier (`P-…` parsing, `M-…` machine,
`I-…` instructions, `E-…` errors) that the tests quote.

## 1. Machine model

- **M-1 Registers.** Four general-purpose registers `T0`, `T1`, `T2`, `T3`,
  each a signed 32-bit integer, all `0` at start.
- **M-2 Data memory.** An unbounded array of signed 32-bit words, addressed
  from `0`. Variables declared in `#DATA` occupy consecutive addresses in
  declaration order, starting at `0`. Every other word reads as `0` until
  written.
- **M-3 Stack.** A LIFO of signed 32-bit integers, separate from data memory,
  empty at start, limited to 1024 entries.
- **M-4 Program counter.** `PC` is the index of the next instruction, starting
  at `0`. Labels are not instructions and take no index.
- **M-5 Arithmetic.** All arithmetic wraps on 32 bits (two's complement).
- **M-6 Termination.** Execution stops on `HLT` or on the first runtime error.
  After either, the machine does not execute further instructions.

## 2. Source format

- **P-1 Lines.** A program is a sequence of lines. Leading and trailing
  whitespace is ignored. Tokens are separated by one or more spaces or tabs.
- **P-2 Comments.** `!` starts a comment that runs to the end of the line.
  Blank lines and comment-only lines are ignored.
- **P-3 Sections.** `#DATA` opens the data section and `#CODE` the code
  section (case-insensitive). `#CODE` is mandatory, `#DATA` is optional, and
  each may appear at most once. Any other content before the first section
  marker is an error.
- **P-4 Identifiers.** Variable and label names match
  `[A-Za-z_][A-Za-z0-9_]*` and are case-sensitive. A name may not be a
  register name or an instruction mnemonic (compared case-insensitively).
- **P-5 Integers.** Constants are decimal, with an optional `+` or `-` sign,
  and must fit in a signed 32-bit integer. Leading zeros are allowed (`09` is
  nine).
- **P-6 Data declaration.** In `#DATA`, each line is `NAME VALUE`. Declaring
  the same name twice is an error.
- **P-7 Label definition.** In `#CODE`, a line holding a single identifier,
  optionally followed by `:`, defines a label bound to the index of the next
  instruction. Defining the same label twice is an error. Labels and variables
  live in separate namespaces.
- **P-8 Instruction.** Any other line in `#CODE` is `MNEMONIC operand…`.
  Mnemonics and register names are case-insensitive. The number and kind of
  operands must match section 4.
- **P-9 Label references.** Every label used by a jump or branch must be
  defined somewhere in the program (before or after its use).

## 3. Operands

| Kind | Syntax | Meaning |
|---|---|---|
| `reg` | `T0`…`T3` | A register. |
| `mem` | `NAME` or `NAME+n` | The memory word at the address of variable `NAME`, plus the offset `n` (a non-negative decimal integer, no spaces around `+`). `NAME` must be declared. |
| `const` | integer | An immediate value. |
| `val` | `reg`, `mem` or `const` | Anything that can be read. |
| `label` | identifier | A label defined in `#CODE`. |

## 4. Instructions

`dst` is always a register. Unless stated otherwise, `PC` advances by one
after the instruction.

| Rule | Instruction | Effect |
|---|---|---|
| I-LDA | `LDA dst val` | `dst = val` |
| I-STR | `STR mem val` | `mem = val` |
| I-PUSH | `PUSH val` | Push `val` on the stack. |
| I-POP | `POP dst` | Pop the top of the stack into `dst`. |
| I-AND | `AND dst val` | `dst = dst & val` |
| I-OR | `OR dst val` | `dst = dst \| val` |
| I-NOT | `NOT dst` | `dst = ~dst` (bitwise complement) |
| I-ADD | `ADD dst val` | `dst = dst + val` |
| I-SUB | `SUB dst val` | `dst = dst - val` |
| I-MUL | `MUL dst val` | `dst = dst * val` |
| I-DIV | `DIV dst val` | `dst = dst / val`, truncated toward zero |
| I-MOD | `MOD dst val` | `dst = dst % val`, the result takes the sign of `dst` |
| I-INC | `INC dst` | `dst = dst + 1` |
| I-DEC | `DEC dst` | `dst = dst - 1` |
| I-SRL | `SRL dst val` | `dst = dst << val` (shift left) |
| I-SRR | `SRR dst val` | `dst = dst >> val` (shift right, sign-preserving) |
| I-BEQ | `BEQ val val label` | Jump to `label` if the first value equals the second. |
| I-BNE | `BNE val val label` | Jump if the values differ. |
| I-BBG | `BBG val val label` | Jump if the first value is greater than the second. |
| I-BSM | `BSM val val label` | Jump if the first value is smaller than the second. |
| I-JMP | `JMP label` | Jump to `label`. |
| I-HLT | `HLT` | Stop the machine. `PC` stays on the `HLT`. |

A jump sets `PC` to the index bound to the label. A branch whose condition is
false advances `PC` by one.

## 5. Errors

Assembly errors are all reported together, each with its 1-based source line.
A program with assembly errors is never executed.

| Rule | Assembly error |
|---|---|
| E-A1 | Missing `#CODE` section, duplicated section marker, or content before the first marker. |
| E-A2 | Malformed data declaration, invalid or reserved name, duplicate variable. |
| E-A3 | Unknown mnemonic, or a line that is neither an instruction nor a label. |
| E-A4 | Wrong number of operands, or an operand of the wrong kind. |
| E-A5 | Integer that is malformed or does not fit in 32 bits. |
| E-A6 | Reference to an undeclared variable or an undefined label; duplicate label. |

A runtime error stops the machine, leaves the state as it was before the
faulty instruction, and reports that instruction's source line.

| Rule | Runtime error |
|---|---|
| E-R1 | `DIV` or `MOD` by zero. |
| E-R2 | `POP` on an empty stack. |
| E-R3 | `PUSH` on a full stack. |
| E-R4 | `SRL` or `SRR` with a shift count outside `0`…`31`. |
| E-R5 | `PC` outside the program (execution ran past the last instruction without `HLT`, or jumped to a label placed after it). |

## 6. Differences from version 1

Version 1 is the original 2022 implementation (first commit of this
repository).

| Topic | Version 1 | Version 2 |
|---|---|---|
| `SUB`, `DIV`, `MOD` | `dst = val op dst` | `dst = dst op val` |
| `SRL` / `SRR` | Right / left, and shifted `val` by `dst` | Left / right, shifts `dst` by `val` |
| Labels written `NAME:` | Never matched by jumps | Supported |
| Jump to an undefined label | Silently ignored | Assembly error |
| Labels | Occupied an instruction slot | Take no index |
| Unknown lines | Silently skipped | Assembly error |
| `NAME+n` | Only in `LDA` and `STR` | Any `mem` operand |
| `STR VAR OTHERVAR` | Stored the text `OTHERVAR` | Stores the value |
| Constant compared with a variable | Read `T3` instead | Reads the variable |
| Unknown register name | Fell back to `T3` | Assembly error |
| Comments | Only when `!` is the first character | Anywhere on a line |
| Missing `HLT`, empty-stack `POP`, division by zero | Java exception | Reported runtime error |
| State between two runs | Kept | Each run starts from a fresh machine |
