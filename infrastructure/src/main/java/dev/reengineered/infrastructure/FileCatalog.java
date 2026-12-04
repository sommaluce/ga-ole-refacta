package dev.reengineered.infrastructure;

import dev.reengineered.application.Expedition;
import dev.reengineered.application.Game;
import dev.reengineered.domain.Creature;
import dev.reengineered.domain.Element;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

public final class FileCatalog implements Game.Catalog {
    private record Entry(Creature creature, int weight) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Expedition.Route> routes = new LinkedHashMap<>();
    private int totalWeight;

    public FileCatalog() {
        read("/creatures.txt", this::addCreature);
        if (totalWeight <= 0) throw new IllegalArgumentException("Catalog has no encounters");
        read("/routes.txt", this::addRoute);
        if (routes.isEmpty()) throw new IllegalArgumentException("Catalog has no expedition routes");
    }

    private static void read(String path, Consumer<String> add) {
        var stream = Objects.requireNonNull(FileCatalog.class.getResourceAsStream(path), "Missing " + path);
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            int number = 0;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isBlank() || line.startsWith("#")) continue;
                try {
                    add.accept(line);
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException("Invalid row " + number + " in " + path, e);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + path, e);
        }
    }

    private void addCreature(String line) {
        String[] fields = line.split("\\|", -1);
        if (fields.length != 7 && fields.length != 8) {
            throw new IllegalArgumentException("Expected seven creature fields and an optional charged move");
        }
        var moves = Arrays.stream(fields[6].split(";", -1)).map(FileCatalog::parseMove).toList();
        var creature = new Creature(fields[0], fields[1], Element.valueOf(fields[2]),
                Integer.parseInt(fields[3]), Integer.parseInt(fields[4]), moves,
                fields.length == 8 ? parseMove(fields[7]) : null);
        int weight = Integer.parseInt(fields[5]);
        if (weight < 0 || entries.putIfAbsent(creature.id(), new Entry(creature, weight)) != null) {
            throw new IllegalArgumentException("Negative weight or duplicate creature ID");
        }
        totalWeight = Math.addExact(totalWeight, weight);
    }

    private static Creature.Move parseMove(String move) {
        String[] parts = move.split(":", -1);
        if (parts.length != 3 && parts.length != 5) {
            throw new IllegalArgumentException("Expected three or five move fields");
        }
        String name = parts[0];
        Element element = Element.valueOf(parts[1]);
        int power = Integer.parseInt(parts[2]);
        return parts.length == 3 ? new Creature.Move(name, element, power)
                : new Creature.Move(name, element, power, Creature.Effect.valueOf(parts[3]),
                        Integer.parseInt(parts[4]));
    }

    private void addRoute(String line) {
        String[] fields = line.split("\\|", -1);
        if (fields.length != 5) throw new IllegalArgumentException("Expected five route fields");
        var pools = Arrays.stream(fields[3].split(";", -1)).map(this::parsePool).toList();
        var route = new Expedition.Route(fields[0], fields[1], fields[2], pools, parsePool(fields[4]));
        if (routes.putIfAbsent(route.id(), route) != null) {
            throw new IllegalArgumentException("Duplicate route ID");
        }
    }

    private Expedition.EncounterPool parsePool(String pool) {
        return new Expedition.EncounterPool(Arrays.stream(pool.split(",", -1)).map(entry -> {
            String[] parts = entry.split(":", -1);
            if (parts.length != 2) throw new IllegalArgumentException("Expected a creature ID and weight");
            byId(parts[0]);
            return new Expedition.WeightedCreature(parts[0], Integer.parseInt(parts[1]));
        }).toList());
    }

    @Override
    public Creature byId(String id) {
        var entry = entries.get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown creature " + id);
        return entry.creature();
    }

    @Override
    public List<Creature> creatures() { return entries.values().stream().map(Entry::creature).toList(); }

    @Override
    public List<Expedition.Route> routes() { return List.copyOf(routes.values()); }

    @Override
    public Creature encounter(RandomGenerator random) {
        int ticket = random.nextInt(totalWeight);
        for (Entry entry : entries.values()) {
            ticket -= entry.weight();
            if (ticket < 0) return entry.creature();
        }
        throw new AssertionError("Encounter weights do not match their total");
    }
}
