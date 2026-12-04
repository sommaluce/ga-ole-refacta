package dev.reengineered.infrastructure;

import dev.reengineered.application.Expedition;
import dev.reengineered.application.Game;
import dev.reengineered.domain.Battle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static dev.reengineered.domain.Battle.Capsule.AURORA;
import static dev.reengineered.domain.Battle.Outcome.*;
import static dev.reengineered.domain.Battle.Strike.CRITICAL;
import static org.junit.jupiter.api.Assertions.*;

class ExpeditionTest {
    private static final List<String> TEAM = List.of("cinderkit", "mossmote", "reeflet");
    @TempDir Path directory;

    @Test
    void expeditionCarriesHealthAndPersistsUnlocksMedalsAndOwnedDiscs() {
        var file = directory.resolve("routes.sqlite");
        var catalog = new FileCatalog();
        var game = game(file, 0);
        assertEquals(List.of(false, true, true), game.teamOptions().stream().map(Game.TeamOption::loaner).toList());
        assertThrows(IllegalArgumentException.class, () -> game.startExpedition("astral", TEAM));
        assertThrows(IllegalArgumentException.class, () ->
                game.startExpedition("bramble", List.of("cinderkit", "cinderkit", "reeflet")));
        assertThrows(IllegalArgumentException.class, () -> game.start("reeflet"));

        assertEquals("mossmote", game.startExpedition("bramble", TEAM).wild().id());
        defeatAndCapture(game);
        assertThrows(IllegalStateException.class, game::nextStage);
        game.saveResult();
        game.saveResult();
        assertEquals("reeflet", game.nextStage(Expedition.Path.REST).wild().id());
        assertThrows(IllegalStateException.class, () -> game.start("cinderkit"));

        game.switchDisc(1);
        defeatAndCapture(game);
        int remaining = game.view().allyHealth();
        assertTrue(remaining > 0 && remaining < game.view().ally().maxHealth());
        game.saveResult();
        var finale = game.nextStage();
        assertEquals("orchidra", finale.wild().id());
        assertEquals(remaining, finale.team().get(1).health());
        assertEquals(1, finale.activeDisc());
        game.switchDisc(0);
        defeatAndCapture(game);
        game.saveResult();
        game.saveResult();
        assertEquals(Expedition.Medal.GOLD, game.expedition().result().medal());
        assertThrows(IllegalStateException.class, game::nextStage);

        var reopened = game(file, 0);
        assertEquals(new Game.Progress(3, 3, Map.of("cinderkit", 1, "mossmote", 1, "reeflet", 1, "orchidra", 1),
                Set.of("mossmote", "reeflet", "orchidra"), Map.of("bramble", Expedition.Medal.GOLD),
                Set.of(Expedition.Challenge.CLEAN_CAPTURE)),
                reopened.progress());
        assertEquals(List.of(true, true, false), reopened.routes().stream().map(Game.RouteOption::unlocked).toList());
        assertEquals(4, reopened.fieldGuide().stream().filter(entry -> entry.creature() != null).count());
        assertEquals("reeflet", reopened.startExpedition("cinder", TEAM).wild().id());
        reopened.switchDisc(1);
        defeatAndCapture(reopened);
        reopened.saveResult();
        assertEquals("mossmote", reopened.nextStage(Expedition.Path.REST).wild().id());
        reopened.switchDisc(0);
        defeatAndCapture(reopened);
        reopened.saveResult();
        assertEquals("kilnback", reopened.nextStage().wild().id());
        reopened.switchDisc(2);
        defeatAndCapture(reopened);
        reopened.saveResult();

        assertEquals(List.of(true, true, true), reopened.routes().stream().map(Game.RouteOption::unlocked).toList());
        assertEquals("kilnback", reopened.startExpedition("astral", TEAM).wild().id());
        reopened.switchDisc(2);
        defeatAndCapture(reopened);
        reopened.saveResult();
        assertEquals("orchidra", reopened.nextStage(Expedition.Path.REST).wild().id());
        reopened.switchDisc(0);
        defeatAndCapture(reopened);
        reopened.saveResult();
        assertEquals("astralray", reopened.nextStage().wild().id());
        reopened.switchDisc(1);
        defeatAndCapture(reopened);
        reopened.saveResult();
        assertEquals(Expedition.Medal.GOLD, reopened.expedition().result().medal());
        assertEquals(1, reopened.progress().discs().get("astralray"));

        var rival = new Game(catalog, new SqliteProgress(file), rolls(0), "Other pilot");
        assertEquals(List.of(true, false, false), rival.routes().stream().map(Game.RouteOption::unlocked).toList());
    }

