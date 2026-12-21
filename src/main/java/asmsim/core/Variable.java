package asmsim.core;

/** A variable declared in the data section and the address it was given (SPEC M-2). */
public record Variable(String name, int address, int initialValue, int line) {}
