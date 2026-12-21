package asmsim.ui;

import asmsim.Examples;
import asmsim.core.Assembler;
import asmsim.core.AssemblyException;
import asmsim.core.Diagnostic;
import asmsim.core.Instruction;
import asmsim.core.Machine;
import asmsim.core.MachineError;
import asmsim.core.Program;
import asmsim.core.Register;
import asmsim.core.Variable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToolBar;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

/** The simulator window: editor, program listing, machine state and messages. */
public final class SimulatorView {

    /** Instructions executed by one click on Run before control returns to the user. */
    private static final long RUN_LIMIT = 1_000_000;

    /**
     * One line of a list.
     *
     * @param style extra style class of the cell, or null
     * @param sourceLine 1-based line to show in the editor when the row is clicked, or 0
     */
    private record Row(String text, String style, int sourceLine) {}

    private final Stage stage;
    private final BorderPane root = new BorderPane();
    private final TextArea editor = new TextArea();
    private final ComboBox<String> examples = new ComboBox<>();
    private final Button assembleButton = new Button("Assemble");
    private final Button stepButton = new Button("Step");
    private final Button runButton = new Button("Run");
    private final Button resetButton = new Button("Reset");
    private final ListView<Row> listing = rowList("listing");
    private final ListView<Row> stackList = rowList("state-list");
    private final ListView<Row> memoryList = rowList("state-list");
    private final ListView<Row> messages = rowList("messages");
    private final Map<Register, Label> registerLabels = new EnumMap<>(Register.class);
    private final Label pcLabel = new Label();
    private final Label status = new Label();

    private Machine machine;
    /** True when the editor no longer matches the assembled program. */
    private boolean stale = true;
    private Map<Register, Integer> previousRegisters = new EnumMap<>(Register.class);
    private SortedMap<Integer, Integer> previousMemory = new TreeMap<>();

    public SimulatorView(Stage stage) {
        this.stage = stage;
        root.setTop(toolBar());
        root.setCenter(mainArea());
        root.setBottom(status);
        status.getStyleClass().add("status");

        editor.getStyleClass().add("editor");
        editor.textProperty().addListener((observable, before, after) -> {
            if (!stale) {
                stale = true;
                refresh();
                setStatus("Source modified, it will be assembled again on the next Step or Run.", null);
            }
        });
        messages.getSelectionModel().selectedItemProperty().addListener((observable, before, row) -> {
            if (row != null && row.sourceLine() > 0) {
                showSourceLine(row.sourceLine());
            }
        });

        loadExample(Examples.names().get(0));
    }

    public Parent root() {
        return root;
    }

    // Layout.

    private ToolBar toolBar() {
        examples.getItems().setAll(Examples.names());
        examples.setPromptText("Examples");
        examples.setOnAction(event -> {
            if (examples.getValue() != null) {
                loadExample(examples.getValue());
            }
        });
        Button open = new Button("Open…");
        open.setOnAction(event -> openFile());
        Button save = new Button("Save as…");
        save.setOnAction(event -> saveFile());

        assembleButton.setOnAction(event -> assemble());
        stepButton.setOnAction(event -> step());
        runButton.setOnAction(event -> run());
        resetButton.setOnAction(event -> reset());

        root.sceneProperty().addListener((observable, before, scene) -> {
            if (scene != null) {
                var accelerators = scene.getAccelerators();
                accelerators.put(new KeyCodeCombination(KeyCode.B, KeyCombination.SHORTCUT_DOWN), this::assemble);
                accelerators.put(new KeyCodeCombination(KeyCode.F10), this::step);
                accelerators.put(new KeyCodeCombination(KeyCode.F5), this::run);
            }
        });

        return new ToolBar(examples, open, save, new Separator(Orientation.VERTICAL),
                assembleButton, stepButton, runButton, resetButton);
    }

    private Parent mainArea() {
        SplitPane columns = new SplitPane(
                titled("Source", editor),
                titled("Program", listing),
                statePane());
        columns.setDividerPositions(0.36, 0.68);

        SplitPane rows = new SplitPane(columns, titled("Messages", messages));
        rows.setOrientation(Orientation.VERTICAL);
        rows.setDividerPositions(0.78);
        return rows;
    }

