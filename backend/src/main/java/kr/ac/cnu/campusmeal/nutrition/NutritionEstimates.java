package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class NutritionEstimates {
    record Ingredient(String role, String product, BigDecimal grams, NutritionCandidate source) {}
    record Estimate(List<Ingredient> ingredients, BigDecimal servingGrams, BigDecimal energyKcal,
                    BigDecimal carbohydrateG, BigDecimal proteinG, BigDecimal fatG, BigDecimal sodiumMg) {}

    private static final Pattern MASS_BASIS = Pattern.compile("(?i)^(\\d+(?:\\.\\d+)?)\\s*g$");
    private final ObjectMapper json;
    private final Path file;
    private Map<String, Estimate> records;

    NutritionEstimates(ObjectMapper json, @Value("${campusmeal.review-file:.campusmeal/nutrition-reviews.json}") String file)
            throws IOException {
        this.json = json;
        Path reviewFile = Path.of(file).toAbsolutePath().normalize();
        this.file = reviewFile.resolveSibling(reviewFile.getFileName() + ".estimates.json");
        records = Files.exists(this.file) ? json.readValue(this.file.toFile(), new TypeReference<>() {}) : Map.of();
    }

    synchronized Estimate find(String id) {
        return records.get(id);
    }

    synchronized Estimate save(String id, List<Ingredient> ingredients) throws IOException {
        Estimate estimate = calculate(ingredients);
        var next = new LinkedHashMap<>(records);
        next.put(id, estimate);
        NutritionReviews.writeAtomically(json, file, next);
        records = Map.copyOf(next);
        return estimate;
    }

    static Estimate calculate(List<Ingredient> ingredients) {
        if (ingredients.isEmpty()) throw new IllegalArgumentException("Missing ingredients");
        var total = ingredients.stream().map(ingredient -> {
            if (ingredient.grams() == null || ingredient.grams().signum() <= 0
                    || ingredient.grams().compareTo(BigDecimal.valueOf(5000)) > 0) {
                throw new IllegalArgumentException("Invalid weight");
            }
            basis(ingredient.source());
            return ingredient.grams();
        }).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Estimate(List.copyOf(ingredients), total, sum(ingredients, NutritionCandidate::energyKcal),
                sum(ingredients, NutritionCandidate::carbohydrateG), sum(ingredients, NutritionCandidate::proteinG),
                sum(ingredients, NutritionCandidate::fatG), sum(ingredients, NutritionCandidate::sodiumMg));
    }

    private static BigDecimal basis(NutritionCandidate source) {
        var match = MASS_BASIS.matcher(source.servingSize() == null ? "" : source.servingSize().strip());
        if (!match.matches()) throw new IllegalArgumentException("Grams required");
        var grams = new BigDecimal(match.group(1));
        if (grams.signum() <= 0) throw new IllegalArgumentException("Invalid source basis");
        return grams;
    }

    private static BigDecimal sum(List<Ingredient> ingredients, Function<NutritionCandidate, BigDecimal> value) {
        BigDecimal total = BigDecimal.ZERO;
        for (var ingredient : ingredients) {
            var nutrient = value.apply(ingredient.source());
            if (nutrient == null || nutrient.signum() < 0) return null;
            total = total.add(nutrient.multiply(ingredient.grams()).divide(basis(ingredient.source()), 12, RoundingMode.HALF_UP));
        }
        return total.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }
}
