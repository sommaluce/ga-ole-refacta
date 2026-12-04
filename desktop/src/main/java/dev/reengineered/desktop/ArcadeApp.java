package dev.reengineered.desktop;

import dev.reengineered.application.Expedition;
import dev.reengineered.application.Game;
import dev.reengineered.domain.Battle;
import dev.reengineered.domain.Creature;
import dev.reengineered.domain.Element;
import dev.reengineered.infrastructure.FileCatalog;
import dev.reengineered.infrastructure.SqliteProgress;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;

public final class ArcadeApp extends Application {
    private static final PseudoClass COMPACT = PseudoClass.getPseudoClass("compact");
    private static final double COMPACT_HEIGHT = 640;
    private final VBox page = new VBox(18);
    private final RandomGenerator random = RandomGenerator.getDefault();
    private FileCatalog catalog;
    private SqliteProgress store;
    private Game game;
    private ScrollPane scroll;
    private Battle.View previousBattle;
    private BattleArena arena;
    private final VBox battleControls = new VBox(12);
    private VBox preparedResult;
    private String pilot;
    private Timeline wheel;
    private int slot;

    public static void main(String[] args) { launch(args); }

    @Override
    public void start(Stage stage) throws IOException {
        Path database = Path.of(System.getProperty("gaole.db",
                Path.of(System.getProperty("user.home"), ".gaole-reengineered", "progress.sqlite").toString()))
                .toAbsolutePath();
        Files.createDirectories(database.getParent());
        catalog = new FileCatalog();
        store = new SqliteProgress(database);

        page.setPadding(new Insets(24, 30, 32, 30));
        scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.viewportBoundsProperty().addListener((property, old, bounds) ->
                page.pseudoClassStateChanged(COMPACT, bounds.getHeight() < COMPACT_HEIGHT));
        var pixelFont = Objects.requireNonNull(getClass().getResource("/fonts/PixelifySans.ttf"));
        Font.loadFont(pixelFont.toExternalForm(), 24);
        var scene = new Scene(scroll, 900, 700);
        scene.getStylesheets().add(Objects.requireNonNull(getClass().getResource("/arcade.css")).toExternalForm());
        stage.setTitle("Ga-Olé Refacta");
        stage.setMinWidth(630);
        stage.setMinHeight(560);
        stage.setScene(scene);
        signIn();
        stage.show();
    }

    private void signIn() {
        reset("Ga-Olé Refacta", "Pilot registration");
        var input = new TextField(pilot == null ? "" : pilot);
        input.setPromptText("Pilot name");
        input.setMaxWidth(320);
        var enter = primary("Open hangar", () -> guarded(() -> {
            game = new Game(catalog, store, random, input.getText());
            pilot = input.getText().strip();
            hangar();
        }));
        enter.setDefaultButton(true);
        var fieldLabel = label("Pilot name", "eyebrow");
        fieldLabel.setLabelFor(input);
        var form = new VBox(12, fieldLabel, input, enter);
        form.setAlignment(Pos.CENTER_LEFT);
        page.getChildren().add(form);
    }

    private static Canvas creatureTile(Creature creature) {
        var canvas = new Canvas(101, 70);
        var g = canvas.getGraphicsContext2D();
        g.setFill(Color.BLACK);
        g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
        g.setStroke(Color.WHITE);
        g.strokeRect(0.5, 0.5, canvas.getWidth() - 1, canvas.getHeight() - 1);
        g.translate(51, 43);
        g.scale(0.5, 0.5);
        CreatureArt.draw(g, creature, false);
        return canvas;
    }

