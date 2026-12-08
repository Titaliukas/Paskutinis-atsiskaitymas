package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.Locale;

enum AnimationAction {
    IDLE(4, 170, true),
    WALK(6, 75, true),
    JUMP_UP(2, 95, false),
    FALL(2, 90, false),
    LAND(2, 65, false),
    PRONE_ENTER(3, 60, false),
    PRONE_HOLD(1, 120, true),
    PRONE_EXIT(3, 60, false),
    MELEE(4, 48, false),
    RANGED(4, 55, false),
    EXAMINATOR_CAST(3, 100, false);

    final int frameCount;
    final long frameNanos;
    final boolean looping;

    AnimationAction(int frameCount, int frameMillis, boolean looping) {
        this.frameCount = frameCount;
        this.frameNanos = frameMillis * 1_000_000L;
        this.looping = looping;
    }

    String assetKey(String character) {
        return "ANIMATION_" + character + "_" + name();
    }

    String fileName() {
        return name().toLowerCase(Locale.ROOT) + ".png";
    }
}
