package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyMember;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyState;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.Outcome;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.Participant;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.Phase;
import lt.ktu.paskutinisatsiskaitymas.protocol.MatchSnapshot.SpawnPoint;
import lt.ktu.paskutinisatsiskaitymas.protocol.WorldSnapshot;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MatchPresentationTest {
    private static final long SECOND = 1_000_000_000;
    private static final Participant FIRST = new Participant(UUID.randomUUID(), "Ąžuolas");
    private static final Participant SECOND_PLAYER = new Participant(UUID.randomUUID(), "Živilė");

    @Test
    void repeatedSnapshotsPlayFightWavesAndEachEliminationOnce() {
        var presentation = new MatchPresentation();
        presentation.accept(match(Phase.COUNTDOWN, 1, 0), 0);
        var wave = match(Phase.NPC_WAVE, 0, 1);
        presentation.accept(wave, SECOND);
        assertEquals(StateArt.FIGHT, presentation.banner().art());
        presentation.accept(wave, 2 * SECOND - 1);
        assertEquals(StateArt.FIGHT, presentation.banner().art());
        var bothEliminated = new MatchSnapshot(Phase.NPC_WAVE, 0, 1, List.of(), List.of(FIRST, SECOND_PLAYER), null);
        presentation.accept(bothEliminated, 2 * SECOND);
        assertEquals(new MatchPresentation.Banner(StateArt.WAVE_START, "1"), presentation.banner());
        presentation.accept(bothEliminated, 3 * SECOND);
        assertEquals(new MatchPresentation.Banner(StateArt.PLAYER_ELIMINATED, FIRST.nickname()), presentation.banner());
        presentation.accept(bothEliminated, 5 * SECOND - 1);
        assertEquals(FIRST.nickname(), presentation.banner().text());
        presentation.accept(bothEliminated, 5 * SECOND);
        assertEquals(new MatchPresentation.Banner(StateArt.PLAYER_ELIMINATED, SECOND_PLAYER.nickname()),
                presentation.banner());
        presentation.accept(bothEliminated, 7 * SECOND);
        assertNull(presentation.banner());
        assertTrue(MatchOverlayElement.isSpectator(bothEliminated, FIRST.playerId()));

        var nextWave = match(Phase.NPC_WAVE, 0, 2);
        presentation.accept(nextWave, 8 * SECOND);
        assertEquals(new MatchPresentation.Banner(StateArt.WAVE_START, "2"), presentation.banner());
        presentation.accept(new MatchSnapshot(Phase.FINISHED, 2, 2, List.of(), List.of(FIRST, SECOND_PLAYER),
                new Outcome(null)), 8 * SECOND + 1);
        assertNull(presentation.banner());
        presentation.clear();
        presentation.accept(match(Phase.COUNTDOWN, 1, 0), 9 * SECOND);
        presentation.accept(wave, 10 * SECOND);
        assertEquals(StateArt.FIGHT, presentation.banner().art());
        presentation.accept(bothEliminated, 12 * SECOND);
        presentation.advance(13 * SECOND);
        assertEquals(FIRST.nickname(), presentation.banner().text());
    }

    @Test
    void selectsAuthoritativePhaseWinnerAndSpectatorArt() {
        assertEquals(StateArt.STARTING, MatchOverlayElement.phaseBanner(match(Phase.STARTING, 2, 0), null).art());
        assertEquals(StateArt.COUNTDOWN_3, MatchOverlayElement.phaseBanner(match(Phase.COUNTDOWN, 2.01, 0), null).art());
        assertEquals(StateArt.COUNTDOWN_2, MatchOverlayElement.phaseBanner(match(Phase.COUNTDOWN, 2, 0), null).art());
        assertEquals(StateArt.COUNTDOWN_1, MatchOverlayElement.phaseBanner(match(Phase.COUNTDOWN, 0.01, 0), null).art());
        assertEquals(new MatchPresentation.Banner(StateArt.COOLDOWN, "4 s"),
                MatchOverlayElement.phaseBanner(match(Phase.COOLDOWN, 3.1, 1), null));
        assertEquals(new MatchPresentation.Banner(StateArt.WAVE_WARNING, "8"),
                MatchOverlayElement.phaseBanner(match(Phase.WAVE_WARNING, 1.1, 7), null));
        assertNull(MatchOverlayElement.phaseBanner(match(Phase.TRAINING, 0, 0), FIRST.playerId()));

        var finished = new MatchSnapshot(Phase.FINISHED, 2, 1, List.of(), List.of(SECOND_PLAYER), new Outcome(FIRST));
        assertEquals(new MatchPresentation.Banner(StateArt.VICTORY, FIRST.nickname()),
                MatchOverlayElement.phaseBanner(finished, FIRST.playerId()));
        assertEquals(new MatchPresentation.Banner(StateArt.DEFEAT, FIRST.nickname()),
                MatchOverlayElement.phaseBanner(finished, SECOND_PLAYER.playerId()));
        assertFalse(MatchOverlayElement.isSpectator(finished, SECOND_PLAYER.playerId()));
        var noWinner = new MatchSnapshot(Phase.FINISHED, 2, 1, List.of(), List.of(FIRST, SECOND_PLAYER), new Outcome(null));
        assertEquals(StateArt.NO_WINNER, MatchOverlayElement.phaseBanner(noWinner, FIRST.playerId()).art());
    }

    @Test
    void winnerNicknameFitsItsPngFieldAtAResizedAspectRatioAndSpectatorBadgeRenders() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var namedWinner = new Participant(FIRST.playerId(), "ŽŪĄČĘĖĮŠ".repeat(4));
            var finished = new MatchSnapshot(Phase.FINISHED, 2, 1, List.of(), List.of(), new Outcome(namedWinner));
            BufferedImage rendered = hudImage(finished, namedWinner.playerId());
            BufferedImage base = new BufferedImage(800, 500, BufferedImage.TYPE_INT_ARGB);
            var g = base.createGraphics();
            try {
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                        java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(AssetManager.getInstance().stateImage(StateArt.VICTORY), 0, 25, 800, 450, null);
            } finally {
                g.dispose();
            }
            assertDifferencesWithin(base, rendered, List.of(new Rectangle(283, 334, 234, 25)), 1);

            var spectating = new MatchSnapshot(Phase.NPC_WAVE, 0, 1, List.of(), List.of(FIRST), null);
            assertDifferencesWithin(hudImage(spectating, SECOND_PLAYER.playerId()), hudImage(spectating, FIRST.playerId()),
                    List.of(new Rectangle(300, 437, 200, 53)), 1);
        });
    }

    @Test
    void warningMarkersRenderAtTheTwoServerLocationsThroughTheGamePanel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new GamePanel();
            panel.setSize(800, 500);
            try {
                panel.setSnapshot(world(match(Phase.WAVE_WARNING, 2, 1)));
                BufferedImage unmarked = panelImage(panel);
                panel.setSnapshot(world(new MatchSnapshot(Phase.WAVE_WARNING, 2, 1,
                        List.of(new SpawnPoint(360, 151), new SpawnPoint(580, 357)), List.of(), null)));
                assertDifferencesWithin(unmarked, panelImage(panel), List.of(new Rectangle(266, 117, 68, 68),
                        new Rectangle(449, 289, 68, 68)), 500);
            } finally {
                panel.clearGame();
            }
        });
    }

    @Test
    void statsControlsUseServerConfirmedReadinessAndKeepTheFinalResult() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<Boolean> guestRequests = new ArrayList<>();
            List<String> hostRequests = new ArrayList<>();
            var panel = new PostMatchStatsPanel(guestRequests::add, () -> hostRequests.add("restart"));
            var stats = new MatchSnapshot(Phase.POST_MATCH_STATS, 0, 3, List.of(), List.of(FIRST), new Outcome(null));
            panel.showResult(stats, FIRST.playerId());
            assertTrue(components(panel).anyMatch(child -> child.getAccessibleContext() != null
                    && "No winner".equals(child.getAccessibleContext().getAccessibleName())));
            assertTrue(components(panel).anyMatch(child -> child instanceof JLabel label
                    && label.getText().equals("3")));

            var members = List.of(new LobbyMember(FIRST.playerId(), 0, FIRST.nickname(), "GOGIS"),
                    new LobbyMember(SECOND_PLAYER.playerId(), 1, SECOND_PLAYER.nickname(), "VACIJUS"));
            var unready = new LobbyState("ABC123", FIRST.playerId(), LobbyState.Phase.RUNNING, members);
            var ready = new LobbyState("ABC123", FIRST.playerId(), LobbyState.Phase.RUNNING, members, ArenaId.COMBAT,
                    List.of(SECOND_PLAYER.playerId()));
            panel.showReadiness(unready, SECOND_PLAYER.playerId());
            JButton readyButton = button(panel, "Ready");
            readyButton.doClick(0);
            assertEquals(List.of(true), guestRequests);
            assertEquals("Ready", readyButton.getText());
            panel.showReadiness(ready, SECOND_PLAYER.playerId());
            assertEquals("Unready", readyButton.getText());
            readyButton.doClick(0);
            assertEquals(List.of(true, false), guestRequests);

            panel.showReadiness(unready, FIRST.playerId());
            JButton playAgain = button(panel, "Play Again");
            assertFalse(readyButton.isVisible());
            assertFalse(playAgain.isEnabled());
            panel.showReadiness(ready, FIRST.playerId());
            assertTrue(playAgain.isEnabled());
            assertTrue(components(panel).anyMatch(child -> child instanceof JLabel label
                    && label.getText().equals("Ready guests · 1")));
            playAgain.doClick(0);
            assertEquals(List.of("restart"), hostRequests);
        });
    }

    private static JButton button(Container panel, String text) {
        return components(panel).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Container panel) {
        return Arrays.stream(panel.getComponents()).flatMap(child -> child instanceof Container container
                ? Stream.concat(Stream.of(child), components(container)) : Stream.of(child));
    }

    private static MatchSnapshot match(Phase phase, double seconds, int wave) {
        return new MatchSnapshot(phase, seconds, wave, List.of(), List.of(), null);
    }

    private static WorldSnapshot world(MatchSnapshot match) {
        return new WorldSnapshot(1, new ArenaSnapshot("combat", 960, 540, List.of()),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), match);
    }

    private static BufferedImage hudImage(MatchSnapshot match, UUID localId) {
        BufferedImage image = new BufferedImage(800, 500, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            new MatchOverlayElement().draw(g, new HudContext(800, 500, world(match), localId, null,
                    AssetManager.getInstance()));
        } finally {
            g.dispose();
        }
        return image;
    }

    private static BufferedImage panelImage(GamePanel panel) {
        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            panel.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void assertDifferencesWithin(BufferedImage before, BufferedImage after, List<Rectangle> bounds,
            int minimumChangedPixels) {
        int[] changes = new int[bounds.size()];
        for (int y = 0; y < before.getHeight(); y++) {
            for (int x = 0; x < before.getWidth(); x++) {
                if (before.getRGB(x, y) != after.getRGB(x, y)) {
                    int i = 0;
                    while (i < bounds.size() && !bounds.get(i).contains(x, y)) {
                        i++;
                    }
                    assertTrue(i < bounds.size(), "Pixel changed outside the expected field at " + x + ", " + y);
                    changes[i]++;
                }
            }
        }
        for (int count : changes) {
            assertTrue(count >= minimumChangedPixels);
        }
    }
}
