package dev.reengineered.desktop;

import dev.reengineered.domain.Battle;
import dev.reengineered.domain.BattleAction;
import dev.reengineered.domain.Creature;
import dev.reengineered.domain.Element;
import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.List;

import static dev.reengineered.domain.BattleAction.Side.ALLY;
import static dev.reengineered.domain.BattleAction.Side.WILD;

final class BattleArena extends Region {
    private static final int PIXEL_SCALE = 3;
    private static final Color INK = Color.BLACK;
    private static final Color LIGHT = Color.WHITE;
    private final Canvas canvas = new Canvas();
    private final ImageView display = new ImageView();
    private WritableImage frame;
    private int[] pixels;
    private final AnimationTimer timer = new AnimationTimer() {
        @Override public void handle(long now) { renderFrame(now); }
    };

    private Creature ally;
    private Creature wild;
    private boolean downAlly;
    private boolean downWild;
    private boolean shieldAlly;
    private boolean shieldWild;
    private boolean charging;
    private boolean wildGone;
    private List<BattleAction> actions = List.of();
    private int actionIndex;
    private long actionStart = -1;
    private Runnable onFinished;

    BattleArena() {
        setMinHeight(USE_PREF_SIZE);
        setAccessibleText("Animated battle arena");
        getStyleClass().add("battle-arena");
        display.setManaged(false);
        display.setSmooth(false);
        getChildren().add(display);
        sceneProperty().addListener((p, old, scene) -> {
            if (scene == null) timer.stop();
            else timer.start();
        });
    }

    @Override
    protected void layoutChildren() {
        int width = Math.max(1, (int) getWidth() / PIXEL_SCALE);
        int height = Math.max(1, (int) getHeight() / PIXEL_SCALE);
        if (frame == null || width != (int) frame.getWidth() || height != (int) frame.getHeight()) {
            canvas.setWidth(width);
            canvas.setHeight(height);
            frame = new WritableImage(width, height);
            pixels = new int[width * height];
            display.setImage(frame);
        }
        display.setFitWidth(width * PIXEL_SCALE);
        display.setFitHeight(height * PIXEL_SCALE);
        if (ally != null) draw(null, 0, 0);
    }

    void present(Battle.View view) {
        ally = view.ally();
        wild = view.wild();
        downAlly = view.allyHealth() == 0;
        downWild = view.wildHealth() == 0;
        shieldAlly = view.allyShield() > 0;
        shieldWild = view.wildShield() > 0;
        charging = view.wildCharging();
        wildGone = view.outcome() == Battle.Outcome.CAUGHT || view.outcome() == Battle.Outcome.ESCAPED;
        draw(null, 0, 0);
    }

    void play(List<BattleAction> sequence, Runnable finished) {
        actions = List.copyOf(sequence);
        actionIndex = 0;
        actionStart = -1;
        onFinished = finished;
        if (actions.isEmpty()) skip();
    }

    void skip() {
        var callback = onFinished;
        onFinished = null;
        actions = List.of();
        if (callback != null) callback.run();
    }

    private void renderFrame(long now) {
        if (ally == null) return;
        double seconds = now / 1_000_000_000.0;
        if (onFinished == null) {
            draw(null, 0, seconds);
            return;
        }
        if (actionStart < 0) actionStart = now;
        while (actionIndex < actions.size()) {
            var action = actions.get(actionIndex);
            long duration = millis(action) * 1_000_000L;
            double progress = (double) (now - actionStart) / duration;
            if (progress < 1) {
                draw(action, progress, seconds);
                return;
            }
            commit(action);
            actionIndex++;
            actionStart += duration;
        }
        skip();
    }

    private static long millis(BattleAction action) {
        return switch (action) {
            case BattleAction.Hit hit -> hit.charged() ? 690 : 450;
            case BattleAction.Status ignored -> 245;
            case BattleAction.Charge ignored -> 570;
            case BattleAction.Switch ignored -> 360;
            case BattleAction.Capture ignored -> 850;
        };
    }

