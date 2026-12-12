package net.github.claraworlddom.serilis.common.organisms.world;

import net.github.claraworlddom.serilis.common.organisms.Lineage;
import net.github.claraworlddom.serilis.common.world.geology.Organism;
import net.github.claraworlddom.serilis.common.world.tectonic.Period;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NaturalSpawningTest {
    private static Lineage.Site floor(boolean salt, float oxygen) {
        return new Lineage.Site(true, salt, 6, 12, 17, Organism.Substrate.MUD, 0.6, oxygen, 0.2f, false);
    }

    @Test void foundersFollowPeriodAndHabitat() {
        var period = Period.EARLY_EDIACARAN;
        var sea = floor(true, 1);
        assertEquals("frond", Lineage.animalPlan(sea, period, 0.1));
        assertEquals("dickinsonia", Lineage.animalPlan(sea, period, 0.5));
        assertEquals("tribrachidium", Lineage.animalPlan(sea, period, 0.9));
        assertNull(Lineage.animalPlan(floor(false, 1), period, 0.5));
        assertNull(Lineage.animalPlan(floor(true, 0), period, 0.5));
        assertNull(Lineage.animalPlan(sea, Period.TONIAN, 0.5));
        assertNull(Lineage.animalPlan(sea, Period.CENOZOIC, 0.5));
    }
}
