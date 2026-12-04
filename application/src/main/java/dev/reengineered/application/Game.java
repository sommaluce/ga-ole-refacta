package dev.reengineered.application;

import dev.reengineered.domain.Battle;
import dev.reengineered.domain.Creature;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

public final class Game {
    private static final String STARTER = "cinderkit";
    private static final Set<String> LOANERS = Set.of("mossmote", "reeflet");

    public interface Catalog {
        Creature byId(String id);
        List<Creature> creatures();
        List<Expedition.Route> routes();
        Creature encounter(RandomGenerator random);
    }

    public interface ProgressStore {
        Progress open(String player, String starter);

        default void record(String player, UUID encounter, Battle.Outcome outcome, String wild) {
            record(player, encounter, outcome, wild, null);
        }

        void record(String player, UUID encounter, Battle.Outcome outcome, String wild, Expedition.StageSave stage);
        Expedition.Checkpoint checkpoint(String player);
    }

    public record Progress(int plays, int catches, Map<String, Integer> discs, Set<String> seen,
                           Map<String, Expedition.Medal> medals, Set<Expedition.Challenge> challenges) {
        public Progress(int plays, int catches, Map<String, Integer> discs, Set<String> seen,
                        Map<String, Expedition.Medal> medals) {
            this(plays, catches, discs, seen, medals, Set.of());
        }

        public Progress {
            discs = Map.copyOf(discs);
            seen = Set.copyOf(seen);
            medals = Map.copyOf(medals);
            challenges = Set.copyOf(challenges);
        }
    }

    public record TeamOption(Creature creature, boolean loaner) {}
    public record RouteOption(Expedition.Route route, Expedition.Medal medal, String lockedBy) {
        public boolean unlocked() { return lockedBy == null; }
    }
    public record GuideEntry(Creature creature, int grade, int copies) {}

    private final Catalog catalog;
    private final ProgressStore store;
    private final RandomGenerator random;
    private final String player;
    private Battle battle;
    private UUID encounter;
    private boolean saved;
    private Expedition expedition;
    private Expedition.Checkpoint checkpoint;

    public Game(Catalog catalog, ProgressStore store, RandomGenerator random, String player) {
        this.catalog = catalog;
        this.store = store;
        this.random = random;
        this.player = player.strip();
        if (this.player.isEmpty() || this.player.length() > 32) {
            throw new IllegalArgumentException("Enter a pilot name of 1–32 characters.");
        }
        catalog.byId(STARTER);
        progress();
    }

    public Progress progress() { return store.open(player, STARTER); }

    public List<Creature> collection() {
        return progress().discs().keySet().stream().sorted().map(catalog::byId).toList();
    }

    public List<TeamOption> teamOptions() {
        var owned = progress().discs();
        return catalog.creatures().stream()
                .filter(creature -> owned.containsKey(creature.id()) || LOANERS.contains(creature.id()))
                .map(creature -> new TeamOption(creature, !owned.containsKey(creature.id())))
                .toList();
    }

    public List<RouteOption> routes() {
        var medals = progress().medals();
        var options = new ArrayList<RouteOption>();
        Expedition.Route previous = null;
        for (var route : catalog.routes()) {
            String lockedBy = previous != null && !medals.containsKey(previous.id()) ? previous.name() : null;
            options.add(new RouteOption(route, medals.get(route.id()), lockedBy));
            previous = route;
        }
        return List.copyOf(options);
    }

    public List<GuideEntry> fieldGuide() {
        var progress = progress();
        return catalog.creatures().stream().map(creature -> {
            int copies = progress.discs().getOrDefault(creature.id(), 0);
            boolean discovered = copies > 0 || progress.seen().contains(creature.id());
            return new GuideEntry(discovered ? creature : null, creature.grade(), copies);
        }).toList();
    }

    public Battle.View start(String disc) {
        requireNewPlay();
        if (!progress().discs().containsKey(disc)) throw new IllegalArgumentException("Disc is not owned.");
        var next = new Battle(catalog.byId(disc), catalog.encounter(random), random);
        expedition = null;
        return openBattle(next);
    }