    private void commit(BattleAction action) {
        switch (action) {
            case BattleAction.Hit hit -> {
                if (hit.attacker() == ALLY) {
                    downWild = hit.targetHp() == 0;
                    shieldWild = false;
                    if (downWild) charging = false;
                } else {
                    downAlly = hit.targetHp() == 0;
                    shieldAlly = false;
                    if (hit.charged()) charging = false;
                }
            }
            case BattleAction.Status status -> {
                if (status.kind() == BattleAction.StatusKind.SHIELD) {
                    if (status.side() == ALLY) shieldAlly = true;
                    else shieldWild = true;
                }
                if (status.kind() == BattleAction.StatusKind.INTERRUPTED) charging = false;
            }
            case BattleAction.Charge ignored -> charging = true;
            case BattleAction.Switch deploy -> {
                ally = deploy.incoming();
                downAlly = false;
                shieldAlly = false;
            }
            case BattleAction.Capture ignored -> wildGone = true;
        }
    }

    private void draw(BattleAction action, double t, double clock) {
        if (frame == null || ally == null) return;
        int frameWidth = (int) canvas.getWidth();
        int frameHeight = (int) canvas.getHeight();
        double w = frameWidth * PIXEL_SCALE;
        double h = frameHeight * PIXEL_SCALE;
        var g = canvas.getGraphicsContext2D();
        g.setTransform(1.0 / PIXEL_SCALE, 0, 0, 1.0 / PIXEL_SCALE, 0, 0);
        double y = h * 0.65;
        double left = w * 0.26;
        double right = w * 0.74;
        double scale = Math.min(h / 164, w / 480);
        backdrop(g, w, h, left, right, y, scale);

        double allyShift = 0;
        double wildShift = 0;
        double allyScale = 1;
        double wildScale = 1;
        double allyAlpha = 1;
        double wildAlpha = wildGone ? 0 : 1;
        boolean allyFalls = downAlly;
        boolean wildFalls = downWild;
        boolean hitAlly = false;
        boolean hitWild = false;
        Creature allyArt = ally;
        if (action instanceof BattleAction.Hit hit) {
            double lunge = Math.sin(Math.PI * t) * scale * (hit.charged() ? 30 : 46);
            double recoil = t < 0.46 ? 0 : Math.sin((t - 0.46) * 27) * (1 - t) * 26 * scale;
            if (hit.attacker() == ALLY) {
                allyShift = lunge;
                wildShift = recoil;
                wildFalls |= hit.targetHp() == 0 && t > 0.76;
                hitWild = t >= 0.48 && t < 0.62;
            } else {
                wildShift = -lunge;
                allyShift = -recoil;
                allyFalls |= hit.targetHp() == 0 && t > 0.76;
                hitAlly = t >= 0.48 && t < 0.62;
            }
        } else if (action instanceof BattleAction.Switch deploy) {
            if (t < 0.44) {
                allyAlpha = Math.max(0, 1 - t / 0.44);
                allyShift = -t * 75 * scale;
            } else {
                allyArt = deploy.incoming();
                allyFalls = false;
                allyAlpha = (t - 0.44) / 0.56;
                allyScale = 0.72 + allyAlpha * 0.28;
            }
        } else if (action instanceof BattleAction.Capture capture && t >= 0.49) {
            double close = (t - 0.49) / 0.51;
            wildAlpha *= 1 - close;
            if (capture.caught()) wildScale = Math.max(0.04, 1 - close);
            else wildShift = close * w * 0.29;
        }

        if (shieldAlly) shield(g, left + allyShift, y, scale, 0.47);
        if (shieldWild) shield(g, right + wildShift, y, scale, 0.47);
        if (charging || action instanceof BattleAction.Charge) {
            ring(g, right, y - 20 * scale, scale * (43 + Math.sin(clock * 9) * 4), LIGHT, 0.47);
        }
        actor(g, allyArt, left + allyShift, y, scale * allyScale, 1, allyFalls, hitAlly, allyAlpha, clock);
        actor(g, wild, right + wildShift, y, scale * wildScale, -1, wildFalls, hitWild, wildAlpha, clock + 1.4);

        switch (action) {
            case null -> {}
            case BattleAction.Hit hit -> hit(g, hit, left, right, y, scale, t);
            case BattleAction.Status status -> status(g, status, status.side() == ALLY ? left : right, y, scale, t);
            case BattleAction.Charge charge -> {
                ring(g, right, y - 20 * scale, (16 + t * 58) * scale, LIGHT, 1 - t * .45);
                caption(g, charge.moveName(), right, 27, LIGHT, 1);
            }
            case BattleAction.Switch ignored -> ring(g, left, y - 20 * scale, (61 - t * 21) * scale,
                    LIGHT, Math.sin(Math.PI * t));
            case BattleAction.Capture capture -> capture(g, capture, left, right, y, scale, t);
        }
        presentPixels(frameWidth, frameHeight);
    }

