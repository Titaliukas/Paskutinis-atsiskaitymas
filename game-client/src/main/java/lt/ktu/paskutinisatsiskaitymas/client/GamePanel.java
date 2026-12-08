package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.geom.AffineTransform;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import javax.swing.JPanel;
import lt.ktu.paskutinisatsiskaitymas.protocol.ItemSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.NPCSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.PlayerSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.ProjectileSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.AttackSnapshot;

/** Direct Java2D renderer for immutable authoritative snapshots. All mutation occurs on the EDT. */
final class GamePanel extends JPanel {
    private static final Color SKY = new Color(38, 48, 68);
    private static final Color PLATFORM = new Color(83, 69, 55);
    private static final Color SHIELD_RING = new Color(120, 200, 255);
    private static final double SHIELD_SIZE = 20.0;
    private static final Color PROJECTILE = new Color(255, 190, 60);
    private static final Color MELEE_SWING = new Color(255, 255, 255, 150);
    private static final Color HEALTH_BACK = new Color(40, 40, 40, 200);
    private static final Color HEALTH_FILL = new Color(90, 220, 110);
    private final Map<UUID, PlayerAnimation> animationPlayers = new HashMap<>();
    private final Function<UUID, AnimationClipFactory> clipFactories;
    private final LongSupplier presentationClock;
    private final LongConsumer animationTiming;
    private final Map<String, CharacterSkin> skins = new HashMap<>();
    private final boolean debugGeometry = Boolean.getBoolean("game.debug.geometry");
    private final AssetManager assets = AssetManager.getInstance();
    private WorldSnapshot snapshot;
    private UUID localPlayerId;
    private String notification;
    private long notificationUntil;
    private final ExaminatorPresentation examinatorPresentation;
    private final NPCPresentation npcPresentation = new NPCPresentation();
    private final MatchPresentation matchPresentation = new MatchPresentation();
    /** Measures one play session: from the first snapshot until the game is cleared (disconnect or window close). */
    private final ParticleStats particleStats = new ParticleStats("gameplay");
    private final ParticleSystem particles;
    private final ParticleTriggers particleTriggers;
    private final ParticleStatsSink statsSink;
    private long lastParticleNanos;
    private long lastAnimationNanos;
    /** Composite root: the panel draws the whole HUD tree through this single element. */
    private final HudElement hud = Hud.create();
    /** Eases drawn positions between authoritative snapshots; logic below still reads {@link #snapshot}. */
    private final SnapshotInterpolator interpolator = new SnapshotInterpolator();
    // Keep interpolation, animations, and other timed presentation on the same EDT timer.
    private final javax.swing.Timer notificationTimer = new javax.swing.Timer(16, event -> refreshPresentation());

    private void refreshPresentation() {
        long now = presentationClock.getAsLong();
        boolean notificationActive = notification != null && now - notificationUntil < 0;
        if (!notificationActive) {
            notification = null;
        }
        advanceParticles(now);
        updateAnimations(null, now);
        matchPresentation.advance(now);
        if (!notificationActive && !npcPresentation.hasActiveLatch() && !particles.isActive()
                && !examinatorPresentation.isActive() && matchPresentation.banner() == null
                && !interpolator.animating(now) && !animationsRunning()) {
            notificationTimer.stop();
        }
        repaint();
    }

    private void advanceParticles(long nowNanos) {
        double seconds = lastParticleNanos == 0 ? 0.0 : Math.min(0.1, (nowNanos - lastParticleNanos) / 1e9);
        lastParticleNanos = nowNanos;
        examinatorPresentation.advance(Math.max(0.0, seconds));
        particles.update(Math.max(0.0, seconds));
    }

    private void advanceAnimations(long nowNanos) {
        long elapsed = lastAnimationNanos == 0 ? 0 : nowNanos - lastAnimationNanos;
        lastAnimationNanos = nowNanos;
        for (PlayerAnimation player : animationPlayers.values()) {
            player.playback().advance(elapsed);
            if (player.finishOneShot()) {
                player.selectClip();
            }
        }
    }

