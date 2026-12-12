package net.github.claraworlddom.serilis.common.world;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LookAtTextTest {
    @Test
    void sizesInMetricUnits() {
        assertEquals("5.0 mm", LookAtText.size(0.005));
        assertEquals("25.0 cm", LookAtText.size(0.25));
        assertEquals("1.50 m", LookAtText.size(1.5));
    }

    @Test
    void lifeStageFromSize() {
        assertEquals("dead (decaying)", LookAtText.lifeStage(true, 0.2, 0.25, 0.7));
        assertEquals("juvenile (50% of adult size)", LookAtText.lifeStage(false, 0.0875, 0.25, 0.7));
        assertEquals("adult", LookAtText.lifeStage(false, 0.2, 0.25, 0.7));
        assertEquals("adult, full grown", LookAtText.lifeStage(false, 0.25, 0.25, 0.7));
    }

    @Test
    void compassPoints() {
        assertEquals("N", LookAtText.compass(0));
        assertEquals("NE", LookAtText.compass(44));
        assertEquals("W", LookAtText.compass(-90));
        assertEquals("N", LookAtText.compass(359));
    }

    @Test
    void blockStateProperties() {
        Map<String, String> strom = new LinkedHashMap<>();
        strom.put("form", "columnar");
        strom.put("up", "true");
        strom.put("down", "false");
        strom.put("north", "true");
        strom.put("waterlogged", "true");
        assertEquals("form columnar; waterlogged; sides up, north", LookAtText.properties(strom));
        Map<String, String> detritus = new LinkedHashMap<>();
        detritus.put("layers", "3");
        detritus.put("mouldy", "false");
        detritus.put("waterlogged", "false");
        assertEquals("layers 3", LookAtText.properties(detritus));
        assertEquals("", LookAtText.properties(Map.of()));
    }

    @Test
    void waterLines() {
        List<String> lines = LookAtText.water(14.25, true, 0.85, 7.1, 8.05, 3.1, 0.8, 0.0123, 0.0345, 9, 3, false);
        assertEquals("Water: 14.3 °C, sea water", lines.get(0));
        assertEquals("Oxygen: 85% of saturation (7.1 mg/L)", lines.get(1));
        assertEquals("Carbonate: pH 8.05, calcite Ω 3.10, aragonite Ω 0.80 (dissolves aragonite)", lines.get(2));
        assertEquals("Plankton: 0.0123, DOM 0.0345 a block", lines.get(3));
        assertEquals("Depth: 3 below the surface, 9 to the floor", lines.get(4));
        List<String> background = LookAtText.water(4, false, 1, Double.NaN, Double.NaN, 0, 0, 0, 0, 2, -1, true);
        assertEquals("Oxygen: 100% of saturation (open water)", background.get(1));
        assertTrue(background.stream().noneMatch(l -> l.startsWith("Carbonate")));
        assertEquals("Depth: 2 to the floor", background.getLast());
    }
}
