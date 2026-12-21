package asmsim;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The example programs bundled with the simulator. */
public final class Examples {

    private static final List<String> NAMES = List.of(
            "01-jump-and-stack",
            "02-branch-equal",
            "03-function-and-stack",
            "04-while-loop",
            "05-branch-smaller",
            "06-memory-offsets",
            "07-and",
            "08-mul",
            "09-div",
            "10-mod-even",
            "11-factorial",
            "12-fibonacci",
            "13-compare",
            "14-sum-loop");

    private Examples() {}

    public static List<String> names() {
        return NAMES;
    }

    /** Returns the source of the example called {@code name}. */
    public static String source(String name) {
        String path = "/asmsim/examples/" + name + ".asm";
        try (InputStream in = Examples.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("no example named '" + name + "'");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
