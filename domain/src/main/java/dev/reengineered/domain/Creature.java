package dev.reengineered.domain;

import java.util.List;
import java.util.Objects;

public record Creature(String id, String name, Element element, int grade,
                       int maxHealth, List<Move> moves, Move chargedMove) {
    public Creature(String id, String name, Element element, int grade, int maxHealth, List<Move> moves) {
        this(id, name, element, grade, maxHealth, moves, null);
    }

    public Creature {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(element);
        moves = List.copyOf(moves);
        if (id.isBlank() || name.isBlank() || grade < 1 || grade > 5
                || maxHealth < 1 || moves.isEmpty()) {
            throw new IllegalArgumentException("Invalid creature: " + id);
        }
    }

    public enum Effect {
        NONE, SHIELD, HEAL, BOOST, BREAK_SHIELD, INTERRUPT;

        public String description(int amount) {
            return switch (this) {
                case NONE -> "";
                case SHIELD -> "Shield " + amount + " damage";
                case HEAL -> "Heal " + amount + " HP";
                case BOOST -> "+" + amount + " power next attack";
                case BREAK_SHIELD -> "Break shields before damage";
                case INTERRUPT -> "Interrupt a charge on hit";
            };
        }
    }

    public record Move(String name, Element element, int power, Effect effect, int amount) {
        public Move(String name, Element element, int power) {
            this(name, element, power, Effect.NONE, 0);
        }

        public Move {
            Objects.requireNonNull(name);
            Objects.requireNonNull(element);
            Objects.requireNonNull(effect);
            boolean usesAmount = effect == Effect.SHIELD || effect == Effect.HEAL || effect == Effect.BOOST;
            if (name.isBlank() || power < 1 || (usesAmount ? amount < 1 : amount != 0)) {
                throw new IllegalArgumentException("Invalid move: " + name);
            }
        }
    }
}
