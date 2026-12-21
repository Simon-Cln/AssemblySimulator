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
import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.css.PseudoClass;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.fxmisc.flowless.VirtualizedScrollPane;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpansBuilder;

/** The simulator window: code editor, machine state and messages. */
public final class SimulatorView {

    /** Instructions executed by one instant Run before control returns to the user. */
    private static final long RUN_LIMIT = 1_000_000;

    /** Instructions per second for each position of the speed slider; the last position is instant. */
    private static final int[] SPEEDS = {1, 2, 5, 10, 25, 100};

    /** Time without typing after which the source is assembled again. */
    private static final Duration ASSEMBLE_DELAY = Duration.millis(350);

    private static final PseudoClass CHANGED = PseudoClass.getPseudoClass("changed");

    /**
     * A line of the message list.
     *
     * @param line 1-based source line to show when the message is clicked, or 0
     */
    private record Message(String text, int line, boolean error) {}

    private record MemoryRow(int address, String name, int value, boolean changed) {}

    /** The three labels showing one register. */
    private record RegisterCard(VBox box, Label decimal, Label hex) {}

    private final Stage stage;
    private final BorderPane root = new BorderPane();
    private final CodeArea editor = new CodeArea();
    private final ComboBox<String> examples = new ComboBox<>();
    private final Button stepButton = new Button("Step");
    private final Button runButton = new Button("Run");
    private final Button resetButton = new Button("Reset");
    private final Slider speed = new Slider(0, SPEEDS.length, SPEEDS.length);
    private final Label speedLabel = new Label();
    private final Button themeButton = new Button();
    private boolean dark = true;
    private final Map<Register, RegisterCard> registerCards = new EnumMap<>(Register.class);
    private final Label pcValue = new Label();
    private final Label stepsValue = new Label();
    private final ListView<String> stackList = new ListView<>();
    private final TableView<MemoryRow> memoryTable = new TableView<>();
    private final ListView<Message> messages = new ListView<>();
    private final Label stateChip = new Label();
    private final Label status = new Label();

    private final PauseTransition assembleLater = new PauseTransition(ASSEMBLE_DELAY);
    private Timeline animation;
    private Machine machine;
    private List<Diagnostic> diagnostics = List.of();
    /** True when the editor no longer matches the assembled program. */
    private boolean stale = true;
    /** Set while the view itself replaces the editor content. */
    private boolean loading;
    private final Set<Integer> styledParagraphs = new HashSet<>();
    private Map<Register, Integer> previousRegisters = new EnumMap<>(Register.class);
    private SortedMap<Integer, Integer> previousMemory = new TreeMap<>();

    public SimulatorView(Stage stage) {
        this.stage = stage;
        root.getStyleClass().add("simulator");
        root.setTop(toolBar());
        root.setCenter(mainArea());
        root.setBottom(statusBar());
        setUpEditor();
        setUpMessages();
        setUpShortcuts();
        applyTheme();
        loadSource(Examples.source(Examples.names().get(0)), Examples.names().get(0));
    }

    public Parent root() {
        return root;
    }

    // Layout.

