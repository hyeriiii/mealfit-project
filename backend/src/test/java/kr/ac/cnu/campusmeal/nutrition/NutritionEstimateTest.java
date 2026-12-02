package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NutritionEstimateTest {
    @TempDir Path directory;

    @Test
    void scalesEachOfficialMassBasisAndKeepsMissingNutrientsUnknown() throws Exception {
        String file = directory.resolve("reviews.json").toString();
        var store = new NutritionEstimates(new ObjectMapper(), file);
        var result = store.save("ramen-2", List.of(
                row("RAMEN", "라면", "100g", "80", "200", "10"),
                row("RICE_CAKE", "떡", "100g", "20", "200", "2"),
                row("DUMPLING", "만두", "50g", "25", "100", null)));
        assertEquals(0, result.energyKcal().compareTo(new BigDecimal("250")));
        assertEquals(new BigDecimal("125"), result.servingGrams());
        assertNull(result.proteinG());
        assertNull(new NutritionReviews(new ObjectMapper(), file).approved("ramen-2").orElse(null));
        assertEquals(result, new NutritionEstimates(new ObjectMapper(), file).find("ramen-2"));
    }

    @Test
    void refusesUnknownWeightsAndVolumeWithoutDensity() {
        assertThrows(IllegalArgumentException.class, () -> NutritionEstimates.calculate(List.of(
                row("SAUCE", "소스", "100mL", "10", "100", "1"))));
        assertThrows(IllegalArgumentException.class, () -> NutritionEstimates.calculate(List.of(
                row("SAUCE", "소스", "100g", "0", "100", "1"))));
    }

    private NutritionEstimates.Ingredient row(String role, String product, String basis, String grams,
                                               String energy, String protein) {
        var source = new NutritionCandidate(role, product, true, "PENDING_REVIEW", basis,
                new BigDecimal(energy), protein == null ? null : new BigDecimal(protein),
                null, null, null, null, "공식 테스트 자료");
        return new NutritionEstimates.Ingredient(role, product, new BigDecimal(grams), source);
    }
}