    private Parent statePane() {
        GridPane registers = new GridPane();
        registers.setHgap(8);
        registers.setVgap(4);
        registers.setPadding(new Insets(0, 8, 8, 8));
        int row = 0;
        for (Register register : Register.values()) {
            Label value = new Label("0");
            value.getStyleClass().add("register-value");
            registerLabels.put(register, value);
            registers.addRow(row++, name(register.name()), value);
        }
        pcLabel.getStyleClass().add("register-value");
        registers.addRow(row, name("PC"), pcLabel);

        VBox box = new VBox(title("Registers"), registers, title("Stack (top first)"), stackList,
                title("Memory"), memoryList);
        VBox.setVgrow(memoryList, Priority.ALWAYS);
        stackList.setMinHeight(130);
        stackList.setPrefHeight(130);
        return box;
    }

    private static Label name(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("register-name");
        return label;
    }

    private static Label title(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("pane-title");
        return label;
    }

    private static Parent titled(String text, javafx.scene.Node content) {
        VBox box = new VBox(title(text), content);
        VBox.setVgrow(content, Priority.ALWAYS);
        return box;
    }

    private static ListView<Row> rowList(String styleClass) {
        ListView<Row> list = new ListView<>();
        list.getStyleClass().add(styleClass);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Row row, boolean empty) {
                super.updateItem(row, empty);
                getStyleClass().removeAll("current", "changed", "error");
                if (empty || row == null) {
                    setText(null);
                } else {
                    setText(row.text());
                    if (row.style() != null) {
                        getStyleClass().add(row.style());
                    }
                }
            }
        });
        return list;
    }

    // Actions.

    private void loadExample(String name) {
        editor.setText(Examples.source(name));
        examples.setValue(name);
        assemble();
    }

    private void openFile() {
        Path file = chooseFile(false);
        if (file == null) {
            return;
        }
        try {
            editor.setText(Files.readString(file));
            examples.setValue(null);
            assemble();
        } catch (IOException e) {
            setStatus("Cannot read " + file + ": " + e.getMessage(), "error");
        }
    }

    private void saveFile() {
        Path file = chooseFile(true);
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file, editor.getText());
            setStatus("Saved " + file, null);
        } catch (IOException e) {
            setStatus("Cannot write " + file + ": " + e.getMessage(), "error");
        }
    }

    private Path chooseFile(boolean save) {
        FileChooser chooser = new FileChooser();
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Assembly programs", "*.asm"),
                new FileChooser.ExtensionFilter("All files", "*.*"));
        var file = save ? chooser.showSaveDialog(stage) : chooser.showOpenDialog(stage);
        return file == null ? null : file.toPath();
    }

    /** Assembles the editor content and loads it in a fresh machine. Returns false on errors. */
    private boolean assemble() {
        messages.getItems().clear();
        try {
            Program program = Assembler.assemble(editor.getText());
            machine = new Machine(program);
            stale = false;
            rememberState();
            refresh();
            setStatus("Assembled: " + program.instructions().size() + " instructions, "
                    + program.variables().size() + " variables. Ready.", null);
            return true;
        } catch (AssemblyException e) {
            machine = null;
            stale = true;
            for (Diagnostic diagnostic : e.diagnostics()) {
                messages.getItems().add(new Row(diagnostic.toString(), "error", diagnostic.line()));
            }
            refresh();
            int count = e.diagnostics().size();
            setStatus(count + (count == 1 ? " assembly error." : " assembly errors.")
                    + " Click a message to see the line.", "error");
            return false;
        }
    }

    private void step() {
        if (prepare()) {
            rememberState();
            machine.step();
            afterExecution(false);
        }
    }

    private void run() {
        if (prepare()) {
            rememberState();
            machine.run(RUN_LIMIT);
            afterExecution(machine.status() == Machine.Status.RUNNING);
        }
    }

    private void reset() {
        if (machine != null && !stale) {
            machine.reset();
            messages.getItems().clear();
            rememberState();
            refresh();
            setStatus("Reset. Ready.", null);
        } else {
            assemble();
        }
    }

    /** Makes sure there is a machine matching the editor that can still execute. */
    private boolean prepare() {
        if ((machine == null || stale) && !assemble()) {
            return false;
        }
        return machine.status() == Machine.Status.RUNNING;
    }

    /** @param paused true when Run gave control back without the machine having stopped */
    private void afterExecution(boolean paused) {
        refresh();
        switch (machine.status()) {
            case HALTED -> setStatus("Halted after " + machine.steps() + " instructions.", "ok");
            case FAILED -> {
                MachineError error = machine.error().orElseThrow();
                messages.getItems().add(new Row(error.toString(), "error", error.line()));
                setStatus("Runtime error: " + error.message(), "error");
            }
            case RUNNING -> {
                if (paused) {
                    messages.getItems().add(new Row("Paused after " + machine.steps()
                            + " instructions without reaching HLT. Run again to continue.", null, 0));
                }
                setStatus(machine.steps() + " instructions executed.", null);
            }
        }
    }

    // Display.

    private void rememberState() {
        previousRegisters = new EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            previousRegisters.put(register, machine.register(register));
        }
        previousMemory = new TreeMap<>(machine.memoryCells());
    }

    private void refresh() {
        boolean loaded = machine != null && !stale;
        boolean canExecute = !loaded || machine.status() == Machine.Status.RUNNING;
        stepButton.setDisable(!canExecute);
        runButton.setDisable(!canExecute);
        resetButton.setDisable(machine == null);

        for (Register register : Register.values()) {
            Label label = registerLabels.get(register);
            int value = machine == null ? 0 : machine.register(register);
            label.setText(Integer.toString(value));
            setStyle(label, "changed", machine != null && value != previousRegisters.getOrDefault(register, 0));
        }
        pcLabel.setText(machine == null ? "" : Integer.toString(machine.pc()));

        refreshListing();
        refreshStack();
        refreshMemory();
    }

    private void refreshListing() {
        List<Row> rows = new ArrayList<>();
        int current = -1;
        if (machine != null) {
            Program program = machine.program();
            Map<Integer, List<String>> labels = new HashMap<>();
            program.labels().forEach((name, index) ->
                    labels.computeIfAbsent(index, key -> new ArrayList<>()).add(name));
            labels.values().forEach(names -> names.sort(null));

            List<Instruction> instructions = program.instructions();
            for (int i = 0; i <= instructions.size(); i++) {
                for (String label : labels.getOrDefault(i, List.of())) {
                    rows.add(new Row("      " + label + ":", null, 0));
                }
                if (i < instructions.size()) {
                    boolean isCurrent = i == machine.pc();
                    if (isCurrent) {
                        current = rows.size();
                    }
                    Instruction instruction = instructions.get(i);
                    rows.add(new Row(String.format("%4d    %s", i, instruction.text()),
                            isCurrent ? "current" : null, 0));
                }
            }
        }
        listing.getItems().setAll(rows);
        if (current >= 0) {
            listing.scrollTo(Math.max(0, current - 4));
        }
    }

    private void refreshStack() {
        List<Row> rows = new ArrayList<>();
        if (machine != null) {
            for (int value : machine.stack().reversed()) {
                rows.add(new Row(Integer.toString(value), null, 0));
            }
        }
        stackList.getItems().setAll(rows);
    }

    private void refreshMemory() {
        List<Row> rows = new ArrayList<>();
        if (machine != null) {
            Map<Integer, String> names = new HashMap<>();
            for (Variable variable : machine.program().variables()) {
                names.put(variable.address(), variable.name());
            }
            machine.memoryCells().forEach((address, value) -> {
                boolean changed = !value.equals(previousMemory.get(address));
                rows.add(new Row(String.format("%4d  %-12s %d", address, names.getOrDefault(address, ""), value),
                        changed ? "changed" : null, 0));
            });
        }
        memoryList.getItems().setAll(rows);
    }

    private void setStatus(String text, String style) {
        status.setText(text);
        status.getStyleClass().removeAll("error", "ok");
        if (style != null) {
            status.getStyleClass().add(style);
        }
    }

    private static void setStyle(Label label, String style, boolean enabled) {
        label.getStyleClass().remove(style);
        if (enabled) {
            label.getStyleClass().add(style);
        }
    }

    /** Selects a 1-based line in the editor. */
    private void showSourceLine(int line) {
        String text = editor.getText();
        int start = 0;
        for (int i = 1; i < line && start >= 0; i++) {
            start = text.indexOf('\n', start) + 1;
            if (start == 0) {
                return;
            }
        }
        int end = text.indexOf('\n', start);
        editor.requestFocus();
        editor.selectRange(start, end < 0 ? text.length() : end);
    }
}