    private void acceptAnimations(WorldSnapshot world) {
        animationPlayers.keySet().removeIf(id -> world.players().stream().noneMatch(p -> id.equals(p.playerId())));
        for (PlayerSnapshot player : world.players()) {
            PlayerAnimation animation = animationPlayers.get(player.playerId());
            if (animation == null || !animation.character().equals(player.character())) {
                animation = new PlayerAnimation(player, clipFactories.apply(player.playerId()));
                animationPlayers.put(player.playerId(), animation);
            }
            boolean examinatorFlying = world.examinators().stream().anyMatch(ability ->
                    ability.ownerId().equals(player.playerId()) && "FLY".equals(ability.phase()));
            animation.accept(player, world.tick(), examinatorFlying);
            animation.selectClip();
        }
    }

    private void updateAnimations(WorldSnapshot world, long now) {
        long start = animationTiming == null ? 0 : System.nanoTime();
        advanceAnimations(now);
        if (world != null) {
            acceptAnimations(world);
        }
        if (animationTiming != null) {
            animationTiming.accept(System.nanoTime() - start);
        }
    }

    PlayerAnimation animationFor(UUID id) {
        return animationPlayers.get(id);
    }

    void advancePresentation() {
        refreshPresentation();
    }

    private boolean animationsRunning() {
        return animationPlayers.values().stream().anyMatch(player -> player.playback().animating());
    }

    GamePanel() {
        this(ParticleStatsSink.NONE);
    }

    /** {@code statsSink} receives the particle measurements of each finished play session. */
    GamePanel(ParticleStatsSink statsSink) {
        this(statsSink, id -> AnimationClipFactory.shared(), System::nanoTime, new Random(), null);
    }

