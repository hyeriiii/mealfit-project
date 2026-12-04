package kr.ac.cnu.campusmeal.nutrition;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class MenuNeighbors {
    static final String MODEL = "Mealfit KNN v1";
    private static final int K = 3;
    private static final int DIMENSIONS = 5;

    record Signals(int weight, String reason) {}
    record Match(double similarity, int neighbors, String nearestId, String reason) {}
    private record Neighbor(String id, double distance, Signals signal) {}

    private MenuNeighbors() {}

    static double[] features(MealPortions.Portion portion, int price) {
        if (portion == null || !portion.comparable() || portion.values() == null) return null;
        var values = portion.values();
        double[] result = {number(values.energyKcal()), number(values.proteinG()),
                number(values.carbohydrateG()), number(values.fatG()), price};
        for (double value : result) if (!Double.isFinite(value) || value < 0) return null;
        return result;
    }

    static Map<String, Match> score(Map<String, double[]> features, Map<String, Signals> signals,
                                    List<String> candidates) {
        if (features.size() < 2 || signals.isEmpty()) return Map.of();
        var scaled = normalize(features);
        var matches = new HashMap<String, Match>();
        for (String id : candidates) {
            double[] candidate = scaled.get(id);
            if (candidate == null) continue;
            var nearest = signals.entrySet().stream()
                    .filter(anchor -> !anchor.getKey().equals(id) && scaled.containsKey(anchor.getKey()))
                    .map(anchor -> new Neighbor(anchor.getKey(), distance(candidate, scaled.get(anchor.getKey())), anchor.getValue()))
                    .sorted(Comparator.comparingDouble(Neighbor::distance).thenComparing(Neighbor::id))
                    .limit(K).toList();
            if (nearest.isEmpty()) continue;
            double sum = 0;
            int weight = 0;
            for (var neighbor : nearest) {
                sum += neighbor.signal().weight() / (1 + neighbor.distance());
                weight += neighbor.signal().weight();
            }
            var closest = nearest.get(0);
            matches.put(id, new Match(sum / weight, nearest.size(), closest.id(), closest.signal().reason()));
        }
        return matches;
    }

    private static Map<String, double[]> normalize(Map<String, double[]> features) {
        var normalized = new HashMap<String, double[]>();
        features.forEach((id, values) -> normalized.put(id, new double[DIMENSIONS]));
        for (int d = 0; d < DIMENSIONS; d++) {
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;
            for (double[] values : features.values()) {
                min = Math.min(min, values[d]);
                max = Math.max(max, values[d]);
            }
            if (max == min) continue;
            for (var row : features.entrySet()) {
                normalized.get(row.getKey())[d] = (row.getValue()[d] - min) / (max - min);
            }
        }
        return normalized;
    }

    private static double distance(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < DIMENSIONS; i++) {
            double delta = a[i] - b[i];
            sum += delta * delta;
        }
        return Math.sqrt(sum);
    }

    private static double number(BigDecimal value) { return value == null ? Double.NaN : value.doubleValue(); }
}
