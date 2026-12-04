package dev.reengineered.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

import static dev.reengineered.domain.BattleAction.Side.ALLY;
import static dev.reengineered.domain.BattleAction.Side.WILD;

public final class Battle {
    public enum Phase { CHOOSE_MOVE, ATTACK_ROULETTE, CAPTURE_ROULETTE, FINISHED }
    public enum Outcome { CAUGHT, ESCAPED, DEFEATED }

    public enum Strike {
        GLANCE("Glance", 0.65), SOLID("Solid", 1), CRITICAL("Critical", 1.5);
        public final String label;
        private final double multiplier;
        Strike(String label, double multiplier) { this.label = label; this.multiplier = multiplier; }
        public double multiplier() { return multiplier; }
    }

    public enum Capsule {
        FIELD("Field capsule", 0.48), PRISM("Prism capsule", 0.75), AURORA("Aurora capsule", 0.98);
        public final String label;
        private final double chance;
        Capsule(String label, double chance) { this.label = label; this.chance = chance; }
        public int chancePercent(int grade) { return (int) Math.round((chance - (grade - 1) * 0.08) * 100); }
    }

    public record DiscHealth(Creature creature, int health) {
        public DiscHealth {
            Objects.requireNonNull(creature);
            if (health < 0 || health > creature.maxHealth()) {
                throw new IllegalArgumentException("Disc HP is out of range");
            }
        }
        public static DiscHealth ready(Creature creature) {
            return new DiscHealth(creature, creature.maxHealth());
        }
    }

    private final List<Combatant> team;
    private final List<BattleAction> actions = new ArrayList<>();
    private final Combatant wild;
    private final RandomGenerator random;
    private int active;
    private Phase phase = Phase.CHOOSE_MOVE;
    private Outcome outcome;
    private Creature.Move selected;
    private boolean chargeTriggered;
    private String event = "Choose a move to begin.";

    public Battle(Creature ally, Creature wild, RandomGenerator random) {
        this(List.of(DiscHealth.ready(ally)), 0, wild, random);
    }

    public Battle(List<DiscHealth> team, int active, Creature wild, RandomGenerator random) {
        this.team = team.stream().map(Combatant::new).toList();
        this.wild = new Combatant(DiscHealth.ready(wild));
        this.random = Objects.requireNonNull(random);
        if (active < 0 || active >= this.team.size() || !this.team.get(active).standing()) {
            throw new IllegalArgumentException("Select a disc with HP");
        }
        this.active = active;
    }

    public void chooseMove(int index) {
        require(Phase.CHOOSE_MOVE);
        selected = ally().creature.moves().get(index);
        actions.clear();
        phase = Phase.ATTACK_ROULETTE;
        event = selected.name() + " is ready. Stop the attack wheel.";
    }

    public void switchDisc(int index) {
        require(Phase.CHOOSE_MOVE);
        if (index < 0 || index >= team.size() || !team.get(index).standing()) {
            throw new IllegalArgumentException("Select a disc with HP");
        }
        actions.clear();
        if (index == active) return;
        active = index;
        actions.add(new BattleAction.Switch(ally().creature));
        event = ally().creature.name() + " entered the battle.";
    }

    public void strike(Strike result) {
        require(Phase.ATTACK_ROULETTE);
        actions.clear();
        boolean wasCharging = wild.charging;
        event = result.label + " · " + ally().attack(selected, wild, result.multiplier, ALLY,
                result == Strike.CRITICAL, false, actions);
        if (!wild.standing()) {
            wild.charging = false;
            phase = Phase.CAPTURE_ROULETTE;
            event += " Stop the capture wheel.";
            return;
        }
        phase = Phase.CHOOSE_MOVE;
        var chargedMove = wild.creature.chargedMove();
        if (wasCharging) {
            if (wild.charging) {
                wild.charging = false;
                event += " " + wild.attack(chargedMove, ally(), 1, WILD, false, true, actions);
            }
        } else if (chargedMove != null && !chargeTriggered && wild.health <= wild.creature.maxHealth() / 2) {
            chargeTriggered = true;
            wild.charging = true;
            actions.add(new BattleAction.Charge(chargedMove.name()));
            event += " " + wild.creature.name() + " is charging " + chargedMove.name()
                    + ". It fires after your next attack.";
        } else {
            var moves = wild.creature.moves();
            event += " " + wild.attack(moves.get(random.nextInt(moves.size())), ally(), 1, WILD, false, false, actions);
        }
        if (!ally().standing()) sendInReserve();
    }