    public Battle.View startExpedition(String routeId, List<String> discIds) {
        requireNewPlay();
        if (savedCheckpoint() != null) throw new IllegalStateException("Finish your saved expedition first.");
        RouteOption option = routes().stream().filter(route -> route.route().id().equals(routeId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown route."));
        if (!option.unlocked()) throw new IllegalArgumentException("Clear " + option.lockedBy() + " first.");

        var available = teamOptions().stream().map(entry -> entry.creature().id()).toList();
        if (discIds.size() != Expedition.TEAM_SIZE || discIds.stream().distinct().count() != Expedition.TEAM_SIZE
                || !available.containsAll(discIds)) {
            throw new IllegalArgumentException("Select three different available discs.");
        }
        var team = discIds.stream().map(catalog::byId).map(Battle.DiscHealth::ready).toList();
        var run = new Expedition(option.route());
        var next = new Battle(team, 0, catalog.byId(run.selectOpening(random)), random);
        expedition = run;
        return openBattle(next);
    }

    public Expedition.Checkpoint savedCheckpoint() { return store.checkpoint(player); }

    public void resumeExpedition() {
        requireNewPlay();
        var resume = savedCheckpoint();
        if (resume == null) throw new IllegalStateException("There is no saved expedition.");
        var route = catalog.routes().stream().filter(item -> item.id().equals(resume.routeId())).findFirst()
                .orElseThrow(() -> new IllegalStateException("The saved route is missing from the catalog."));
        expedition = new Expedition(route, resume);
        checkpoint = resume;
        battle = null;
        saved = true;
    }

    public void suspendExpedition() {
        if (checkpoint == null || expedition == null || !expedition.view().canContinue()) {
            throw new IllegalStateException("Finish a stage before suspending.");
        }
        checkpoint = null;
        expedition = null;
        battle = null;
        saved = false;
    }

    public Battle.View nextStage() { return nextStage(null); }

    public Battle.View nextStage(Expedition.Path path) {
        if (expedition == null || !saved || checkpoint == null || !expedition.view().canContinue()) {
            throw new IllegalStateException("Save the current stage before continuing.");
        }
        var opponent = catalog.byId(expedition.selectNext(path, random));
        var team = checkpoint.team().stream().map(slot -> {
            var creature = catalog.byId(slot.discId());
            int hp = Math.min(slot.hp(), creature.maxHealth());
            if (path == Expedition.Path.REST && hp > 0) {
                hp += Math.min(creature.maxHealth() - hp, (int) Math.ceil(creature.maxHealth() / 4.0));
            }
            return new Battle.DiscHealth(creature, hp);
        }).toList();
        var next = new Battle(team, checkpoint.activeDisc(), opponent, random);
        expedition.advance();
        return openBattle(next);
    }

    private void requireNewPlay() {
        if (battle != null && !saved) throw new IllegalStateException("Finish the current encounter first.");
        if (expedition != null && expedition.view().result() == null) {
            throw new IllegalStateException("Finish the current expedition first.");
        }
    }

    private Battle.View openBattle(Battle next) {
        battle = next;
        encounter = UUID.randomUUID();
        saved = false;
        return battle.view();
    }

    public Battle.View view() { return battle.view(); }
    public Expedition.View expedition() { return expedition == null ? null : expedition.view(); }
    public void chooseMove(int index) { battle.chooseMove(index); }
    public void switchDisc(int index) { battle.switchDisc(index); }
    public void strike(Battle.Strike result) { battle.strike(result); }
    public void capture(Battle.Capsule result) { battle.capture(result); }

    public void saveResult() {
        Battle.View view = battle.view();
        if (view.phase() != Battle.Phase.FINISHED) throw new IllegalStateException("Battle is still active.");
        if (saved) return;
        var stage = expedition == null ? null : expedition.stageSave(view);
        store.record(player, encounter, view.outcome(), view.wild().id(), stage);
        if (stage != null) {
            checkpoint = stage.checkpoint();
            expedition.completeStage(view.outcome(), stage.result());
        }
        saved = true;
    }
}
