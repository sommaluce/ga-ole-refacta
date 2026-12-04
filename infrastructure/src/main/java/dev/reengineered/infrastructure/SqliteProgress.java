package dev.reengineered.infrastructure;

import dev.reengineered.application.Expedition;
import dev.reengineered.application.Game;
import dev.reengineered.domain.Battle;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

public final class SqliteProgress implements Game.ProgressStore {
    private final String url;

    public SqliteProgress(Path file) {
        url = "jdbc:sqlite:" + file.toAbsolutePath();
        transact(connection -> {
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS profiles (
                            name TEXT PRIMARY KEY, plays INTEGER NOT NULL DEFAULT 0,
                            catches INTEGER NOT NULL DEFAULT 0
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS discs (
                            player TEXT REFERENCES profiles(name), creature TEXT,
                            quantity INTEGER NOT NULL CHECK(quantity > 0),
                            PRIMARY KEY (player, creature)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS encounters (
                            id TEXT PRIMARY KEY, player TEXT REFERENCES profiles(name),
                            outcome TEXT NOT NULL, wild TEXT NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS expedition_runs (
                            id TEXT PRIMARY KEY, player TEXT NOT NULL REFERENCES profiles(name),
                            route TEXT NOT NULL, stages_cleared INTEGER NOT NULL, captures INTEGER NOT NULL,
                            final_encounter TEXT NOT NULL UNIQUE REFERENCES encounters(id),
                            CHECK(stages_cleared BETWEEN 0 AND 3 AND captures BETWEEN 0 AND stages_cleared)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS expedition_checkpoints (
                            player TEXT PRIMARY KEY REFERENCES profiles(name), run_id TEXT NOT NULL,
                            route TEXT NOT NULL, stages_cleared INTEGER NOT NULL, captures INTEGER NOT NULL,
                            active_disc INTEGER NOT NULL
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS checkpoint_discs (
                            player TEXT NOT NULL REFERENCES expedition_checkpoints(player) ON DELETE CASCADE,
                            slot INTEGER NOT NULL, disc TEXT NOT NULL, hp INTEGER NOT NULL,
                            PRIMARY KEY(player, slot)
                        )
                        """);
                statement.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS earned_challenges (
                            player TEXT NOT NULL REFERENCES profiles(name), challenge TEXT NOT NULL,
                            encounter TEXT NOT NULL REFERENCES encounters(id),
                            PRIMARY KEY(player, challenge)
                        )
                        """);
                statement.executeUpdate("CREATE INDEX IF NOT EXISTS encounters_player ON encounters(player, wild)");
                statement.executeUpdate("""
                        CREATE INDEX IF NOT EXISTS expedition_runs_player ON expedition_runs(player, route)
                        """);
            }
            return null;
        });
    }

    @Override
    public Game.Progress open(String player, String starter) {
        return transact(connection -> {
            if (update(connection, "INSERT OR IGNORE INTO profiles(name) VALUES(?)", player) == 1) {
                addDisc(connection, player, starter);
            }
            var discs = new HashMap<String, Integer>();
            try (var query = connection.prepareStatement("SELECT creature, quantity FROM discs WHERE player=?")) {
                query.setString(1, player);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) discs.put(rows.getString(1), rows.getInt(2));
                }
            }
            var seen = new HashSet<String>();
            try (var query = connection.prepareStatement("SELECT DISTINCT wild FROM encounters WHERE player=?")) {
                query.setString(1, player);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) seen.add(rows.getString(1));
                }
            }
            var medals = new HashMap<String, Expedition.Medal>();
            try (var query = connection.prepareStatement("""
                    SELECT route, MAX(captures) FROM expedition_runs
                    WHERE player=? AND stages_cleared=? GROUP BY route
                    """)) {
                query.setString(1, player);
                query.setInt(2, Expedition.STAGE_COUNT);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) medals.put(rows.getString(1), Expedition.Medal.forCaptures(rows.getInt(2)));
                }
            }
            var challenges = new HashSet<Expedition.Challenge>();
            try (var query = connection.prepareStatement("SELECT challenge FROM earned_challenges WHERE player=?")) {
                query.setString(1, player);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) challenges.add(Expedition.Challenge.valueOf(rows.getString(1)));
                }
            }
            try (var query = connection.prepareStatement("SELECT plays, catches FROM profiles WHERE name=?")) {
                query.setString(1, player);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw new SQLException("Profile missing");
                    return new Game.Progress(rows.getInt(1), rows.getInt(2), discs, seen, medals, challenges);
                }
            }
        });
    }

    @Override
    public void record(String player, UUID encounter, Battle.Outcome outcome, String wild,
                       Expedition.StageSave stage) {
        transact(connection -> {
            int inserted = update(connection, """
                    INSERT INTO encounters(id, player, outcome, wild) VALUES(?, ?, ?, ?)
                    ON CONFLICT(id) DO NOTHING
                    """, encounter.toString(), player, outcome.name(), wild);
            if (inserted == 1) {
                boolean caught = outcome == Battle.Outcome.CAUGHT;
                update(connection, "UPDATE profiles SET plays=plays+1, catches=catches+? WHERE name=?",
                        caught ? 1 : 0, player);
                if (caught) addDisc(connection, player, wild);
                if (stage != null) saveStage(connection, player, encounter, stage);
            }
            return null;
        });
    }

    @Override
    public Expedition.Checkpoint checkpoint(String player) {
        return transact(connection -> {
            try (var query = connection.prepareStatement("""
                    SELECT run_id, route, stages_cleared, captures, active_disc
                    FROM expedition_checkpoints WHERE player=?
                    """)) {
                query.setString(1, player);
                try (var row = query.executeQuery()) {
                    if (!row.next()) return null;
                    var team = new ArrayList<Expedition.Slot>();
                    try (var discs = connection.prepareStatement("""
                            SELECT disc, hp FROM checkpoint_discs WHERE player=? ORDER BY slot
                            """)) {
                        discs.setString(1, player);
                        try (var entries = discs.executeQuery()) {
                            while (entries.next()) team.add(new Expedition.Slot(entries.getString(1), entries.getInt(2)));
                        }
                    }
                    return new Expedition.Checkpoint(UUID.fromString(row.getString(1)), row.getString(2),
                            row.getInt(3), row.getInt(4), row.getInt(5), team);
                }
            }
        });
    }

    private static void saveStage(Connection connection, String player, UUID encounter,
                                  Expedition.StageSave stage) throws SQLException {
        if (stage.previousStages() > 0) {
            int removed = update(connection, """
                    DELETE FROM expedition_checkpoints WHERE player=? AND run_id=? AND stages_cleared=?
                    """, player, stage.id().toString(), stage.previousStages());
            if (removed != 1) throw new IllegalStateException("This expedition has advanced in another session.");
        } else {
            try (var query = connection.prepareStatement("SELECT 1 FROM expedition_checkpoints WHERE player=?")) {
                query.setString(1, player);
                try (var row = query.executeQuery()) {
                    if (row.next()) throw new IllegalStateException("This pilot already has a saved expedition.");
                }
            }
        }
        var checkpoint = stage.checkpoint();
        if (checkpoint != null) {
            update(connection, """
                    INSERT INTO expedition_checkpoints(player, run_id, route, stages_cleared, captures, active_disc)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, player, checkpoint.id().toString(), checkpoint.routeId(), checkpoint.stagesCleared(),
                    checkpoint.captures(), checkpoint.activeDisc());
            for (int i = 0; i < checkpoint.team().size(); i++) {
                var slot = checkpoint.team().get(i);
                update(connection, "INSERT INTO checkpoint_discs(player, slot, disc, hp) VALUES (?, ?, ?, ?)",
                        player, i, slot.discId(), slot.hp());
            }
        }
        var run = stage.result();
        if (run != null) {
            update(connection, """
                    INSERT INTO expedition_runs(id, player, route, stages_cleared, captures, final_encounter)
                    VALUES(?, ?, ?, ?, ?, ?)
                    """, run.id().toString(), player, run.routeId(), run.stagesCleared(),
                    run.captures(), encounter.toString());
        }
        for (var award : stage.awards()) {
            update(connection, """
                    INSERT INTO earned_challenges(player, challenge, encounter) VALUES (?, ?, ?)
                    ON CONFLICT(player, challenge) DO NOTHING
                    """, player, award.name(), encounter.toString());
        }
    }

    private static void addDisc(Connection connection, String player, String creature) throws SQLException {
        update(connection, """
                INSERT INTO discs(player, creature, quantity) VALUES(?, ?, 1)
                ON CONFLICT(player, creature) DO UPDATE SET quantity=quantity+1
                """, player, creature);
    }

    private static int update(Connection connection, String sql, Object... args) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement.executeUpdate();
        }
    }

    private <T> T transact(Transaction<T> operation) {
        try (var connection = DriverManager.getConnection(url)) {
            try (var statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys=ON");
                statement.execute("PRAGMA busy_timeout=1500");
            }
            connection.setAutoCommit(false);
            try {
                T result = operation.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not write or read pilot progress.", e);
        }
    }

    @FunctionalInterface
    private interface Transaction<T> {
        T run(Connection connection) throws SQLException;
    }
}
