package dev.reengineered.application;

import dev.reengineered.domain.Battle;
import dev.reengineered.domain.Element;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class Expedition {
    public static final int TEAM_SIZE = 3;
    public static final int STAGE_COUNT = 3;

    public enum Medal {
        BRONZE("Bronze"), SILVER("Silver"), GOLD("Gold");
        public final String label;
        Medal(String label) { this.label = label; }

        public static Medal forCaptures(int captures) {
            return switch (captures) {
                case 2 -> SILVER;
                case 3 -> GOLD;
                default -> BRONZE;
            };
        }
    }

    public enum Path { REST, DETOUR }

    public enum Challenge {
        BLOOM_VANGUARD("Bloom Vanguard", "Clear any route with three Bloom discs."),
        CLEAN_CAPTURE("Clean Capture", "Catch a route boss with all three discs still standing.");

        public final String title;
        public final String description;
        Challenge(String title, String description) {
            this.title = title;
            this.description = description;
        }
    }

    public record Route(String id, String name, String description, List<EncounterPool> stages, EncounterPool detour) {
        public Route {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
            Objects.requireNonNull(description);
            stages = List.copyOf(stages);
            Objects.requireNonNull(detour);
            if (id.isBlank() || name.isBlank() || stages.size() != STAGE_COUNT
                    || stages.getLast().creatures().size() != 1) {
                throw new IllegalArgumentException("A route needs three stages and a fixed finale");
            }
        }
    }

    public record EncounterPool(List<WeightedCreature> creatures) {
        public EncounterPool {
            creatures = List.copyOf(creatures);
            if (creatures.isEmpty()) throw new IllegalArgumentException("A stage needs at least one creature");
        }

        public String select(RandomGenerator random) {
            if (creatures.size() == 1) return creatures.getFirst().id();
            int total = creatures.stream().mapToInt(WeightedCreature::weight).reduce(0, Math::addExact);
            int ticket = random.nextInt(total);
            for (var creature : creatures) {
                ticket -= creature.weight();
                if (ticket < 0) return creature.id();
            }
            throw new AssertionError("Encounter weights do not match their total");
        }
    }

    public record WeightedCreature(String id, int weight) {
        public WeightedCreature {
            Objects.requireNonNull(id);
            if (id.isBlank() || weight < 1) throw new IllegalArgumentException("Invalid route encounter");
        }
    }

    public record Result(UUID id, String routeId, int stagesCleared, int captures) {
        public Result {
            Objects.requireNonNull(id);
            Objects.requireNonNull(routeId);
            if (stagesCleared < 0 || stagesCleared > STAGE_COUNT || captures < 0 || captures > stagesCleared) {
                throw new IllegalArgumentException("Invalid expedition result");
            }
        }

        public boolean cleared() { return stagesCleared == STAGE_COUNT; }
        public Medal medal() { return cleared() ? Medal.forCaptures(captures) : null; }
    }

    public record Slot(String discId, int hp) {
        public Slot {
            Objects.requireNonNull(discId);
            if (discId.isBlank() || hp < 0) throw new IllegalArgumentException("Invalid disc checkpoint");
        }
    }

    public record Checkpoint(UUID id, String routeId, int stagesCleared, int captures,
                             int activeDisc, List<Slot> team) {
        public Checkpoint {
            Objects.requireNonNull(id);
            Objects.requireNonNull(routeId);
            team = List.copyOf(team);
            if (stagesCleared < 1 || stagesCleared >= STAGE_COUNT || captures < 0 || captures > stagesCleared
                    || team.size() != TEAM_SIZE || activeDisc < 0 || activeDisc >= TEAM_SIZE
                    || team.get(activeDisc).hp() <= 0) {
                throw new IllegalArgumentException("Invalid expedition checkpoint");
            }
        }

        public boolean choosePath() { return stagesCleared == 1; }
    }

    public record StageSave(UUID id, int previousStages, Checkpoint checkpoint, Result result,
                            Set<Challenge> awards) {
        public StageSave {
            Objects.requireNonNull(id);
            awards = Set.copyOf(awards);
            if (previousStages < 0 || previousStages >= STAGE_COUNT || (checkpoint == null) == (result == null)) {
                throw new IllegalArgumentException("A stage save needs one checkpoint or terminal result");
            }
            if (checkpoint != null && (!id.equals(checkpoint.id()) || checkpoint.stagesCleared() != previousStages + 1
                    || !awards.isEmpty())) {
                throw new IllegalArgumentException("Checkpoint does not match the stage");
            }
            if (result != null && (!id.equals(result.id())
                    || result.stagesCleared() != (result.cleared() ? previousStages + 1 : previousStages)
                    || !result.cleared() && !awards.isEmpty())) {
                throw new IllegalArgumentException("Terminal result does not match the stage");
            }
        }
    }

    public record View(Route route, int stage, int captures, boolean canContinue, Result result) {}

    private final UUID id;
    private final Route route;
    private int stage;
    private int captures;
    private boolean canContinue;
    private Result result;

    Expedition(Route route) {
        this.id = UUID.randomUUID();
        this.route = route;
    }

    Expedition(Route route, Checkpoint checkpoint) {
        this.id = checkpoint.id();
        this.route = route;
        stage = checkpoint.stagesCleared() - 1;
        captures = checkpoint.captures();
        canContinue = true;
    }

    String selectOpening(RandomGenerator random) { return route.stages().getFirst().select(random); }

    String selectNext(Path path, RandomGenerator random) {
        if (!canContinue) throw new IllegalStateException("Complete the current stage first.");
        if (stage == 0 && path == null) throw new IllegalArgumentException("Choose the rest stop or the detour.");
        if (stage != 0 && path != null) throw new IllegalArgumentException("There is no fork on this stage.");
        var pool = path == Path.DETOUR ? route.detour() : route.stages().get(stage + 1);
        return pool.select(random);
    }

    void advance() {
        stage++;
        canContinue = false;
    }

    StageSave stageSave(Battle.View battle) {
        Result terminal = terminalResult(battle.outcome());
        Checkpoint checkpoint = terminal == null
                ? new Checkpoint(id, route.id(), stage + 1, capturesAfter(battle.outcome()),
                        battle.activeDisc(), battle.team().stream()
                                .map(disc -> new Slot(disc.creature().id(), disc.health())).toList())
                : null;
        var awards = EnumSet.noneOf(Challenge.class);
        if (terminal != null && terminal.cleared()) {
            if (battle.team().stream().allMatch(disc -> disc.creature().element() == Element.BLOOM)) {
                awards.add(Challenge.BLOOM_VANGUARD);
            }
            if (battle.outcome() == Battle.Outcome.CAUGHT && battle.team().stream().allMatch(disc -> disc.health() > 0)) {
                awards.add(Challenge.CLEAN_CAPTURE);
            }
        }
        return new StageSave(id, stage, checkpoint, terminal, awards);
    }

    private Result terminalResult(Battle.Outcome outcome) {
        if (outcome != Battle.Outcome.DEFEATED && stage + 1 < STAGE_COUNT) return null;
        int stagesCleared = outcome == Battle.Outcome.DEFEATED ? stage : stage + 1;
        return new Result(id, route.id(), stagesCleared, capturesAfter(outcome));
    }

    void completeStage(Battle.Outcome outcome, Result terminal) {
        captures = capturesAfter(outcome);
        canContinue = terminal == null;
        result = terminal;
    }

    private int capturesAfter(Battle.Outcome outcome) {
        return captures + (outcome == Battle.Outcome.CAUGHT ? 1 : 0);
    }

    View view() { return new View(route, stage + 1, captures, canContinue, result); }
}