    private void sendInReserve() {
        event += " " + ally().creature.name() + " fell.";
        for (int i = 0; i < team.size(); i++) {
            if (team.get(i).standing()) {
                active = i;
                actions.add(new BattleAction.Switch(ally().creature));
                event += " " + ally().creature.name() + " entered from reserve.";
                return;
            }
        }
        finish(Outcome.DEFEATED);
    }

    public void capture(Capsule result) {
        require(Phase.CAPTURE_ROULETTE);
        int chance = result.chancePercent(wild.creature.grade());
        boolean caught = random.nextInt(100) < chance;
        actions.clear();
        actions.add(new BattleAction.Capture(result, caught));
        event = result.label + " (" + chance + "%) · " + (caught
                ? wild.creature.name() + " joined your collection." : wild.creature.name() + " escaped.");
        finish(caught ? Outcome.CAUGHT : Outcome.ESCAPED);
    }

    private Combatant ally() { return team.get(active); }

    private void finish(Outcome result) {
        outcome = result;
        phase = Phase.FINISHED;
    }

    private void require(Phase expected) {
        if (phase != expected) throw new IllegalStateException("Action unavailable during " + phase);
    }

    public View view() {
        return new View(ally().creature, wild.creature, ally().health, wild.health, phase, outcome, event,
                team.stream().map(Combatant::discHealth).toList(), active, ally().shield, ally().boost,
                wild.shield, wild.boost, wild.charging, actions);
    }

    public record View(Creature ally, Creature wild, int allyHealth, int wildHealth,
                       Phase phase, Outcome outcome, String event, List<DiscHealth> team,
                       int activeDisc, int allyShield, int allyBoost, int wildShield, int wildBoost,
                       boolean wildCharging, List<BattleAction> actions) {
        public View {
            team = List.copyOf(team);
            actions = List.copyOf(actions);
        }
    }

    private static final class Combatant {
        private final Creature creature;
        private int health;
        private int shield;
        private int boost;
        private boolean charging;

        Combatant(DiscHealth disc) {
            creature = disc.creature();
            health = disc.health();
        }

        boolean standing() { return health > 0; }

        DiscHealth discHealth() { return new DiscHealth(creature, health); }

        String attack(Creature.Move move, Combatant target, double multiplier, BattleAction.Side side,
                      boolean critical, boolean charged, List<BattleAction> actions) {
            double edge = move.element().against(target.creature.element());
            int damage = Math.max(1, (int) Math.round((move.power() + boost) * edge * multiplier));
            boost = 0;
            boolean brokeShield = move.effect() == Creature.Effect.BREAK_SHIELD && target.shield > 0;
            if (brokeShield) target.shield = 0;
            int blocked = Math.min(damage, target.shield);
            target.shield = 0;
            int landed = damage - blocked;
            target.health = Math.max(0, target.health - landed);
            actions.add(new BattleAction.Hit(side, move, landed, blocked, brokeShield, edge,
                    critical, charged, target.health));
            String effectiveness = edge > 1 ? " (strong)" : edge < 1 ? " (resisted)" : "";
            String hit = creature.name() + " used " + move.name() + " for " + landed + " damage"
                    + effectiveness + (blocked > 0 ? " · shield blocked " + blocked : "") + ".";
            if (brokeShield) hit += " Shield broken.";
            if (move.effect() == Creature.Effect.INTERRUPT && landed > 0 && target.charging && target.standing()) {
                target.charging = false;
                actions.add(new BattleAction.Status(side.other(), BattleAction.StatusKind.INTERRUPTED, 0));
                hit += " " + target.creature.chargedMove().name() + " interrupted.";
            }
            String effect = applyEffect(move, side, actions);
            return effect.isEmpty() ? hit : hit + " " + effect;
        }

        private String applyEffect(Creature.Move move, BattleAction.Side side, List<BattleAction> actions) {
            int amount = move.amount();
            return switch (move.effect()) {
                case NONE, BREAK_SHIELD, INTERRUPT -> "";
                case SHIELD -> {
                    shield = amount;
                    actions.add(new BattleAction.Status(side, BattleAction.StatusKind.SHIELD, shield));
                    yield creature.name() + " raised a " + shield + "-point shield.";
                }
                case HEAL -> {
                    int restored = Math.min(amount, creature.maxHealth() - health);
                    health += restored;
                    if (restored > 0) actions.add(new BattleAction.Status(side, BattleAction.StatusKind.HEAL, restored));
                    yield creature.name() + " recovered " + restored + " HP.";
                }
                case BOOST -> {
                    boost = amount;
                    actions.add(new BattleAction.Status(side, BattleAction.StatusKind.BOOST, boost));
                    yield creature.name() + " gained +" + boost + " power for its next attack.";
                }
            };
        }
    }
}
