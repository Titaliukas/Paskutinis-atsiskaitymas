package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.util.function.Supplier;
import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;

/** A dense Java2D scene using the production frames, playback cursors and body renderer family. */
final class AnimationStressScene {
    static final int COLUMNS = 64;
    static final int ROWS = 32;
    static final int ENTITIES = COLUMNS * ROWS;
    static final int ACTION_FRAMES = 36;
    private static final AnimationAction[] ACTIONS = {
        AnimationAction.IDLE, AnimationAction.WALK, AnimationAction.JUMP_UP, AnimationAction.FALL,
        AnimationAction.MELEE, AnimationAction.RANGED, AnimationAction.EXAMINATOR_CAST, AnimationAction.PRONE_HOLD
    };
    static final int CYCLE_FRAMES = ACTIONS.length * ACTION_FRAMES;

    private record Entity(String character, BodyRenderer body, Rectangle2D bounds, boolean facesRight,
                          AnimationClipFactory clips, AnimationPlayer player) { }

    private final Entity[] entities = new Entity[ENTITIES];
    private final Supplier<AnimationClipFactory> factories;

    AnimationStressScene(Supplier<AnimationClipFactory> factories) {
        this.factories = factories;
    }

    void prepare() {
        var names = SelectCharacter.CHARACTERS;
        var bodies = names.stream().map(name -> CharacterFactories.forCharacter(name).createBodyRenderer()).toList();
        for (int i = 0; i < ENTITIES; i++) {
            int character = i / COLUMNS % names.size();
            int col = i % COLUMNS;
            int row = i / COLUMNS;
            double x = col * ((double) AnimationFlyweightBenchmark.WIDTH / COLUMNS) + 2;
            double y = row * ((double) AnimationFlyweightBenchmark.HEIGHT / ROWS) + 1;
            var clips = factories.get();
            String name = names.get(character);
            for (AnimationAction action : ACTIONS) {
                clips.getClip(name, action.name());
            }
            entities[i] = new Entity(name, bodies.get(character), new Rectangle2D.Double(x, y, 10, 14),
                    col % 2 == 0, clips, new AnimationPlayer());
        }
    }

    void update(int frame) {
        boolean select = frame % ACTION_FRAMES == 0;
        for (int i = 0; i < entities.length; i++) {
            Entity entity = entities[i];
            if (select) {
                // A fixed phase offset ensures that several different actions animate on every frame.
                int action = (frame / ACTION_FRAMES + i % ACTIONS.length) % ACTIONS.length;
                entity.player().selectClip(entity.clips().getClip(entity.character(), ACTIONS[action].name()));
            }
            entity.player().advance(AnimationFlyweightBenchmark.STEP_NANOS);
        }
    }

    void draw(Graphics2D g) {
        g.setColor(new Color(29, 38, 53));
        g.fillRect(0, 0, AnimationFlyweightBenchmark.WIDTH, AnimationFlyweightBenchmark.HEIGHT);
        for (Entity entity : entities) {
            CharacterPose.draw(g, entity.body(), entity.bounds(), entity.facesRight(), entity.player().currentFrame(),
                    false, Color.GRAY);
        }
    }

    void describeFrame(StringBuilder state) {
        for (Entity entity : entities) {
            state.append(entity.player().frameIndex()).append(',');
        }
    }
}