    private void hangar() {
        var progress = game.progress();
        var collection = game.collection();
        reset("Disc hangar", pilot + "  /  " + progress.plays() + " encounters  /  "
                + progress.catches() + " captures  /  " + collection.size() + " unique discs");
        var navigation = new HBox(17,
                button("Expeditions", () -> guarded(this::routes)),
                button("Field guide", () -> guarded(this::fieldGuide)),
                button("Challenges", () -> guarded(this::challenges)));
        navigation.getStyleClass().add("hangar-nav");
        page.getChildren().add(navigation);
        var checkpoint = game.savedCheckpoint();
        if (checkpoint != null) {
            page.getChildren().add(primary("Resume expedition", () -> guarded(this::resume)));
        }
        if (!progress.challenges().isEmpty()) {
            String titles = Arrays.stream(Expedition.Challenge.values()).filter(progress.challenges()::contains)
                    .map(challenge -> challenge.title).collect(Collectors.joining(" · "));
            page.getChildren().add(label("Titles earned · " + titles, "eyebrow"));
        }
        var section = label("Quick battle", "section-label");
        section.setMaxWidth(Double.MAX_VALUE);
        page.getChildren().add(section);

        for (Creature creature : collection) {
            var info = new VBox(5, label(creature.name(), "name"),
                    label(creature.element() + "  ·  " + stars(creature) + "  ·  ×"
                            + progress.discs().get(creature.id()), "copy"));
            var equip = primary("Equip & explore", () -> guarded(() -> {
                game.start(creature.id());
                newEncounter();
            }));
            var disc = new HBox(14, creatureTile(creature), info);
            disc.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(disc, Priority.ALWAYS);
            page.getChildren().add(panelRow(disc, equip));
        }
        page.getChildren().add(button("Switch pilot", this::signIn));
    }

    private void routes() {
        reset("Expeditions", pilot + "  /  Route board");
        boolean savedRun = game.savedCheckpoint() != null;
        if (savedRun) page.getChildren().add(primary("Resume expedition", () -> guarded(this::resume)));
        for (var option : game.routes()) {
            var route = option.route();
            String status = option.unlocked()
                    ? (option.medal() == null ? "Available" : "Best medal · " + option.medal().label)
                    : "Locked · Clear " + option.lockedBy();
            var state = label(status, "eyebrow");
            state.getStyleClass().add("route-state");
            if (!option.unlocked()) state.getStyleClass().add("route-state-locked");
            else if (option.medal() != null) state.getStyleClass().add("route-state-medal");
            var info = new VBox(4, label(route.name(), "name"),
                    label(route.description(), "copy"), state);
            HBox.setHgrow(info, Priority.ALWAYS);
            var select = primary("Choose route", () -> guarded(() -> loadout(route)));
            select.setDisable(savedRun || !option.unlocked());
            page.getChildren().add(panelRow(info, select));
        }
        page.getChildren().addAll(label(
                "Medals on a cleared run · Bronze for 0–1 captures · Silver for 2 · Gold for 3", "copy"),
                button("Return to hangar", () -> guarded(this::hangar)));
    }

    private void resume() {
        game.resumeExpedition();
        var run = game.expedition();
        reset("Expedition checkpoint", pilot + "  /  " + run.route().name());
        page.getChildren().add(label("Saved after stage " + run.stage() + " · " + run.captures()
                + " captures", "copy"));
        var actions = new VBox(10);
        interlude(actions, run.stage());
        page.getChildren().add(actions);
    }

    private void challenges() {
        var earned = game.progress().challenges();
        reset("Collection challenges", pilot + "  /  " + earned.size() + " titles earned");
        for (var challenge : Expedition.Challenge.values()) {
            var detail = new VBox(5, label(challenge.title, "name"), label(challenge.description, "copy"));
            HBox.setHgrow(detail, Priority.ALWAYS);
            page.getChildren().add(panelRow(detail, label(earned.contains(challenge) ? "Title earned" : "Title reward",
                    "eyebrow")));
        }
        page.getChildren().add(button("Return to hangar", () -> guarded(this::hangar)));
    }

