package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MenuNeighborsTest {
    @Test
    void comparesNormalizedFeaturesAndExcludesTheCandidateItself() {
        var rows = Map.of("near", new double[] {220, 12, 20, 10, 5500},
                "far", new double[] {500, 40, 65, 20, 5000},
                "anchor", new double[] {210, 11, 20, 10, 5000});
        var signals = Map.of("anchor", new MenuNeighbors.Signals(3, "선호 메뉴"));
        var result = MenuNeighbors.score(rows, signals, List.of("near", "far", "anchor", "unknown"));
        assertTrue(result.get("near").similarity() > result.get("far").similarity());
        assertEquals(1, result.get("near").neighbors());
        assertFalse(result.containsKey("anchor"));
        assertFalse(result.containsKey("unknown"));
        var rescaled = Map.of("near", new double[] {220, 12, 20, 10, 55},
                "far", new double[] {500, 40, 65, 20, 50},
                "anchor", new double[] {210, 11, 20, 10, 50});
        assertEquals(result, MenuNeighbors.score(rescaled, signals, List.of("near", "far")));
    }

    @Test
    void usesAtMostThreeNearestPositiveSignals() {
        var rows = Map.of("target", new double[] {0, 0, 0, 0, 0},
                "a", new double[] {1, 0, 0, 0, 0}, "b", new double[] {2, 0, 0, 0, 0},
                "c", new double[] {3, 0, 0, 0, 0}, "d", new double[] {4, 0, 0, 0, 0});
        var signal = new MenuNeighbors.Signals(1, "기록");
        var result = MenuNeighbors.score(rows, Map.of("a", signal, "b", signal, "c", signal, "d", signal),
                List.of("target")).get("target");
        assertEquals(3, result.neighbors());
        assertEquals("a", result.nearestId());
        assertEquals((1 / 1.25 + 1 / 1.5 + 1 / 1.75) / 3, result.similarity(), 1e-9);
    }
}
