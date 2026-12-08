package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.List;

/** Shared animation data. Each player keeps its own position in the sequence. */
final class AnimationClip {
    private final List<AnimationFrame> frames;
    private final boolean looping;
    private final boolean idleFallback;
    private final long durationNanos;

    AnimationClip(List<AnimationFrame> frames, boolean looping, boolean idleFallback) {
        this.frames = List.copyOf(frames);
        if (this.frames.isEmpty()) {
            throw new IllegalArgumentException("An animation clip needs at least one frame");
        }
        this.looping = looping;
        this.idleFallback = idleFallback;
        durationNanos = this.frames.stream().mapToLong(AnimationFrame::durationNanos).reduce(0, Math::addExact);
    }

    AnimationFrame frameAt(int index) {
        return frames.get(index);
    }

    int frameCount() {
        return frames.size();
    }

    boolean looping() {
        return looping;
    }

    boolean idleFallback() {
        return idleFallback;
    }

    long durationNanos() {
        return durationNanos;
    }
}