    private void loadout(Expedition.Route route) {
        reset("Choose your team", pilot + "  /  " + route.name());
        var selected = new ArrayList<Game.TeamOption>();
        var choices = new ArrayList<CheckBox>();
        var order = label("", "eyebrow");
        var start = primary("Start expedition", () -> guarded(() -> {
            game.startExpedition(route.id(), selected.stream().map(option -> option.creature().id()).toList());
            newEncounter();
        }));

        page.getChildren().addAll(label("Pick three different discs. The first selected disc leads. "
                + "Team HP carries across all three encounters.", "copy"), order);
        for (var option : game.teamOptions()) {
            var creature = option.creature();
            var choice = new CheckBox(creature.name() + "  ·  " + creature.element() + "  ·  " + stars(creature)
                    + (option.loaner() ? "  ·  Expedition loaner" : ""));
            choice.getStyleClass().add("loadout-choice");
            choice.setWrapText(true);
            choice.setMaxWidth(Double.MAX_VALUE);
            choices.add(choice);
            choice.selectedProperty().addListener((property, old, checked) -> {
                if (checked) selected.add(option);
                else selected.remove(option);
                updateLoadout(selected, choices, order, start);
            });
            page.getChildren().add(choice);
        }
        updateLoadout(selected, choices, order, start);
        page.getChildren().add(new HBox(10, start, button("Back to routes", () -> guarded(this::routes))));
    }

    private static void updateLoadout(List<Game.TeamOption> selected, List<CheckBox> choices,
                                      Label order, Button start) {
        boolean full = selected.size() == Expedition.TEAM_SIZE;
        order.setText(selected.size() + "/" + Expedition.TEAM_SIZE + " selected"
                + (selected.isEmpty() ? "" : "  ·  " + String.join("  →  ",
                selected.stream().map(option -> option.creature().name()).toList())));
        start.setDisable(!full);
        choices.forEach(choice -> choice.setDisable(full && !choice.isSelected()));
    }

    private void fieldGuide() {
        var entries = game.fieldGuide();
        long discovered = entries.stream().filter(entry -> entry.creature() != null).count();
        reset("Field guide", pilot + "  /  " + discovered + " of " + entries.size() + " discovered");
        page.getChildren().add(button("Element matchups", this::elementChart));
        for (var entry : entries) {
            Creature creature = entry.creature();
            String title = creature == null ? "Undiscovered" : creature.name();
            String info = "★".repeat(entry.grade());
            if (creature != null) info = creature.element() + "  ·  " + info;
            String status = entry.copies() > 0 ? "Owned ×" + entry.copies() : creature == null ? "" : "Seen";
            var detail = new VBox(5, label(title, "name"), label(info, "copy"));
            HBox.setHgrow(detail, Priority.ALWAYS);
            page.getChildren().add(panelRow(detail, label(status, "eyebrow")));
        }
        page.getChildren().add(button("Return to hangar", () -> guarded(this::hangar)));
    }

    private void elementChart() {
        reset("Element matchups", "Field guide");
        var types = Arrays.stream(Element.values()).filter(element -> element != Element.NEUTRAL).toList();
        var chart = new GridPane();
        chart.setHgap(24);
        chart.setVgap(12);
        chart.getStyleClass().add("panel");
        chart.addRow(0, label("Element", "eyebrow"), label("Strong against · ×2", "eyebrow"),
                label("Weak to · Takes ×2", "eyebrow"));
        for (int i = 0; i < types.size(); i++) {
            var type = types.get(i);
            String strong = types.stream().filter(other -> type.against(other) > 1)
                    .map(ArcadeApp::elementName).collect(Collectors.joining(", "));
            String weak = types.stream().filter(other -> other.against(type) > 1)
                    .map(ArcadeApp::elementName).collect(Collectors.joining(", "));
            var name = label(elementName(type), "type-name");
            name.getStyleClass().add(type.name().toLowerCase(Locale.ROOT));
            chart.addRow(i + 1, name, label(strong, "copy"), label(weak, "copy"));
        }
        page.getChildren().addAll(chart,
                label("A resisted or same-element hit deals ×0.5. Other matchups and Neutral moves deal ×1.", "copy"),
                button("Back to field guide", () -> guarded(this::fieldGuide)));
    }