    private ToolBar toolBar() {
        examples.getItems().setAll(Examples.names());
        examples.setPromptText("Examples");
        examples.setOnAction(event -> {
            if (examples.getValue() != null && !loading) {
                loadSource(Examples.source(examples.getValue()), examples.getValue());
            }
        });
        Button open = new Button("Open…");
        open.setOnAction(event -> openFile());
        Button save = new Button("Save as…");
        save.setOnAction(event -> saveFile());

        stepButton.setOnAction(event -> step());
        stepButton.setTooltip(new Tooltip("Execute one instruction (F10)"));
        runButton.setOnAction(event -> runOrPause());
        runButton.getStyleClass().add("run-button");
        runButton.setTooltip(new Tooltip("Run until HLT, or pause (F5)"));
        runButton.setMinWidth(64);
        resetButton.setOnAction(event -> reset());
        resetButton.setTooltip(new Tooltip("Back to the initial state"));

        speed.setMajorTickUnit(1);
        speed.setMinorTickCount(0);
        speed.setSnapToTicks(true);
        speed.setPrefWidth(130);
        speed.valueProperty().addListener((observable, before, after) -> speedChanged());
        speedLabel.setMinWidth(90);
        speedChanged();

        themeButton.setOnAction(event -> {
            dark = !dark;
            applyTheme();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        return new ToolBar(examples, open, save, new Separator(Orientation.VERTICAL),
                stepButton, runButton, resetButton, new Separator(Orientation.VERTICAL),
                new Label("Speed"), speed, speedLabel, spacer, themeButton);
    }

    private Parent mainArea() {
        VirtualizedScrollPane<CodeArea> scroll = new VirtualizedScrollPane<>(editor);
        VBox editorPane = new VBox(title("Source"), scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        editorPane.getStyleClass().add("panel");

        messages.setPlaceholder(new Label("No problems"));
        VBox messagesPane = new VBox(title("Messages"), messages);
        VBox.setVgrow(messages, Priority.ALWAYS);
        messagesPane.getStyleClass().add("panel");

        SplitPane left = new SplitPane(editorPane, messagesPane);
        left.setOrientation(Orientation.VERTICAL);
        left.setDividerPositions(0.8);

        SplitPane columns = new SplitPane(left, statePane());
        columns.setDividerPositions(0.56);
        return columns;
    }

    private Parent statePane() {
        HBox cards = new HBox(8);
        for (Register register : Register.values()) {
            Label name = new Label(register.name());
            name.getStyleClass().add("register-name");
            Label decimal = new Label("0");
            decimal.getStyleClass().add("register-decimal");
            Label hex = new Label();
            hex.getStyleClass().add("register-hex");
            VBox box = new VBox(2, name, decimal, hex);
            box.getStyleClass().add("register-card");
            HBox.setHgrow(box, Priority.ALWAYS);
            box.setMaxWidth(Double.MAX_VALUE);
            registerCards.put(register, new RegisterCard(box, decimal, hex));
            cards.getChildren().add(box);
        }
        HBox counters = new HBox(16, counter("PC", pcValue), counter("Instructions executed", stepsValue));
        counters.getStyleClass().add("counters");

        VBox registers = new VBox(8, cards, counters);
        registers.getStyleClass().add("section-body");

        stackList.getStyleClass().add("stack");
        stackList.setPlaceholder(new Label("Empty"));
        VBox stackPane = new VBox(title("Stack (top first)"), stackList);
        VBox.setVgrow(stackList, Priority.ALWAYS);
        stackPane.setMinWidth(150);

        setUpMemoryTable();
        VBox memoryPane = new VBox(title("Memory"), memoryTable);
        VBox.setVgrow(memoryTable, Priority.ALWAYS);

        SplitPane lower = new SplitPane(memoryPane, stackPane);
        lower.setDividerPositions(0.68);

        VBox pane = new VBox(title("Registers"), registers, lower);
        VBox.setVgrow(lower, Priority.ALWAYS);
        pane.getStyleClass().add("panel");
        return pane;
    }

    private Parent statusBar() {
        stateChip.getStyleClass().add("chip");
        HBox bar = new HBox(10, stateChip, status);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("status-bar");
        return bar;
    }

    private static Node counter(String name, Label value) {
        Label label = new Label(name);
        label.getStyleClass().add("counter-name");
        value.getStyleClass().add("counter-value");
        HBox box = new HBox(6, label, value);
        box.setAlignment(Pos.BASELINE_LEFT);
        return box;
    }

    private static Label title(String text) {
        Label label = new Label(text.toUpperCase());
        label.getStyleClass().add("pane-title");
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    private void setUpMemoryTable() {
        memoryTable.getColumns().add(column("Addr", 60, row -> Integer.toString(row.address()), true));
        memoryTable.getColumns().add(column("Name", 100, MemoryRow::name, false));
        memoryTable.getColumns().add(column("Value", 100, row -> Integer.toString(row.value()), true));
        memoryTable.getColumns().add(column("Hex", 124, row -> hex(row.value()), true));
        memoryTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        memoryTable.setPlaceholder(new Label("No data"));
        memoryTable.getStyleClass().addAll("memory", "dense");
        memoryTable.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(MemoryRow row, boolean empty) {
                super.updateItem(row, empty);
                pseudoClassStateChanged(CHANGED, !empty && row != null && row.changed());
            }
        });
    }

    private static TableColumn<MemoryRow, String> column(String name, double width,
            java.util.function.Function<MemoryRow, String> value, boolean number) {
        TableColumn<MemoryRow, String> column = new TableColumn<>(name);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setReorderable(false);
        if (number) {
            column.getStyleClass().add("number-column");
        }
        return column;
    }

    private void setUpEditor() {
        editor.getStyleClass().add("editor");
        editor.setParagraphGraphicFactory(LineNumberFactory.get(editor));
        editor.textProperty().addListener((observable, before, after) -> {
            highlight();
            if (!loading) {
                sourceEdited();
            }
        });
        assembleLater.setOnFinished(event -> assemble());
    }

    private void setUpMessages() {
        messages.getStyleClass().add("messages");
        messages.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Message message, boolean empty) {
                super.updateItem(message, empty);
                getStyleClass().remove("error");
                if (empty || message == null) {
                    setText(null);
                } else {
                    setText(message.text());
                    if (message.error()) {
                        getStyleClass().add("error");
                    }
                }
            }
        });
        messages.getSelectionModel().selectedItemProperty().addListener((observable, before, message) -> {
            if (message != null && message.line() > 0) {
                showSourceLine(message.line());
            }
        });
    }

    private void setUpShortcuts() {
        root.sceneProperty().addListener((observable, before, scene) -> {
            if (scene != null) {
                var accelerators = scene.getAccelerators();
                accelerators.put(new KeyCodeCombination(KeyCode.F10), this::step);
                accelerators.put(new KeyCodeCombination(KeyCode.F5), this::runOrPause);
                accelerators.put(new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN), this::openFile);
                accelerators.put(new KeyCodeCombination(KeyCode.S, KeyCombination.SHORTCUT_DOWN), this::saveFile);
            }
        });
    }

    private void applyTheme() {
        Application.setUserAgentStylesheet(
                (dark ? new PrimerDark() : new PrimerLight()).getUserAgentStylesheet());
        root.getStyleClass().removeAll("dark", "light");
        root.getStyleClass().add(dark ? "dark" : "light");
        themeButton.setText(dark ? "Light mode" : "Dark mode");
    }

    // Files.

    private void loadSource(String source, String exampleName) {
        loading = true;
        try {
            editor.replaceText(source);
            editor.moveTo(0);
            editor.getUndoManager().forgetHistory();
            examples.setValue(exampleName);
        } finally {
            loading = false;
        }
        assemble();
    }

    private void openFile() {
        Path file = chooseFile(false);
        if (file == null) {
            return;
        }
        try {
            loadSource(Files.readString(file), null);
        } catch (IOException e) {
            showStatus("error", "Error", "Cannot read " + file + ": " + e.getMessage());
        }
    }

    private void saveFile() {
        Path file = chooseFile(true);
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file, editor.getText());
            status.setText("Saved " + file);
        } catch (IOException e) {
            showStatus("error", "Error", "Cannot write " + file + ": " + e.getMessage());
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

    // Execution.

    private void sourceEdited() {
        stopAnimation();
        stale = true;
        assembleLater.playFromStart();
        refresh();
        showStatus("neutral", "Editing", "The program is assembled as you type.");
    }

    /** Assembles the editor content and loads it in a fresh machine. Returns false on errors. */
    private boolean assemble() {
        assembleLater.stop();
        stopAnimation();
        messages.getItems().clear();
        stale = false;
        try {
            Program program = Assembler.assemble(editor.getText());
            machine = new Machine(program);
            diagnostics = List.of();
            rememberState();
            refresh();
            showReady();
            return true;
        } catch (AssemblyException e) {
            machine = null;
            diagnostics = e.diagnostics();
            for (Diagnostic diagnostic : diagnostics) {
                messages.getItems().add(new Message(diagnostic.toString(), diagnostic.line(), true));
            }
            refresh();
            int count = diagnostics.size();
            showStatus("error", count == 1 ? "1 error" : count + " errors",
                    "Click a message to go to its line.");
            return false;
        }
    }

    private void step() {
        stopAnimation();
        if (prepare()) {
            rememberState();
            machine.step();
            afterExecution(false);
        }
    }

    private void runOrPause() {
        if (animation != null) {
            stopAnimation();
            afterExecution(false);
            return;
        }
        if (!prepare()) {
            return;
        }
        int position = (int) Math.round(speed.getValue());
        if (position >= SPEEDS.length) {
            rememberState();
            machine.run(RUN_LIMIT);
            afterExecution(machine.status() == Machine.Status.RUNNING);
            return;
        }
        animation = new Timeline(new KeyFrame(Duration.millis(1000.0 / SPEEDS[position]), event -> {
            rememberState();
            machine.step();
            if (machine.status() != Machine.Status.RUNNING) {
                stopAnimation();
            }
            afterExecution(false);
        }));
        animation.setCycleCount(Animation.INDEFINITE);
        animation.play();
        runButton.setText("Pause");
        refresh();
        showStatus("running", "Running", SPEEDS[position] + " instructions per second.");
    }

    private void reset() {
        stopAnimation();
        if (machine != null && !stale) {
            machine.reset();
            messages.getItems().clear();
            rememberState();
            refresh();
            showReady();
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

    private void stopAnimation() {
        if (animation != null) {
            animation.stop();
            animation = null;
            runButton.setText("Run");
        }
    }

    private void speedChanged() {
        int position = (int) Math.round(speed.getValue());
        speedLabel.setText(position >= SPEEDS.length ? "Instant" : SPEEDS[position] + " per second");
        if (animation != null) {
            // Restart at the new pace.
            stopAnimation();
            runOrPause();
        }
    }

    /** @param paused true when an instant Run gave control back without the machine having stopped */
    private void afterExecution(boolean paused) {
        refresh();
        switch (machine.status()) {
            case HALTED -> showStatus("ok", "Halted",
                    "The program reached HLT after " + machine.steps() + " instructions.");
            case FAILED -> {
                MachineError error = machine.error().orElseThrow();
                messages.getItems().add(new Message(error.toString(), error.line(), true));
                showStatus("error", "Runtime error", error.message());
            }
            case RUNNING -> {
                if (paused) {
                    messages.getItems().add(new Message("Paused after " + machine.steps()
                            + " instructions without reaching HLT. Run again to continue.", 0, false));
                }
                if (animation != null) {
                    showStatus("running", "Running", speedLabel.getText() + ".");
                } else {
                    showStatus("neutral", "Paused", nextInstruction());
                }
            }
        }
    }

    private void showReady() {
        Program program = machine.program();
        showStatus("neutral", "Ready", program.instructions().size() + " instructions, "
                + program.variables().size() + " variables. " + nextInstruction());
    }

    private String nextInstruction() {
        List<Instruction> instructions = machine.program().instructions();
        if (machine.pc() >= instructions.size()) {
            return "";
        }
        Instruction next = instructions.get(machine.pc());
        return "Next: " + next.text() + " (line " + next.line() + ").";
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
        boolean canExecute = stale || (machine != null && machine.status() == Machine.Status.RUNNING);
        stepButton.setDisable(!canExecute);
        runButton.setDisable(!canExecute);
        resetButton.setDisable(!loaded);

        for (Register register : Register.values()) {
            RegisterCard card = registerCards.get(register);
            int value = machine == null ? 0 : machine.register(register);
            card.decimal().setText(Integer.toString(value));
            card.hex().setText(hex(value));
            card.box().pseudoClassStateChanged(CHANGED,
                    loaded && value != previousRegisters.getOrDefault(register, 0));
        }
        pcValue.setText(machine == null ? "–" : Integer.toString(machine.pc()));
        stepsValue.setText(machine == null ? "–" : Long.toString(machine.steps()));

        refreshStack();
        refreshMemory(loaded);
        refreshLineMarkers(loaded);
    }

    private void refreshStack() {
        List<String> rows = new ArrayList<>();
        if (machine != null) {
            for (int value : machine.stack().reversed()) {
                rows.add(Integer.toString(value));
            }
        }
        stackList.getItems().setAll(rows);
    }

    private void refreshMemory(boolean loaded) {
        List<MemoryRow> rows = new ArrayList<>();
        if (machine != null) {
            Map<Integer, String> names = new HashMap<>();
            for (Variable variable : machine.program().variables()) {
                names.put(variable.address(), variable.name());
            }
            machine.memoryCells().forEach((address, value) -> rows.add(new MemoryRow(address,
                    names.getOrDefault(address, ""), value,
                    loaded && !value.equals(previousMemory.get(address)))));
        }
        memoryTable.getItems().setAll(rows);
    }

    /** Marks, in the editor, the lines with errors and the next instruction. */
    private void refreshLineMarkers(boolean loaded) {
        for (int paragraph : styledParagraphs) {
            if (paragraph < editor.getParagraphs().size()) {
                editor.setParagraphStyle(paragraph, List.of());
            }
        }
        styledParagraphs.clear();
        if (stale) {
            return;
        }
        for (Diagnostic diagnostic : diagnostics) {
            markLine(diagnostic.line(), "error-line");
        }
        if (loaded) {
            if (machine.status() == Machine.Status.FAILED) {
                markLine(machine.error().orElseThrow().line(), "error-line");
            } else if (machine.pc() < machine.program().instructions().size()) {
                int line = machine.program().instructions().get(machine.pc()).line();
                markLine(line, machine.status() == Machine.Status.HALTED ? "halted-line" : "current-line");
                if (machine.steps() > 0) {
                    reveal(line - 1);
                }
            }
        }
    }

    private void markLine(int line, String style) {
        int paragraph = line - 1;
        if (paragraph >= 0 && paragraph < editor.getParagraphs().size()) {
            editor.setParagraphStyle(paragraph, List.of(style));
            styledParagraphs.add(paragraph);
        }
    }

    /** Scrolls the editor only when the paragraph is not already visible. */
    private void reveal(int paragraph) {
        try {
            int first = editor.firstVisibleParToAllParIndex();
            int last = editor.lastVisibleParToAllParIndex();
            if (paragraph < first || paragraph >= last) {
                editor.showParagraphAtCenter(paragraph);
            }
        } catch (RuntimeException e) {
            // The editor has not been laid out yet; there is nothing to scroll.
        }
    }

    private void highlight() {
        String text = editor.getText();
        if (text.isEmpty()) {
            return;
        }
        StyleSpansBuilder<Collection<String>> builder = new StyleSpansBuilder<>();
        int position = 0;
        for (SyntaxHighlighter.Span span : SyntaxHighlighter.highlight(text)) {
            if (span.start() > position) {
                builder.add(List.of(), span.start() - position);
            }
            builder.add(SyntaxHighlighter.classes(span), span.end() - span.start());
            position = span.end();
        }
        builder.add(List.of(), text.length() - position);
        editor.setStyleSpans(0, builder.create());
    }

    private void showStatus(String kind, String chip, String text) {
        stateChip.setText(chip);
        stateChip.getStyleClass().removeAll("neutral", "ok", "error", "running");
        stateChip.getStyleClass().add(kind);
        status.setText(text);
    }

    private static String hex(int value) {
        return String.format("0x%08X", value);
    }

    /** Selects a 1-based line in the editor. */
    private void showSourceLine(int line) {
        int paragraph = line - 1;
        if (paragraph < 0 || paragraph >= editor.getParagraphs().size()) {
            return;
        }
        editor.requestFocus();
        editor.selectRange(paragraph, 0, paragraph, editor.getParagraphLength(paragraph));
        reveal(paragraph);
    }
}