    @Test
    void escapesStillCountAsStageClearsAndEarnBronzeWithoutCaptures() {
        var file = directory.resolve("escape.sqlite");
        var game = game(file, 99);
        game.startExpedition("bramble", TEAM);
        defeatAndCapture(game);
        assertEquals(ESCAPED, game.view().outcome());
        game.saveResult();
        assertTrue(game.expedition().canContinue());
        assertEquals(1, game(file, 0).fieldGuide().stream()
                .filter(entry -> entry.creature() != null && entry.copies() == 0).count());

        assertFalse(game(file, 0).routes().get(1).unlocked());
        game.nextStage(Expedition.Path.REST);
        game.switchDisc(1);
        defeatAndCapture(game);
        game.saveResult();
        game.nextStage();
        game.switchDisc(0);
        defeatAndCapture(game);
        game.saveResult();
        assertEquals(Expedition.Medal.BRONZE, game(file, 0).progress().medals().get("bramble"));
        assertTrue(game(file, 0).progress().challenges().isEmpty());
    }

    @Test
    void previousSaveSchemaOpensAndAllowsCheckpoints() throws Exception {
        var file = directory.resolve("legacy.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             var sql = connection.createStatement()) {
            sql.executeUpdate("CREATE TABLE profiles(name TEXT PRIMARY KEY, plays INTEGER, catches INTEGER)");
            sql.executeUpdate("""
                    CREATE TABLE discs(player TEXT REFERENCES profiles(name), creature TEXT,
                        quantity INTEGER NOT NULL, PRIMARY KEY(player, creature))
                    """);
            sql.executeUpdate("""
                    CREATE TABLE encounters(id TEXT PRIMARY KEY, player TEXT REFERENCES profiles(name),
                        outcome TEXT NOT NULL, wild TEXT NOT NULL)
                    """);
            sql.executeUpdate("INSERT INTO profiles VALUES ('Ada', 1, 0)");
            sql.executeUpdate("INSERT INTO discs VALUES ('Ada', 'cinderkit', 1)");
            sql.executeUpdate("INSERT INTO encounters VALUES ('old', 'Ada', 'ESCAPED', 'mossmote')");
        }

        var store = new SqliteProgress(file);
        var progress = store.open("Ada", "cinderkit");
        assertEquals(1, progress.plays());
        assertEquals(Set.of("mossmote"), progress.seen());
        assertTrue(progress.medals().isEmpty());
        assertNull(store.checkpoint("Ada"));
        var migrated = game(file, 0);
        migrated.startExpedition("bramble", TEAM);
        defeatAndCapture(migrated);
        migrated.saveResult();
        assertEquals(1, store.checkpoint("Ada").stagesCleared());
        assertEquals(2, store.open("Ada", "cinderkit").plays());
    }

