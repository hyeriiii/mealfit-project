package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

@Service
class MealPortions {
    enum Basis { OFFICIAL, ESTIMATED, INGREDIENT_ESTIMATE, UNKNOWN }

    record Profile(Integer grams, Basis basis, String scope, String source, String sourceUrl,
                   String compatibleFoodCode, boolean comparable, boolean componentOnly, String note,
                   Values referenceServingValues) {}

    record Values(BigDecimal energyKcal, BigDecimal carbohydrateG, BigDecimal proteinG,
                  BigDecimal fatG, BigDecimal sodiumMg) {}

    record Portion(BigDecimal grams, Basis basis, String scope, String source, String sourceUrl,
                   boolean comparable, boolean componentOnly, String note, Values values) {}

    private static final Set<String> RAMEN_ROLES = Set.of("RAMEN", "RICE_CAKE", "DUMPLING");
    private final Map<String, Profile> profiles;
    private final NutritionEstimates estimates;

    MealPortions(ObjectMapper json, NutritionEstimates estimates) throws IOException {
        this.estimates = estimates;
        try (var input = new ClassPathResource("meal-portions.json").getInputStream()) {
            profiles = json.readValue(input, new TypeReference<>() {});
        }
    }

    Portion forMenu(String id, NutritionCandidate original) {
        // A sauce-only estimate is a component reference. Only the full, three-part recipe qualifies here.
        if (id.equals("ramen-2")) {
            var recipe = estimates.find(id);
            if (recipe != null && recipe.ingredients().size() == RAMEN_ROLES.size()
                    && recipe.ingredients().stream().map(NutritionEstimates.Ingredient::role)
                        .collect(java.util.stream.Collectors.toSet()).equals(RAMEN_ROLES)) {
                return new Portion(recipe.servingGrams(), Basis.INGREDIENT_ESTIMATE, "라면·떡·만두 합계",
                        "등록된 재료 중량과 식약처 영양 참고값", null, true, false,
                        "국물과 건더기를 등록한 조리 상태와 같은 비율로 먹었을 때의 추정이에요.",
                        new Values(recipe.energyKcal(), recipe.carbohydrateG(), recipe.proteinG(),
                                recipe.fatG(), recipe.sodiumMg()));
            }
        }
        var profile = profiles.get(id);
        if (profile == null) {
            return new Portion(null, Basis.UNKNOWN, null, null, null, false, false,
                    "비교할 수 있는 제공량 자료가 없어요.", null);
        }
        BigDecimal grams = profile.grams() == null ? null : BigDecimal.valueOf(profile.grams());
        Values values = grams == null ? null : profile.referenceServingValues();
        String note = profile.note();
        if (grams != null && profile.compatibleFoodCode() != null) {
            if (original != null && profile.compatibleFoodCode().equals(original.foodCode())
                    && !original.referenceOnly() && original.servingSize() != null
                    && original.servingSize().strip().matches("(?i)100\\s*g")) {
                values = new Values(scale(original.energyKcal(), grams), scale(original.carbohydrateG(), grams),
                        scale(original.proteinG(), grams), scale(original.fatG(), grams), scale(original.sodiumMg(), grams));
            } else {
                note = "제공량에 맞는 승인 100g 자료가 없어 1인분 영양정보를 계산할 수 없어요.";
            }
        }
        return new Portion(grams, profile.basis(), profile.scope(), profile.source(), profile.sourceUrl(),
                profile.comparable() && profile.referenceServingValues() == null && values != null,
                profile.componentOnly(), note, values);
    }

    private static BigDecimal scale(BigDecimal per100g, BigDecimal grams) {
        return per100g == null || per100g.signum() < 0 ? null
                : per100g.multiply(grams).movePointLeft(2).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }
}
