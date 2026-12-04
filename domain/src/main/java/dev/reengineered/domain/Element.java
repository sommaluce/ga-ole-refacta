package dev.reengineered.domain;

public enum Element {
    EMBER, TIDE, BLOOM, GALE, SPARK, STONE, NEUTRAL;

    public double against(Element defender) {
        if (this == NEUTRAL || defender == NEUTRAL) return 1;
        if (counters(defender)) return 2;
        if (this == defender || defender.counters(this)) return 0.5;
        return 1;
    }

    private boolean counters(Element defender) {
        return switch (this) {
            case EMBER -> defender == BLOOM || defender == GALE;
            case TIDE -> defender == EMBER || defender == STONE;
            case BLOOM -> defender == TIDE || defender == SPARK;
            case GALE -> defender == BLOOM || defender == STONE;
            case SPARK -> defender == TIDE || defender == GALE;
            case STONE -> defender == EMBER || defender == SPARK;
            case NEUTRAL -> false;
        };
    }
}
