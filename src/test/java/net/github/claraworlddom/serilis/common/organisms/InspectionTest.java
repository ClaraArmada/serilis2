package net.github.claraworlddom.serilis.common.organisms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InspectionTest {
    @Test
    void theInspectorDescribesAnOrganism() {
        Population p = new Population(2);
        int blob = p.spawn(1, 1, 1, 0.3, "blob", true), worm = p.spawn(3, 1, 1, 0.6, "worm");
        Inspection a = Inspection.of(p, blob, 12);
        assertEquals(Inspection.tail(1, 1)[4], a.values().size(), "a one-part organism: the fixed fields, its damage and supply, its one organ");
        assertEquals(1, (int) a.value(Inspection.CHAMBERS));
        assertEquals(3, (int) a.value(Inspection.GAMETES), "a hermaphrodite");
        assertEquals(p.energy(blob), a.value(Inspection.ENERGY), 1e-6);
        Inspection b = Inspection.of(p, worm, 12);
        int parts = (int) b.value(Inspection.PARTS);
        assertEquals(5, parts);
        int organs = p.genome(worm).anatomy(12).organs();
        assertEquals(2, organs, "a stomach and a heart");
        assertEquals(Inspection.FIXED_FIELDS + (parts - 1) + 2 * parts + 2 * parts + 1 + 2 * organs, b.values().size(),
                "muscles, part sizes, part conditions, damage and supply per part, organs (no morphs)");
        assertEquals(organs, (int) b.value(Inspection.tail(parts, organs)[3]));
        assertEquals(0, (int) b.value(Inspection.GAMETES));
        assertTrue(b.text().contains("5 parts"));
    }
}
