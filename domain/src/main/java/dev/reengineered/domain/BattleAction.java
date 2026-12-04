package dev.reengineered.domain;

/** Ordered facts about a resolved battle command, available to any presentation adapter. */
public sealed interface BattleAction permits BattleAction.Hit, BattleAction.Status, BattleAction.Charge,
        BattleAction.Switch, BattleAction.Capture {
    enum Side {
        ALLY, WILD;
        public Side other() { return this == ALLY ? WILD : ALLY; }
    }

    enum StatusKind { SHIELD, HEAL, BOOST, INTERRUPTED }

    record Hit(Side attacker, Creature.Move move, int damage, int blocked, boolean shieldBroken,
               double effectiveness, boolean critical, boolean charged, int targetHp) implements BattleAction {}

    record Status(Side side, StatusKind kind, int amount) implements BattleAction {}

    record Charge(String moveName) implements BattleAction {}

    record Switch(Creature incoming) implements BattleAction {}

    record Capture(Battle.Capsule capsule, boolean caught) implements BattleAction {}
}