    @Test
    void checkpointReopensWithHpAndConcurrentStageDoesNotDuplicateProgress() {
        var file = directory.resolve("checkpoint.sqlite");
        var first = game(file, 0);
        first.startExpedition("bramble", TEAM);
        first.chooseMove(1);
        first.strike(CRITICAL);
        defeatAndCapture(first);
        int damaged = first.view().allyHealth();
        assertTrue(damaged < 95);
        first.saveResult();
        var checkpoint = first.savedCheckpoint();
        first.saveResult();
        assertEquals(checkpoint, first.savedCheckpoint());
        first.suspendExpedition();

        var rest = game(file, 0);
        var detour = game(file, 0);
        assertEquals(damaged, rest.savedCheckpoint().team().getFirst().hp());
        assertThrows(IllegalStateException.class, () -> rest.startExpedition("bramble", TEAM));
        rest.resumeExpedition();
        detour.resumeExpedition();
        assertThrows(IllegalArgumentException.class, rest::nextStage);
        var healed = rest.nextStage(Expedition.Path.REST);
        assertEquals(95, healed.allyHealth());
        assertEquals("reeflet", healed.wild().id());
        var risk = detour.nextStage(Expedition.Path.DETOUR);
        assertEquals(damaged, risk.allyHealth());
        assertEquals("fernshell", risk.wild().id());
        rest.switchDisc(1);
        defeatAndCapture(rest);
        rest.saveResult();
        defeatAndCapture(detour);
        assertThrows(IllegalStateException.class, detour::saveResult);
        assertEquals(2, rest.progress().catches());
        assertFalse(rest.progress().discs().containsKey("fernshell"));

        var finale = game(file, 0);
        assertEquals(2, finale.savedCheckpoint().stagesCleared());
        finale.resumeExpedition();
        assertThrows(IllegalArgumentException.class, () -> finale.nextStage(Expedition.Path.REST));
        assertEquals("orchidra", finale.nextStage().wild().id());
        finale.switchDisc(0);
        defeatAndCapture(finale);
        finale.saveResult();
        assertNull(finale.savedCheckpoint());
        assertEquals(Set.of(Expedition.Challenge.CLEAN_CAPTURE), finale.progress().challenges());
    }

    @Test
    void teamDefeatClosesCheckpointWithoutAwardingAnUnlock() {
        var file = directory.resolve("defeat.sqlite");
        var game = game(file, 0);
        var run = UUID.randomUUID();
        var checkpoint = new Expedition.Checkpoint(run, "bramble", 1, 0, 0,
                List.of(new Expedition.Slot("cinderkit", 1), new Expedition.Slot("mossmote", 0),
                        new Expedition.Slot("reeflet", 0)));
        new SqliteProgress(file).record("Ada", UUID.randomUUID(), ESCAPED, "mossmote",
                new Expedition.StageSave(run, 0, checkpoint, null, Set.of()));

        game.resumeExpedition();
        assertEquals("fernshell", game.nextStage(Expedition.Path.DETOUR).wild().id());
        game.chooseMove(0);
        game.strike(Battle.Strike.SOLID);
        assertEquals(DEFEATED, game.view().outcome());
        game.saveResult();
        assertNull(game.savedCheckpoint());
        assertEquals(1, game.expedition().result().stagesCleared());
        assertFalse(game.routes().get(1).unlocked());
        assertTrue(game.progress().challenges().isEmpty());
    }

    @Test
    void allBloomClearEarnsPersistentTitle() {
        var file = directory.resolve("titles.sqlite");
        var game = game(file, 0);
        var store = new SqliteProgress(file);
        store.record("Ada", UUID.randomUUID(), CAUGHT, "orchidra");
        store.record("Ada", UUID.randomUUID(), CAUGHT, "fernshell");
        game.startExpedition("bramble", List.of("orchidra", "mossmote", "fernshell"));
        defeatAndCapture(game, 1);
        game.saveResult();
        game.nextStage(Expedition.Path.REST);
        defeatAndCapture(game);
        game.saveResult();
        game.nextStage();
        defeatAndCapture(game, 1);
        game.saveResult();
        assertEquals(Set.of(Expedition.Challenge.BLOOM_VANGUARD, Expedition.Challenge.CLEAN_CAPTURE),
                game(file, 0).progress().challenges());
    }

    private static Game game(Path file, int captureRoll) {
        return new Game(new FileCatalog(), new SqliteProgress(file), rolls(captureRoll), "Ada");
    }

    private static RandomGenerator rolls(int captureRoll) {
        return new RandomGenerator() {
            @Override public long nextLong() { throw new AssertionError("Unexpected random call"); }
            @Override public int nextInt(int bound) { return bound == 100 ? captureRoll : 0; }
        };
    }

    private static void defeatAndCapture(Game game) { defeatAndCapture(game, 0); }

    private static void defeatAndCapture(Game game, int move) {
        for (int i = 0; i < 4 && game.view().phase() == Battle.Phase.CHOOSE_MOVE; i++) {
            game.chooseMove(move);
            game.strike(CRITICAL);
        }
        assertEquals(Battle.Phase.CAPTURE_ROULETTE, game.view().phase());
        game.capture(AURORA);
    }
}
