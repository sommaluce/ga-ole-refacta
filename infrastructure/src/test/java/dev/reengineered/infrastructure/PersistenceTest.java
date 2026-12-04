package dev.reengineered.infrastructure;

import dev.reengineered.application.Game;
import dev.reengineered.domain.Battle;
import dev.reengineered.domain.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.*;

class PersistenceTest {
    @TempDir Path directory;

    @Test
    void capturePersistsAcrossSessionsAndCanBeEquipped() {
        var file = directory.resolve("campaign.sqlite");
        var catalog = new FileCatalog();
        var game = new Game(catalog, new SqliteProgress(file), rolls(12, 0), "Ada");
        assertThrows(IllegalArgumentException.class, () -> game.start("mossmote"));
        assertEquals("mossmote", game.start("cinderkit").wild().id());
        assertThrows(IllegalStateException.class, () -> game.start("cinderkit"));
        game.chooseMove(0);
        game.strike(Battle.Strike.CRITICAL);
        game.capture(Battle.Capsule.AURORA);
        game.saveResult();
        game.saveResult();

        var reopened = new Game(catalog, new SqliteProgress(file), rolls(92), "Ada");
        assertEquals(new Game.Progress(1, 1, Map.of("cinderkit", 1, "mossmote", 1), Set.of("mossmote"), Map.of()), reopened.progress());
        assertEquals(2, reopened.collection().size());
        var next = reopened.start("mossmote");
        assertEquals("mossmote", next.ally().id());
        assertEquals("astralray", next.wild().id());
        assertEquals(5, next.wild().grade());
    }

    @Test
    void duplicateEncounterIsIdempotentAndPlayersAreIsolated() {
        var store = new SqliteProgress(directory.resolve("results.sqlite"));
        store.open("Ada", "cinderkit");
        var first = UUID.randomUUID();
        store.record("Ada", first, Battle.Outcome.CAUGHT, "cinderkit");
        store.record("Ada", first, Battle.Outcome.CAUGHT, "cinderkit");
        store.record("Ada", UUID.randomUUID(), Battle.Outcome.ESCAPED, "astralray");
        assertEquals(new Game.Progress(2, 1, Map.of("cinderkit", 2), Set.of("cinderkit", "astralray"), Map.of()), store.open("Ada", "cinderkit"));
        assertEquals(new Game.Progress(0, 0, Map.of("cinderkit", 1), Set.of(), Map.of()), store.open("Grace", "cinderkit"));
    }

    @Test
    void encounterWeightsRespectCatalogBoundaries() {
        var catalog = new FileCatalog();
        assertEquals("cinderkit", catalog.encounter(rolls(11)).id());
        assertEquals("mossmote", catalog.encounter(rolls(12)).id());
        assertEquals("orchidra", catalog.encounter(rolls(91)).id());
        assertEquals("astralray", catalog.encounter(rolls(94)).id());
    }

    @Test
    void newElementsAppearInBothModesAndCapturedDiscsCanCounterOtherNewElements() {
        var file = directory.resolve("elements.sqlite");
        var catalog = new FileCatalog();
        assertEquals("voltrill", catalog.encounter(rolls(109)).id());
        assertEquals("slatehorn", catalog.encounter(rolls(127)).id());
        assertEquals("gustwing", catalog.routes().get(0).stages().get(0).select(rolls(5)));
        assertEquals("voltrill", catalog.routes().get(1).stages().get(1).select(rolls(5)));
        assertEquals("slatehorn", catalog.routes().get(2).stages().get(0).select(rolls(4)));

        var game = new Game(catalog, new SqliteProgress(file), rolls(95, 0), "Ada");
        assertEquals(Element.GALE, game.start("cinderkit").wild().element());
        game.chooseMove(0);
        game.strike(Battle.Strike.CRITICAL);
        game.capture(Battle.Capsule.AURORA);
        game.saveResult();

        var reopened = new Game(catalog, new SqliteProgress(file), rolls(120), "Ada");
        assertEquals(1, reopened.progress().discs().get("gustwing"));
        var next = reopened.start("gustwing");
        assertEquals(Element.STONE, next.wild().element());
        assertEquals(2, next.ally().moves().getFirst().element().against(next.wild().element()));
    }

    private static RandomGenerator rolls(int... results) {
        return new RandomGenerator() {
            private int index;
            @Override public long nextLong() { throw new AssertionError("Unexpected random call"); }
            @Override public int nextInt(int bound) {
                int roll = results[index++];
                if (roll < 0 || roll >= bound) throw new AssertionError("Invalid scripted roll");
                return roll;
            }
        };
    }
}
