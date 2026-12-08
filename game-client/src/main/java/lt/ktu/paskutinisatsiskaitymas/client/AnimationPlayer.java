package lt.ktu.paskutinisatsiskaitymas.client;

/** The playback cursor of one displayed player. */
final class AnimationPlayer {
    private AnimationClip clip;
    private int frameIndex;
    private long elapsedNanos;
    private boolean oneShotComplete;

    void selectClip(AnimationClip clip) {
        if (this.clip != clip) {
            this.clip = clip;
            restart();
        }
    }

    void restart() {
        frameIndex = 0;
        elapsedNanos = 0;
        oneShotComplete = false;
    }

    void advance(long deltaNanos) {
        if (clip == null || deltaNanos <= 0 || oneShotComplete) {
            return;
        }
        if (clip.looping()) {
            deltaNanos %= clip.durationNanos();
        }
        while (deltaNanos >= currentFrame().durationNanos() - elapsedNanos) {
            deltaNanos -= currentFrame().durationNanos() - elapsedNanos;
            elapsedNanos = 0;
            if (frameIndex + 1 < clip.frameCount()) {
                frameIndex++;
            } else if (clip.looping()) {
                frameIndex = 0;
            } else {
                oneShotComplete = true;
                return;
            }
        }
        elapsedNanos += deltaNanos;
    }

    AnimationFrame currentFrame() {
        return clip == null ? null : clip.frameAt(frameIndex);
    }

    int frameIndex() {
        return frameIndex;
    }

    boolean idleFallback() {
        return clip == null || clip.idleFallback();
    }

    boolean oneShotComplete() {
        return clip == null || oneShotComplete;
    }

    boolean animating() {
        return clip != null && (clip.looping() ? clip.frameCount() > 1 : !oneShotComplete);
    }
}