    private void presentPixels(int width, int height) {
        canvas.snapshot(null, frame);
        var format = PixelFormat.getIntArgbPreInstance();
        frame.getPixelReader().getPixels(0, 0, width, height, format, pixels, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int lightness = (pixels[i] >>> 8) & 0xff;
            pixels[i] = lightness >= 100 ? 0xffffffff : 0xff000000;
        }
        frame.getPixelWriter().setPixels(0, 0, width, height, format, pixels, 0, width);
    }

    private static void backdrop(GraphicsContext g, double w, double h, double left, double right,
                                 double y, double scale) {
        g.setFill(INK);
        g.fillRect(0, 0, w, h);
        double ground = pixelCoordinate(y + 25 * scale);
        baseline(g, left, ground, scale);
        baseline(g, right, ground, scale);
    }

    private static void baseline(GraphicsContext g, double x, double y, double scale) {
        double start = pixelCoordinate(x - 64 * scale);
        double end = pixelCoordinate(x + 64 * scale);
        g.setFill(LIGHT);
        for (double cell = start; cell < end; cell += 3 * PIXEL_SCALE) {
            g.fillRect(cell, y, PIXEL_SCALE, PIXEL_SCALE);
        }
    }

    private static double pixelCoordinate(double value) {
        return Math.rint(value / PIXEL_SCALE) * PIXEL_SCALE;
    }

    private static void actor(GraphicsContext g, Creature art, double x, double y, double scale,
                              int facing, boolean down, boolean impact, double alpha, double clock) {
        if (alpha <= 0) return;
        g.save();
        g.setGlobalAlpha(alpha * (down ? .70 : 1));
        if (impact) {
            g.setFill(Color.color(1, 1, 1, .42));
            g.fillOval(x - 62 * scale, y - 55 * scale, 124 * scale, 82 * scale);
        }
        g.translate(Math.rint(x), Math.rint(y + (down ? 11 * scale : 0)));
        g.scale(scale * facing, scale * (down ? 0.76 : 1));
        if (down) g.rotate(13);
        CreatureArt.draw(g, art, down || clock % 3.9 < .095);
        g.restore();
    }

    private static void hit(GraphicsContext g, BattleAction.Hit hit, double left, double right,
                            double y, double scale, double t) {
        double source = hit.attacker() == ALLY ? left : right;
        double target = hit.attacker() == ALLY ? right : left;
        double direction = Math.signum(target - source);
        Color color = LIGHT;
        if (t > .11 && t < .53) {
            double flight = (t - .11) / .42;
            if (hit.charged()) {
                double drop = Math.pow(flight, 1.5);
                bolt(g, target - (1 - drop) * 65 * scale, (y - 18 * scale) * drop,
                        1, scale * 1.8, color, Element.SPARK);
            } else {
                double x = source + (target - source) * flight;
                double rise = Math.sin(flight * Math.PI) * 20 * scale;
                bolt(g, x, y - 21 * scale - rise, direction, scale, color, hit.move().element());
            }
        }
        if (t >= .46) {
            double burst = (t - .46) / .54;
            burst(g, target, y - 22 * scale, scale * (11 + burst * 57), color, 1 - burst);
            if (hit.blocked() > 0 || hit.shieldBroken()) {
                shield(g, target, y, scale * (1 + burst * .2), (1 - burst) * .9);
            }
            String damage = hit.damage() == 0 ? "BLOCKED" : "−" + hit.damage();
            caption(g, damage, target, y - (43 + burst * 41) * scale, hit.critical() ? LIGHT : Color.WHITE,
                    Math.min(1, (1 - burst) * 2));
            if (hit.critical() || hit.effectiveness() > 1 || hit.shieldBroken()) {
                String detail = hit.shieldBroken() ? "SHIELD BREAK" : hit.critical() ? "CRITICAL" : "TYPE ADVANTAGE";
                caption(g, detail, target, y - (23 + burst * 41) * scale, color, 1 - burst * .6);
            }
        }
    }

