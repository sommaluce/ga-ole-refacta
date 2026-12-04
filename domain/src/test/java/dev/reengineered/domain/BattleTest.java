package dev.reengineered.domain;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.random.RandomGenerator;

import static dev.reengineered.domain.Battle.*;
import static dev.reengineered.domain.Element.*;
import static org.junit.jupiter.api.Assertions.*;

class BattleTest {
    @Test
    void enforcesCommandOrderAndCaptureIsTerminal() {
        var battle = new Battle(creature(EMBER, 30, 10), creature(BLOOM, 30, 1), rolls(0));
        assertThrows(IllegalStateException.class, () -> battle.strike(Strike.CRITICAL));
        assertThrows(IllegalStateException.class, () -> battle.capture(Capsule.FIELD));
        assertThrows(IndexOutOfBoundsException.class, () -> battle.chooseMove(1));
        battle.chooseMove(0);
        assertThrows(IllegalStateException.class, () -> battle.chooseMove(0));
        battle.strike(Strike.CRITICAL);
        assertEquals(Phase.CAPTURE_ROULETTE, battle.view().phase());
        assertEquals(0, battle.view().wildHealth());
        assertEquals(30, battle.view().allyHealth());
        assertEquals(1, battle.view().actions().size());
        var strike = assertInstanceOf(BattleAction.Hit.class, battle.view().actions().getFirst());
        assertTrue(strike.critical());
        assertEquals(0, strike.targetHp());
        battle.capture(Capsule.FIELD);
        assertEquals(Outcome.CAUGHT, battle.view().outcome());
        assertEquals(List.of(new BattleAction.Capture(Capsule.FIELD, true)), battle.view().actions());
        assertThrows(IllegalStateException.class, () -> battle.capture(Capsule.FIELD));
    }

    @Test
    void resistedGlanceReturnsToMoveSelectionAfterRetaliation() {
        var battle = new Battle(creature(EMBER, 20, 10), creature(TIDE, 20, 5), rolls(0));
        battle.chooseMove(0);
        battle.strike(Strike.GLANCE);
        assertEquals(17, battle.view().wildHealth());
        assertEquals(10, battle.view().allyHealth());
        assertEquals(Phase.CHOOSE_MOVE, battle.view().phase());
        var hits = battle.view().actions().stream().map(BattleAction.Hit.class::cast).toList();
        assertEquals(List.of(BattleAction.Side.ALLY, BattleAction.Side.WILD),
                hits.stream().map(BattleAction.Hit::attacker).toList());
        assertEquals(3, hits.getFirst().damage());
        assertEquals(10, hits.getLast().damage());
        battle.chooseMove(0);
        assertTrue(battle.view().actions().isEmpty());
    }

    @Test
    void defeatEndsTheBattle() {
        var battle = new Battle(creature(EMBER, 8, 1), creature(TIDE, 20, 5), rolls(0));
        battle.chooseMove(0);
        battle.strike(Strike.SOLID);
        assertEquals(0, battle.view().allyHealth());
        assertEquals(Phase.FINISHED, battle.view().phase());
        assertEquals(Outcome.DEFEATED, battle.view().outcome());
    }

    @Test
    void captureUsesExclusiveUpperBoundAndGradePenalty() {
        assertEquals(16, Capsule.FIELD.chancePercent(5));
        assertEquals(66, Capsule.AURORA.chancePercent(5));
        assertEquals(Outcome.CAUGHT, captureWithRoll(47));
        assertEquals(Outcome.ESCAPED, captureWithRoll(48));
    }

    @Test
    void eachCreatureElementHasTwoCountersAndTwoWeaknesses() {
        var types = Arrays.stream(Element.values()).filter(element -> element != NEUTRAL).toList();
        assertEquals(6, types.size());
        for (var element : types) {
            assertEquals(1, NEUTRAL.against(element));
            assertEquals(1, element.against(NEUTRAL));
            assertEquals(0.5, element.against(element));
            var otherTypes = types.stream().filter(other -> other != element).toList();
            assertEquals(2, otherTypes.stream().filter(other -> element.against(other) == 2).count());
            assertEquals(2, otherTypes.stream().filter(other -> element.against(other) == 0.5).count());
            assertEquals(1, otherTypes.stream().filter(other -> element.against(other) == 1).count());
            for (var other : otherTypes) {
                assertEquals(1, element.against(other) * other.against(element));
            }
        }
        assertEquals(1, NEUTRAL.against(NEUTRAL));
        assertEquals(2, EMBER.against(BLOOM));
        assertEquals(2, BLOOM.against(TIDE));
        assertEquals(2, TIDE.against(EMBER));
        assertEquals(2, GALE.against(STONE));
        assertEquals(2, SPARK.against(GALE));
        assertEquals(2, STONE.against(SPARK));
    }

    private static Outcome captureWithRoll(int roll) {
        var battle = new Battle(creature(EMBER, 30, 30), creature(BLOOM, 30, 1), rolls(roll));
        battle.chooseMove(0);
        battle.strike(Strike.SOLID);
        battle.capture(Capsule.FIELD);
        return battle.view().outcome();
    }

    private static Creature creature(Element element, int health, int power) {
        return new Creature(element.name(), element.name(), element, 1, health,
                List.of(new Creature.Move("Test move", element, power)));
    }

    private static RandomGenerator rolls(int roll) {
        return new RandomGenerator() {
            @Override public long nextLong() { throw new AssertionError("Unexpected random call"); }
            @Override public int nextInt(int bound) {
                if (roll < 0 || roll >= bound) throw new AssertionError("Invalid scripted roll");
                return roll;
            }
        };
    }
}
