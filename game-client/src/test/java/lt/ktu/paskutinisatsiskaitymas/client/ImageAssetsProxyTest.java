package lt.ktu.paskutinisatsiskaitymas.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ImageAssetsProxyTest {
    private static final class RecordingAssets implements ImageAssets {
        final List<String> requests = new ArrayList<>();

        @Override
        public Image getImage(String key) {
            requests.add(key);
            return "MISSING".equals(key) ? null : new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        }
    }

    @Test
    void realSubjectServesEveryCatalogKeyAndCountsOnlyDecodedFiles() {
        ClasspathImageAssets real = new ClasspathImageAssets();
        for (String key : ClasspathImageAssets.keys()) {
            assertNotNull(real.getImage(key), key);
        }
        assertNull(real.getImage("UNKNOWN"));
        assertNull(real.getImage(null));
        assertTrue(real.decodedCount() >= ClasspathImageAssets.keys().size() - 4);
    }

    @Test
    void virtualProxyDecodesNothingAtConstructionAndOncePerKey() {
        ClasspathImageAssets real = new ClasspathImageAssets();
        VirtualImageAssetsProxy virtual = new VirtualImageAssetsProxy(real);
        assertEquals(0, real.decodedCount());
        Image first = virtual.getImage("SHIELD");
        assertEquals(1, real.decodedCount());
        assertSame(first, virtual.getImage("SHIELD"));
        assertEquals(1, real.decodedCount());
        assertNull(virtual.getImage("UNKNOWN"));
        assertNull(virtual.getImage(null));
    }

    @Test
    void virtualPortraitSharesTheSourceDecode() {
        ClasspathImageAssets real = new ClasspathImageAssets();
        VirtualImageAssetsProxy virtual = new VirtualImageAssetsProxy(real);
        Image portrait = virtual.getImage("GOGIS_PORTRAIT");
        assertNotNull(portrait);
        assertEquals(1, real.decodedCount());
        assertNotNull(virtual.getImage("ANIMATION_GOGIS_IDLE"));
        assertEquals(1, real.decodedCount());
        assertSame(portrait, virtual.getImage("GOGIS_PORTRAIT"));
    }

    @Test
    void eagerBaselineDecodesTheWholeCatalogUpFront() {
        ClasspathImageAssets real = new ClasspathImageAssets();
        EagerImageAssets eager = new EagerImageAssets(real);
        assertEquals(ClasspathImageAssets.keys().size() - 4, real.decodedCount());
        for (String key : ClasspathImageAssets.keys()) {
            assertNotNull(eager.getImage(key), key);
        }
        long decoded = real.decodedCount();
        eager.getImage("SHIELD");
        assertEquals(decoded, real.decodedCount());
    }

    @Test
    void protectionProxyBlocksHostileKeysWithoutTouchingTheDelegate() {
        RecordingAssets delegate = new RecordingAssets();
        ProtectionImageAssetsProxy protection = new ProtectionImageAssetsProxy(delegate, Set.of("SHIELD", "MISSING"));
        for (String hostile : new String[] {"../../etc/passwd", "shield", "OTHER", "", null, "A".repeat(80)}) {
            assertNull(protection.getImage(hostile), String.valueOf(hostile));
        }
        assertTrue(delegate.requests.isEmpty());
        assertEquals(6, protection.denials());
        assertNotNull(protection.getImage("SHIELD"));
        assertEquals(List.of("SHIELD"), delegate.requests);
        assertNull(protection.getImage("MISSING"));
        assertEquals(6, protection.denials());
    }

    @Test
    void protectionAllowsEveryRealCatalogKey() {
        ProtectionImageAssetsProxy protection = new ProtectionImageAssetsProxy(
                new EagerImageAssets(new ClasspathImageAssets()), ClasspathImageAssets.keys());
        for (String key : ClasspathImageAssets.keys()) {
            assertNotNull(protection.getImage(key), key);
        }
        assertEquals(0, protection.denials());
    }

    @Test
    void loggingProxyCountsRequestsAndMissesAndPassesImagesThrough() {
        RecordingAssets delegate = new RecordingAssets();
        LoggingImageAssetsProxy logging = new LoggingImageAssetsProxy(delegate);
        Image image = logging.getImage("SHIELD");
        assertNotNull(image);
        logging.getImage("SHIELD");
        assertNull(logging.getImage("MISSING"));
        assertEquals(3, logging.totalRequests());
        assertEquals(List.of("SHIELD", "SHIELD", "MISSING"), delegate.requests);
        String report = logging.report();
        assertTrue(report.contains("SHIELD"));
        assertTrue(report.contains("MISSING"));
    }

    @Test
    void factoryBuildsTheChainInOrderAndRejectsBadModes() {
        assertInstanceOf(EagerImageAssets.class, ImageAssetsFactory.create("eager"));
        assertInstanceOf(VirtualImageAssetsProxy.class, ImageAssetsFactory.create("Virtual"));
        assertInstanceOf(ProtectionImageAssetsProxy.class, ImageAssetsFactory.create("virtual, protection"));
        assertInstanceOf(LoggingImageAssetsProxy.class, ImageAssetsFactory.create("virtual,protection,logging"));
        assertFalse(ImageAssetsFactory.create("protection") instanceof LoggingImageAssetsProxy);
        for (String bad : new String[] {"", "bogus", "eager,virtual", "virtual,virtual", "logging,"}) {
            assertThrows(IllegalArgumentException.class, () -> ImageAssetsFactory.create(bad), bad);
        }
    }

    private static void assertInstanceOf(Class<?> type, Object value) {
        assertTrue(type.isInstance(value), value.getClass().getSimpleName());
    }
}