    private static void bolt(GraphicsContext g, double x, double y, double facing, double scale,
                             Color color, Element element) {
        g.save();
        g.translate(x, y);
        g.scale(scale * facing, scale);
        g.setStroke(color);
        g.setFill(color);
        g.setLineWidth(2.7);
        switch (element) {
            case EMBER -> g.fillPolygon(new double[] {-27, -8, -11, 13, 10, 22, 4, -7},
                    new double[] {5, -4, -13, -8, -14, 0, 9, 12}, 8);
            case TIDE, GALE -> {
                g.strokeArc(-22, -14, 41, 25, 186, 260, javafx.scene.shape.ArcType.OPEN);
                g.strokeArc(-10, -8, 21, 13, 170, 255, javafx.scene.shape.ArcType.OPEN);
            }
            case BLOOM -> {
                g.rotate(-25);
                g.fillOval(-22, -6, 22, 11);
                g.fillOval(0, 0, 21, 10);
            }
            case STONE -> g.fillPolygon(new double[] {-12, -5, 12, 21, 7, -10},
                    new double[] {-5, -12, -9, 1, 11, 8}, 6);
            case SPARK -> g.strokePolyline(new double[] {-26, -5, -10, 10, 8, 23},
                    new double[] {7, -9, 2, -10, 2, -3}, 6);
            case NEUTRAL -> {
                g.strokeLine(-27, 8, 13, -12);
                g.strokeLine(-19, 15, 21, -4);
            }
        }
        g.restore();
    }

    private static void status(GraphicsContext g, BattleAction.Status status, double x, double y,
                               double s, double t) {
        String text = switch (status.kind()) {
            case SHIELD -> "SHIELD +" + status.amount();
            case HEAL -> "+" + status.amount() + " HP";
            case BOOST -> "+" + status.amount() + " POWER";
            case INTERRUPTED -> "INTERRUPTED";
        };
        ring(g, x, y - 20 * s, (23 + 26 * t) * s, LIGHT, 1 - t * .55);
        caption(g, text, x, y - (34 + 27 * t) * s, LIGHT, 1);
    }

    private static void capture(GraphicsContext g, BattleAction.Capture action, double left, double right,
                                double y, double s, double t) {
        Color color = LIGHT;
        double flight = Math.min(1, t / .46);
        double x = left + (right - left) * flight;
        double yy = y - (14 + Math.sin(flight * Math.PI) * 74) * s;
        if (t < .69 || action.caught()) {
            g.save();
            g.translate(x, yy);
            g.rotate(flight * 360 + (t > .46 && t < .73 ? Math.sin(t * 70) * 10 : 0));
            g.setFill(INK);
            g.fillRoundRect(-12 * s, -9 * s, 24 * s, 18 * s, 8, 8);
            g.setStroke(color);
            g.setLineWidth(2);
            g.strokeRoundRect(-12 * s, -9 * s, 24 * s, 18 * s, 8, 8);
            g.setFill(color);
            g.fillOval(-4 * s, -4 * s, 8 * s, 8 * s);
            g.restore();
        }
        if (t > .45) {
            double pulse = (t - .45) / .55;
            burst(g, right, yy, (13 + 47 * pulse) * s, color, 1 - pulse);
            if (t > .74) caption(g, action.caught() ? "CAPTURED" : "ESCAPED", right, y - 52 * s, color, 1);
        }
    }

    private static void shield(GraphicsContext g, double x, double y, double s, double opacity) {
        ring(g, x, y - 18 * s, 51 * s, LIGHT, opacity);
    }

    private static void ring(GraphicsContext g, double x, double y, double radius, Color color, double alpha) {
        g.setStroke(color.deriveColor(0, 1, 1, Math.max(0, alpha)));
        g.setLineWidth(3.6);
        g.strokeOval(x - radius, y - radius * 0.73, radius * 2, radius * 1.46);
    }

    private static void burst(GraphicsContext g, double x, double y, double radius, Color color, double alpha) {
        g.setFill(color.deriveColor(0, 1, 1, Math.max(0, alpha)));
        for (int i = 0; i < 10; i++) {
            double angle = i * Math.PI / 5;
            double distance = i % 2 == 0 ? radius : radius * 0.7;
            double dot = i % 2 == 0 ? 5 : 3;
            g.fillOval(x + Math.cos(angle) * distance, y + Math.sin(angle) * distance * .7, dot, dot);
        }
    }

    private static void caption(GraphicsContext g, String text, double x, double y, Color color, double alpha) {
        g.setFont(Font.font("Monospaced", FontWeight.BOLD, 20));
        g.setTextAlign(TextAlignment.CENTER);
        g.setFill(color.deriveColor(0, 1, 1, Math.max(0, alpha)));
        g.setStroke(Color.color(.04, .04, .04, Math.max(0, alpha)));
        g.setLineWidth(3.2);
        g.strokeText(text, x, y);
        g.fillText(text, x, y);
    }
}