    /** Allows an EDT replay to supply the clock, per-player clip ownership and timing sink. */
    GamePanel(ParticleStatsSink statsSink, Function<UUID, AnimationClipFactory> clipFactories,
            LongSupplier presentationClock, Random random, LongConsumer animationTiming) {
        this.statsSink = statsSink;
        this.clipFactories = clipFactories;
        this.presentationClock = presentationClock;
        this.animationTiming = animationTiming;
        particles = new ParticleSystem(random, ParticleSystem.DEFAULT_MAX_PARTICLES, particleStats);
        particleTriggers = new ParticleTriggers(particles);
        examinatorPresentation = new ExaminatorPresentation(particles, presentationClock);
        setPreferredSize(new Dimension(960, 540));
        setMinimumSize(new Dimension(640, 360));
        setFocusable(true);
        setFocusTraversalKeysEnabled(false);
        setBackground(Color.BLACK);
        notificationTimer.setRepeats(true);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                requestFocusInWindow();
            }
        });
    }

    void showNotification(String text) {
        notification = text;
        notificationUntil = System.nanoTime() + 4_000_000_000L;
        notificationTimer.restart();
        repaint();
    }

    /** Lets particle effects react to server notifications that snapshots alone cannot attribute. */
    void onGameEvent(String kind, String text) {
        if ("ITEM_COLLECTED".equals(kind)) {
            particleTriggers.itemCollected(text, snapshot, System.nanoTime());
        }
    }

    void setLocalPlayerId(UUID playerId) {
        localPlayerId = playerId;
        repaint();
    }

    boolean setSnapshot(WorldSnapshot value) {
        if (snapshot != null) {
            if (value.tick() < snapshot.tick() || value.match().round() < snapshot.match().round()) {
                return false;
            }
            if (value.match().round() > snapshot.match().round()) {
                clearPresentation();
            }
        }
        if (!particleStats.running()) {
            particleStats.start();
        }
        long now = presentationClock.getAsLong();
        particleTriggers.process(snapshot, value, now);
        advanceParticles(now);
        updateAnimations(value, now);
        snapshot = value;
        interpolator.accept(value, now);
        npcPresentation.update(value.npcs());
        examinatorPresentation.update(value.examinators());
        matchPresentation.accept(value.match(), now);
        if (npcPresentation.hasActiveLatch() || particles.isActive() || examinatorPresentation.isActive()
                || matchPresentation.banner() != null || interpolator.animating(now) || animationsRunning()) {
            notificationTimer.start();
        }
        repaint();
        return true;
    }

    boolean presentationRunning() { return notificationTimer.isRunning(); }

    void clearGame() {
        if (particleStats.running()) {
            statsSink.publish(particleStats.finish(
                    Map.of(ParticleStats.PARTICLE_CAP, String.valueOf(ParticleSystem.DEFAULT_MAX_PARTICLES))));
        }
        clearPresentation();
        localPlayerId = null;
        repaint();
    }

    private void clearPresentation() {
        snapshot = null;
        interpolator.clear();
        matchPresentation.clear();
        npcPresentation.clear();
        examinatorPresentation.clear();
        particles.clear();
        particleTriggers.reset();
        lastParticleNanos = 0;
        animationPlayers.clear();
        lastAnimationNanos = 0;
        notificationTimer.stop();
        notification = null;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        long frameStart = System.nanoTime();
        WorldSnapshot view = interpolator.sample(presentationClock.getAsLong());
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (view == null) {
                drawCentered(g, "Waiting for arena\u2026", getWidth(), getHeight());
                return;
            }
            double scale = Math.min(getWidth() / view.arena().width(),
                    getHeight() / view.arena().height());
            double arenaWidth = view.arena().width() * scale;
            double arenaHeight = view.arena().height() * scale;
            double offsetX = (getWidth() - arenaWidth) / 2.0;
            double offsetY = (getHeight() - arenaHeight) / 2.0;

            g.setColor(SKY);
            g.fill(new Rectangle2D.Double(offsetX, offsetY, arenaWidth, arenaHeight));
            Image background = assets.arenaBackground(view.arena().arenaType());
            if (background != null) {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                AffineTransform transform = AffineTransform.getTranslateInstance(offsetX, offsetY);
                transform.scale(arenaWidth / background.getWidth(null), arenaHeight / background.getHeight(null));
                g.drawImage(background, transform, null);
            }
            if (background == null) {
                g.setColor(PLATFORM);
                g.setStroke(new BasicStroke(1));
                view.arena().platforms().forEach(platform -> {
                    Rectangle2D bounds = new Rectangle2D.Double(offsetX + platform.x() * scale,
                            offsetY + platform.y() * scale, platform.width() * scale, platform.height() * scale);
                    g.fill(bounds);
                });
            }
            Graphics2D world = (Graphics2D) g.create();
            try {
                world.translate(offsetX, offsetY);
                world.scale(scale, scale);
                ArenaGeometryRenderer.draw(world, view.arena(), debugGeometry);
                drawSpawnMarkers(world);
            } finally {
                world.dispose();
            }
            for (PlayerSnapshot player : view.players()) {
                drawPlayer(g, player, scale, offsetX, offsetY);
            }
            for (NPCSnapshot npc : view.npcs()) {
                drawNPC(g, npc, scale, offsetX, offsetY);
            }
            for (ItemSnapshot item : view.items()) {
                drawItem(g, item, scale, offsetX, offsetY);
            }
            for (AttackSnapshot attack : view.attacks()) {
                drawAttack(g, attack, scale, offsetX, offsetY);
            }
            for (ProjectileSnapshot projectile : view.projectiles()) {
                drawProjectile(g, projectile, scale, offsetX, offsetY);
            }
            Graphics2D effects = (Graphics2D) g.create();
            try {
                effects.translate(offsetX, offsetY);
                effects.scale(scale, scale);
                Rectangle2D arenaBounds = new Rectangle2D.Double(0, 0,
                        view.arena().width(), view.arena().height());
                Graphics2D ability = (Graphics2D) effects.create();
                try {
                    ability.clip(arenaBounds);
                    examinatorPresentation.draw(ability, assets);
                } finally {
                    ability.dispose();
                }
                particles.draw(effects, arenaBounds);
            } finally {
                effects.dispose();
            }
            String message = view.match().outcome() != null ? null : notification;
            hud.draw(g, new HudContext(getWidth(), getHeight(), view, localPlayerId, message, assets,
                    matchPresentation.banner()));
        } finally {
            g.dispose();
            particleStats.recordFrame(System.nanoTime() - frameStart);
        }
    }

    private void drawSpawnMarkers(Graphics2D world) {
        Image marker = assets.stateImage(StateArt.NPC_SPAWN_MARKER);
        if (marker == null) {
            return;
        }
        int size = 80;
        for (var spawn : snapshot.match().upcomingSpawns()) {
            world.drawImage(marker, (int) Math.round(spawn.x() - size / 2.0),
                    (int) Math.round(spawn.y() - size / 2.0), size, size, null);
        }
    }

    private void drawPlayer(Graphics2D g, PlayerSnapshot player, double scale, double offsetX, double offsetY) {
        Rectangle2D body = new Rectangle2D.Double(
                offsetX + player.x() * scale,
                offsetY + player.y() * scale,
                player.width() * scale,
                player.height() * scale);
        PlayerAnimation animation = animationPlayers.get(player.playerId());
        boolean facesRight = animation.facesRight();

        if (player.grounded() && ArenaGeometryRenderer.supported(snapshot.arena(), player.x(),
                player.y() + player.height(), player.width())) {
            drawContactShadow(g, body);
        }
        CharacterSkin skin = skinFor(player.character());
        boolean rotateToProne = player.prone() && animation.playback().idleFallback();
        CharacterPose.draw(g, skin == null ? null : skin.body(), body, facesRight,
                animation.playback().currentFrame(), rotateToProne,
                CharacterPalette.accent(player.character()));
        body = CharacterPose.bounds(body, rotateToProne || animation.action() == AnimationAction.PRONE_HOLD);

        g.setColor(Color.WHITE);
        String label = player.nickname() + (player.playerId().equals(localPlayerId) ? " (you)" : "");
        g.drawString(label, (int) body.getX(), (int) body.getY() - 6);
        if (player.shielded()) {
            drawShieldIconAboveHead(g, body, scale, facesRight);
        }
        if (player.slowed()) {
            g.setColor(new Color(255, 210, 100));
            g.drawString("\u22125% speed", (int) body.getX(), (int) body.getMaxY() + 14);
        }
        drawHealthBar(g, body, player.health(), player.maxHealth());
    }

    /** The attacker's skin draws the attack; attacks from departed or unknown characters keep the plain shapes. */
    private void drawAttack(Graphics2D g, AttackSnapshot attack, double scale, double offsetX, double offsetY) {
        Rectangle2D bounds = new Rectangle2D.Double(
                offsetX + attack.x() * scale,
                offsetY + attack.y() * scale,
                attack.width() * scale,
                attack.height() * scale);
        boolean ranged = "RANGED".equals(attack.type());
        boolean facesRight = attack.direction() > 0;
        CharacterSkin skin = snapshot.players().stream()
                .filter(player -> player.playerId().equals(attack.sourceId()))
                .findFirst()
                .map(player -> skinFor(player.character()))
                .orElse(null);
        if (skin != null && ranged) {
            skin.projectile().draw(g, bounds, facesRight);
        } else if (skin != null) {
            skin.melee().draw(g, bounds, facesRight);
        } else if (ranged) {
            g.setColor(PROJECTILE);
            g.fill(new Ellipse2D.Double(bounds.getX(), bounds.getY(), bounds.getWidth(), bounds.getHeight()));
        } else {
            g.setColor(MELEE_SWING);
            g.fill(bounds);
        }
    }

    /** Builds each character's renderer family once, from that character's factory; null for unknown names. */
    private CharacterSkin skinFor(String character) {
        CharacterFactory factory = CharacterFactories.forCharacter(character);
        return factory == null ? null : skins.computeIfAbsent(character, name -> CharacterSkin.from(factory));
    }

    private void drawHealthBar(Graphics2D g, Rectangle2D body, int health, int maxHealth) {
        double barHeight = 5.0;
        double barY = body.getY() - 22.0;
        double fraction = (double) health / maxHealth;
        g.setColor(HEALTH_BACK);
        g.fill(new Rectangle2D.Double(body.getX(), barY, body.getWidth(), barHeight));
        g.setColor(HEALTH_FILL);
        g.fill(new Rectangle2D.Double(body.getX(), barY, body.getWidth() * fraction, barHeight));
    }

    private void drawNPC(Graphics2D g, NPCSnapshot npc, double scale, double offsetX, double offsetY) {
        if (ArenaGeometryRenderer.supported(snapshot.arena(), npc.x(), npc.y() + npc.height(), npc.width())) {
            drawContactShadow(g, new Rectangle2D.Double(offsetX + npc.x() * scale, offsetY + npc.y() * scale,
                    npc.width() * scale, npc.height() * scale));
        }
        NPCPresentation.PoseStyle style = npcPresentation.style(npc);
        Image image = assets.getImage(style.assetKey());
        if (image == null) {
            style = NPCPresentation.patrolStyle();
            image = assets.getImage(style.assetKey());
        }
        if (image != null) {
            Rectangle2D bounds = style.bounds(npc, image, scale, offsetX, offsetY);
            drawCharacterImage(g, image, bounds, npc.facingRight());
        } else {
            g.setColor(new Color(92, 201, 130));
            g.fill(new Rectangle2D.Double(offsetX + npc.x() * scale, offsetY + npc.y() * scale,
                    npc.width() * scale, npc.height() * scale));
        }
        g.setColor(new Color(150, 240, 175));
        // The label always reports server activity, even during a latched ATTACK image.
        g.drawString("NPC " + npc.id() + " " + (npc.stunned() ? "STUNNED" : npc.activity()),
                (int) (offsetX + npc.x() * scale), (int) (offsetY + npc.y() * scale) - 7);
    }

    @Override
    public void removeNotify() {
        notificationTimer.stop();
        super.removeNotify();
    }

    private void drawProjectile(Graphics2D graphics, ProjectileSnapshot projectile,
            double scale, double offsetX, double offsetY) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.translate(offsetX + projectile.x() * scale, offsetY + projectile.y() * scale);
            g.rotate(Math.atan2(projectile.velocityY(), projectile.velocityX()));
            g.scale(scale, scale);
            if (projectile.projectileType().equals("BOOK")) {
                g.setColor(new Color(170, 65, 60));
                g.fillRoundRect(-7, -8, 14, 16, 2, 2);
                g.setColor(new Color(255, 243, 210));
                g.fillRect(-4, -5, 9, 11);
                g.setColor(new Color(110, 42, 40));
                g.drawLine(-5, -7, -5, 7);
            } else {
                g.setColor(new Color(255, 243, 210));
                g.fillRoundRect(-9, -6, 18, 12, 5, 5);
                g.setColor(new Color(176, 141, 85));
                g.drawOval(-9, -6, 4, 12);
                g.drawOval(5, -6, 4, 12);
                g.setColor(new Color(190, 55, 55));
                g.fillRect(-2, -6, 4, 12);
                g.fillPolygon(new int[]{-2, 0, 3}, new int[]{4, 10, 4}, 3);
            }
            g.setColor(projectile.returning() ? Color.CYAN : new Color(25, 25, 35));
            g.drawRoundRect(-10, -10, 20, 20, 5, 5);
        } finally {
            g.dispose();
        }
    }

    private void drawCharacterImage(Graphics2D g, Image icon, Rectangle2D body, boolean facesRight) {
        SpriteDrawing.draw(g, icon, body, facesRight);
    }

    private void drawContactShadow(Graphics2D g, Rectangle2D body) {
        g.setColor(new Color(13, 20, 24, 65));
        double height = body.getHeight() / 16;
        g.fill(new Ellipse2D.Double(body.getCenterX() - body.getWidth() * 0.34,
                body.getMaxY() - height / 2, body.getWidth() * 0.68, height));
    }

    private void drawShieldIconAboveHead(Graphics2D g, Rectangle2D body, double scale, boolean facesRight) {
        double iconSize = SHIELD_SIZE * scale;
        double centerX = body.getCenterX() + body.getWidth() * 0.75 * (facesRight ? 1 : -1);
        double centerY = body.getY() - iconSize / 2 - 3 * scale;

        Image icon = assets.getImage("SHIELD");
        if (icon != null) {
            g.drawImage(icon, (int) Math.round(centerX - iconSize / 2),
                    (int) Math.round(centerY - iconSize / 2),
                    (int) Math.round(iconSize), (int) Math.round(iconSize), null);
        } else {
            g.setColor(SHIELD_RING);
            g.fill(new Ellipse2D.Double(centerX - iconSize / 2, centerY - iconSize / 2, iconSize, iconSize));
        }
    }
    private void drawItem(Graphics2D g2d, ItemSnapshot item, double scale, double offsetX, double offsetY) {
        g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        double itemSize = 22.0;
        int width = (int) Math.round(itemSize * scale);
        int height = (int) Math.round(itemSize * scale);

        int x = (int) Math.round(offsetX + (item.x() - itemSize / 2.0) * scale);
        int y = (int) Math.round(offsetY + (item.y() - itemSize / 2.0) * scale);

        Image icon = assets.getImage(item.type());

        if (icon != null) {
            g2d.drawImage(icon, x, y, width, height, null);
        } else {
            g2d.setColor(Color.YELLOW);
            g2d.fill(new Ellipse2D.Double(x, y, width, height));
        }
    }

    private void drawCentered(Graphics2D g, String text, int width, int height) {
        g.setColor(Color.LIGHT_GRAY);
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, (width - metrics.stringWidth(text)) / 2,
                (height + metrics.getAscent()) / 2);
    }
}
