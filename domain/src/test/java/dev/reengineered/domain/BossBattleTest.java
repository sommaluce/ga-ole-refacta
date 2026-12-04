package dev.reengineered.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static dev.reengineered.domain.Battle.Strike.SOLID;
import static dev.reengineered.domain.Creature.Effect.*;
import static dev.reengineered.domain.Element.NEUTRAL;
import static org.junit.jupiter.api.Assertions.*;

class BossBattleTest {
    @Test
    void halfHealthTelegraphsOneTurnAndShieldMitigatesNextAttack() {
        var battle = new Battle(ally(), boss(), new Random(0));
        turn(battle, 0);
        assertTrue(battle.view().wildCharging());
        assertEquals(new BattleAction.Charge("Starfall"), battle.view().actions().getLast());
        assertEquals(100, battle.view().allyHealth());
        assertTrue(battle.view().event().contains("fires after your next attack"));
        turn(battle, 1);
        assertFalse(battle.view().wildCharging());
        assertEquals(78, battle.view().allyHealth());
        assertTrue(battle.view().event().contains("shield blocked 20"));
        var starfall = assertInstanceOf(BattleAction.Hit.class, battle.view().actions().getLast());
        assertTrue(starfall.charged());
        assertEquals(20, starfall.blocked());
        turn(battle, 1);
        assertFalse(battle.view().wildCharging());
        assertEquals(78, battle.view().allyHealth());
    }

    @Test
    void interruptAndLethalAttackStopTheCharge() {
        var interrupted = new Battle(ally(), boss(), new Random(0));
        turn(interrupted, 0);
        turn(interrupted, 2);
        assertEquals(100, interrupted.view().allyHealth());
        assertFalse(interrupted.view().wildCharging());
        assertTrue(interrupted.view().event().contains("Starfall interrupted"));
        assertEquals(new BattleAction.Status(BattleAction.Side.WILD, BattleAction.StatusKind.INTERRUPTED, 0),
                interrupted.view().actions().getLast());
        turn(interrupted, 1);
        assertFalse(interrupted.view().wildCharging());

        var lethal = new Battle(ally(), boss(), new Random(0));
        turn(lethal, 0);
        turn(lethal, 0);
        assertEquals(Battle.Phase.CAPTURE_ROULETTE, lethal.view().phase());
        assertFalse(lethal.view().wildCharging());
        assertEquals(100, lethal.view().allyHealth());
    }

    @Test
    void shieldBreakerRemovesProtectionBeforeDamage() {
        var shield = new Creature.Move("Protect", NEUTRAL, 1, SHIELD, 20);
        var wild = new Creature("guard", "Guard", NEUTRAL, 1, 60, List.of(shield));
        var battle = new Battle(ally(), wild, new Random(0));
        turn(battle, 1);
        assertEquals(20, battle.view().wildShield());
        turn(battle, 3);
        assertEquals(49, battle.view().wildHealth());
        assertTrue(battle.view().event().contains("Shield broken"));
    }

    private static Creature ally() {
        return new Creature("ally", "Ally", NEUTRAL, 1, 100,
                List.of(new Creature.Move("Strike", NEUTRAL, 25),
                        new Creature.Move("Guard", NEUTRAL, 1, SHIELD, 20),
                        new Creature.Move("Interrupt", NEUTRAL, 1, INTERRUPT, 0),
                        new Creature.Move("Pierce", NEUTRAL, 10, BREAK_SHIELD, 0)));
    }

    private static Creature boss() {
        return new Creature("boss", "Boss", NEUTRAL, 5, 50,
                List.of(new Creature.Move("Tap", NEUTRAL, 1)),
                new Creature.Move("Starfall", NEUTRAL, 42));
    }

    private static void turn(Battle battle, int move) {
        battle.chooseMove(move);
        battle.strike(SOLID);
    }
}
