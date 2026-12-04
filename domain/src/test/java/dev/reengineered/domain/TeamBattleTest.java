package dev.reengineered.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static dev.reengineered.domain.Battle.Phase;
import static dev.reengineered.domain.Battle.Strike;
import static dev.reengineered.domain.Creature.Effect;
import static org.junit.jupiter.api.Assertions.*;

class TeamBattleTest {
    @Test
    void switchingPreservesHealthAndKnockoutSendsInAReserve() {
        var lead = creature("lead", 20, move(3, Effect.NONE, 0));
        var reserve = creature("reserve", 30, move(6, Effect.NONE, 0));
        var last = creature("last", 30, move(8, Effect.NONE, 0));
        var opponent = creature("wild", 50, move(10, Effect.NONE, 0));
        var battle = new Battle(List.of(new Battle.DiscHealth(lead, 8), Battle.DiscHealth.ready(reserve),
                new Battle.DiscHealth(last, 12)), 0, opponent, new Random(17));

        battle.switchDisc(2);
        assertEquals(12, battle.view().allyHealth());
        battle.switchDisc(0);
        assertEquals(8, battle.view().allyHealth());

        battle.chooseMove(0);
        assertThrows(IllegalStateException.class, () -> battle.switchDisc(1));
        battle.strike(Strike.SOLID);
        assertEquals(Phase.CHOOSE_MOVE, battle.view().phase());
        assertEquals(reserve, battle.view().ally());
        assertEquals(new BattleAction.Switch(reserve), battle.view().actions().getLast());
        assertEquals(0, battle.view().team().getFirst().health());
        assertEquals(12, battle.view().team().getLast().health());
        assertThrows(IllegalArgumentException.class, () -> battle.switchDisc(0));
    }

    @Test
    void shieldBlocksOneHitHealingIsCappedAndBoostIsSpentOnce() {
        var ally = creature("ally", 50, move(2, Effect.SHIELD, 12), move(2, Effect.HEAL, 20),
                move(2, Effect.BOOST, 6), move(4, Effect.NONE, 0));
        var wild = creature("wild", 100, move(10, Effect.NONE, 0));
        var battle = new Battle(List.of(new Battle.DiscHealth(ally, 36)), 0, wild, new Random(17));

        turn(battle, 0);
        assertEquals(36, battle.view().allyHealth());
        assertEquals(0, battle.view().allyShield());
        assertTrue(battle.view().event().contains("shield blocked 10"));
        turn(battle, 1);
        assertEquals(40, battle.view().allyHealth());
        assertTrue(battle.view().event().contains("recovered 14 HP"));
        turn(battle, 2);
        assertEquals(6, battle.view().allyBoost());
        turn(battle, 3);
        assertEquals(84, battle.view().wildHealth());
        assertEquals(0, battle.view().allyBoost());
        turn(battle, 3);
        assertEquals(80, battle.view().wildHealth());
    }

    private static void turn(Battle battle, int index) {
        battle.chooseMove(index);
        battle.strike(Strike.SOLID);
    }

    private static Creature creature(String name, int hp, Creature.Move... moves) {
        return new Creature(name, name, Element.NEUTRAL, 1, hp, List.of(moves));
    }

    private static Creature.Move move(int power, Effect effect, int amount) {
        return new Creature.Move("Move", Element.NEUTRAL, power, effect, amount);
    }
}