    private static String elementName(Element element) {
        String name = element.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static HBox panelRow(Node left, Node right) {
        var row = new HBox(16, left, right);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().addAll("panel", "record-row");
        return row;
    }

    private void newEncounter() {
        previousBattle = null;
        preparedResult = null;
        arena = new BattleArena();
        arena.prefHeightProperty().bind(Bindings.createDoubleBinding(
                () -> scroll.getViewportBounds().getHeight() < COMPACT_HEIGHT ? 192.0 : 253.0,
                scroll.viewportBoundsProperty()));
        battle();
    }

    private void battle() {
        var view = game.view();
        var run = game.expedition();
        var previous = previousBattle;
        double scrollPosition = previous == null ? 0 : scroll.getVvalue();
        previousBattle = view;
        String title = switch (view.phase()) {
            case CHOOSE_MOVE -> "Wild encounter";
            case ATTACK_ROULETTE -> "Attack roulette";
            case CAPTURE_ROULETTE -> "Capture roulette";
            case FINISHED -> switch (view.outcome()) {
                case CAUGHT -> "Disc acquired";
                case ESCAPED -> "Encounter escaped";
                case DEFEATED -> run == null ? "Disc defeated" : "Team defeated";
            };
        };
        String location = run == null ? "Field station" : run.route().name() + "  /  Encounter "
                + run.stage() + " of " + Expedition.STAGE_COUNT;
        reset(title, pilot + "  /  " + location);
        page.getStyleClass().add("battle-page");
        int oldAllyHp = previous != null && previous.activeDisc() == view.activeDisc()
                ? previous.allyHealth() : view.allyHealth();
        int oldWildHp = previous == null ? view.wildHealth() : previous.wildHealth();
        var ally = fighter("EQUIPPED", view.ally(), oldAllyHp, view.allyHealth(), view.allyShield(), view.allyBoost());
        var wild = fighter("WILD", view.wild(), oldWildHp, view.wildHealth(), view.wildShield(), view.wildBoost());
        if (view.wildCharging()) {
            wild.getChildren().add(label(view.wild().chargedMove().name() + " charging · Fires after your next attack",
                    "charge-alert"));
        }
        var roster = new VBox(9, ally, wild);
        roster.getStyleClass().add("field-notes");
        roster.setMinWidth(160);
        roster.setPrefWidth(215);
        roster.setMaxWidth(215);
        VBox.setMargin(wild, new Insets(0, 0, 0, 14));
        HBox.setHgrow(arena, Priority.ALWAYS);
        var field = new HBox(18, arena, roster);
        field.getStyleClass().add("battle-field");
        field.setAlignment(Pos.TOP_LEFT);
        var event = label(view.event(), "event");
        event.setMaxWidth(Double.MAX_VALUE);
        if (previous != null && (previous.phase() == Battle.Phase.ATTACK_ROULETTE
                || previous.phase() == Battle.Phase.CAPTURE_ROULETTE)) {
            event.getStyleClass().add("wheel-result");

        }
        arena.present(view);
        battleControls.getChildren().clear();
        page.getChildren().addAll(field, event, battleControls);
        if (run != null && view.phase() != Battle.Phase.FINISHED) showTeam(view);

        switch (view.phase()) {
            case CHOOSE_MOVE -> {
                var moves = new VBox(2);
                moves.getStyleClass().add("move-list");
                for (int i = 0; i < view.ally().moves().size(); i++) {
                    int index = i;
                    var move = view.ally().moves().get(i);
                    double edge = move.element().against(view.wild().element());
                    String effect = move.effect().description(move.amount());
                    String details = move.element() + " · " + move.power() + " power · ×" + edge
                            + (effect.isEmpty() ? "" : " · " + effect);
                    var command = button(move.name() + " · " + details, () -> {
                        game.chooseMove(index);
                        battle();
                    });
                    var detail = label(details, "move-details");
                    detail.setWrapText(false);
                    var moveTitle = label(move.name(), "move-title");
                    moveTitle.setWrapText(false);
                    command.setGraphic(new VBox(2, moveTitle, detail));
                    command.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
                    command.setMaxWidth(Double.MAX_VALUE);
                    moves.getChildren().add(command);
                }
                battleControls.getChildren().add(moves);
            }
            case ATTACK_ROULETTE -> {
                var options = Battle.Strike.values();
                spin(java.util.Arrays.stream(options)
                                .map(result -> result.label + " · ×" + result.multiplier() + " damage")
                                .toArray(String[]::new),
                        index -> game.strike(options[index]));
            }
            case CAPTURE_ROULETTE -> {
                var options = Battle.Capsule.values();
                spin(java.util.Arrays.stream(options).map(result -> result.label + " · "
                                + result.chancePercent(view.wild().grade()) + "%").toArray(String[]::new),
                        index -> game.capture(options[index]));
            }
            case FINISHED -> battleControls.getChildren().add(preparedResult);
        }
        scroll.setVvalue(scrollPosition);
    }

    private void showTeam(Battle.View view) {
        var row = new FlowPane(8, 8);
        var team = view.team();
        for (int i = 0; i < team.size(); i++) {
            int index = i;
            var disc = team.get(i);
            boolean active = i == view.activeDisc();
            String text = disc.creature().name() + " · " + disc.health() + "/" + disc.creature().maxHealth()
                    + (active ? " · Active" : disc.health() == 0 ? " · Down" : "");
            if (active || disc.health() == 0 || view.phase() != Battle.Phase.CHOOSE_MOVE) {
                row.getChildren().add(label(text, "team-chip"));
            } else {
                row.getChildren().add(button("Switch to " + text, () -> animate(() -> game.switchDisc(index))));
            }
        }
        battleControls.getChildren().add(row);
    }

    private void animate(Runnable command) {
        command.run();
        var resolved = game.view();
        if (resolved.phase() == Battle.Phase.FINISHED) preparedResult = prepareResult();
        battleControls.getChildren().setAll(button("Skip animation", arena::skip));
        arena.play(resolved.actions(), this::battle);
    }

    private VBox prepareResult() {
        var status = label("", "copy");
        var actions = new VBox(10);
        save(status, actions);
        return new VBox(10, status, actions);
    }

    private void save(Label status, VBox actions) {
        try {
            game.saveResult();
            var run = game.expedition();
            actions.getChildren().clear();
            if (run == null) {
                status.setText("Progress saved.");
            } else if (run.canContinue()) {
                status.setText("Checkpoint saved · " + run.captures() + " captured on this run.");
                interlude(actions, run.stage());
                return;
            } else {
                var result = run.result();
                String outcome = result.cleared() ? "Route cleared · " + result.medal().label + " medal earned."
                        : "Run ended · " + result.stagesCleared() + " of " + Expedition.STAGE_COUNT + " stages cleared.";
                status.setText(outcome + " " + result.captures() + " captured. Progress saved.");
            }
            actions.getChildren().add(button("Return to hangar", () -> guarded(this::hangar)));
        } catch (IllegalStateException error) {
            status.setText(error.getMessage());
            actions.getChildren().setAll(button("Retry save", () -> save(status, actions)));
        }
    }

    private void interlude(VBox actions, int stage) {
        if (stage == 1) {
            actions.getChildren().addAll(label(
                    "Rest heals standing discs by 25% of their max HP. The risky detour offers rarer opponents.",
                    "copy"), new HBox(10, button("Rest stop", () -> advance(Expedition.Path.REST)),
                    button("Risky detour", () -> advance(Expedition.Path.DETOUR))));
        } else {
            actions.getChildren().add(button("Continue expedition", () -> advance(null)));
        }
        actions.getChildren().add(button("Suspend run", () -> guarded(() -> {
            game.suspendExpedition();
            hangar();
        })));
    }

    private void advance(Expedition.Path path) {
        guarded(() -> {
            game.nextStage(path);
            newEncounter();
        });
    }

    private void spin(String[] options, IntConsumer resolve) {
        slot = random.nextInt(options.length);
        var strip = new FlowPane(8, 8);
        var cards = new ArrayList<Label>();
        for (String option : options) {
            var card = label(option, "wheel-slot");
            cards.add(card);
            strip.getChildren().add(card);
        }
        cards.get(slot).getStyleClass().add("wheel-active");
        wheel = new Timeline(new KeyFrame(Duration.millis(240), event -> {
            cards.get(slot).getStyleClass().remove("wheel-active");
            slot = (slot + 1) % options.length;
            cards.get(slot).getStyleClass().add("wheel-active");
        }));
        wheel.setCycleCount(Timeline.INDEFINITE);
        wheel.play();
        var stop = primary("Stop wheel", () -> {
            wheel.stop();
            int selectedSlot = slot;
            animate(() -> resolve.accept(selectedSlot));
        });
        stop.setDefaultButton(true);
        battleControls.getChildren().addAll(strip, stop);
    }

    private VBox fighter(String role, Creature creature, int oldHp, int hp, int shield, int boost) {
        var meter = healthMeter(oldHp, hp, creature.maxHealth());
        var number = label(hp + " / " + creature.maxHealth() + " HP", "copy");
        number.getStyleClass().add("health-value");
        var identity = label(role + " · " + creature.element() + " · " + stars(creature), "battle-identity");
        var box = new VBox(4, label(creature.name(), "name"), identity, number, meter);
        if (shield > 0 || boost > 0) {
            String tags = (shield > 0 ? "Shield " + shield : "")
                    + (shield > 0 && boost > 0 ? "  ·  " : "") + (boost > 0 ? "+" + boost + " power" : "");
            box.getChildren().add(label(tags, "eyebrow"));
        }
        box.getStyleClass().addAll("panel", "battle-hud", role.equals("WILD") ? "hud-wild" : "hud-player");
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private static HBox healthMeter(int oldHealth, int health, int maxHealth) {
        int segments = 10;
        var filled = PseudoClass.getPseudoClass("filled");
        var row = new HBox(3);
        row.setMouseTransparent(true);
        var displayedHealth = new SimpleIntegerProperty(oldHealth);
        for (int i = 0; i < segments; i++) {
            int threshold = i * maxHealth / segments;
            var pip = new Region();
            pip.getStyleClass().add("health-pip");
            pip.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(pip, Priority.ALWAYS);
            pip.pseudoClassStateChanged(filled, oldHealth > threshold);
            displayedHealth.addListener((property, previous, current) ->
                    pip.pseudoClassStateChanged(filled, current.intValue() > threshold));
            row.getChildren().add(pip);
        }
        if (oldHealth != health) {
            new Timeline(new KeyFrame(Duration.millis(240), new KeyValue(displayedHealth, health))).play();
        }
        return row;
    }

    private void reset(String title, String subtitle) {
        if (wheel != null) wheel.stop();
        page.getStyleClass().remove("battle-page");
        var context = label(subtitle, "section-bar");
        context.getStyleClass().add("eyebrow");
        var header = new VBox(2, label(title, "headline"), context);
        header.getStyleClass().add("masthead");
        page.getChildren().setAll(header);
        scroll.setVvalue(0);
        page.requestFocus();
    }

    private static String stars(Creature creature) { return "★".repeat(creature.grade()); }

    private static Label label(String text, String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        return label;
    }

    private static Button button(String text, Runnable action) {
        var button = new Button(text);
        button.setOnAction(event -> action.run());
        return button;
    }

    private static Button primary(String text, Runnable action) {
        var button = button(text, action);
        button.getStyleClass().add("primary");
        return button;
    }

    private static void guarded(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException error) {
            new Alert(Alert.AlertType.ERROR, error.getMessage()).showAndWait();
        }
    }

    @Override
    public void stop() {
        if (wheel != null) wheel.stop();
    }
}
