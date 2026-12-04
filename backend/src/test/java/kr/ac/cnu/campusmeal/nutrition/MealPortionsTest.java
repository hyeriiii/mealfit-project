package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MealPortionsTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper();
    private NutritionReviews reviews;
    private NutritionEstimates estimates;
    private MealPortions portions;

    @BeforeEach
    void setup() throws Exception {
        Path reviewFile = directory.resolve("reviews.json");
        Files.copy(Path.of("seed", "nutrition-reviews.json"), reviewFile);
        reviews = new NutritionReviews(json, reviewFile.toString());
        estimates = new NutritionEstimates(json, reviewFile.toString());
        portions = new MealPortions(json, estimates);
    }

    @Test
    void scalesApprovedGramsAndKeepsTheOriginal() {
        var original = reviews.approved("ramen-1").orElseThrow();
        var portion = portions.forMenu("ramen-1", original);
        assertEquals(MealPortions.Basis.ESTIMATED, portion.basis());
        assertEquals(530, portion.grams().intValueExact());
        assertEquals(0, new BigDecimal("434.6").compareTo(portion.values().energyKcal()));
        assertEquals(0, new BigDecimal("1499.9").compareTo(portion.values().sodiumMg()));
        assertEquals("100g", original.servingSize());
        assertEquals(82, original.energyKcal().intValueExact());
        assertNull(portions.forMenu("ramen-1", reviews.approved("ramen-6").orElseThrow()).values());
    }

    @Test
    void doesNotScaleSauceDryFoodVolumeOrAComponentAsTheFullMeal() throws Exception {
        for (var id : List.of("korean-6", "snack-7", "chinese-7")) {
            assertNull(portions.forMenu(id, reviews.approved(id).orElseThrow()).values(), id);
        }
        var stew = portions.forMenu("korean-2", reviews.approved("korean-2").orElseThrow());
        assertTrue(stew.componentOnly());
        assertFalse(stew.comparable());
        var sauce = reviews.approved("chinese-7").orElseThrow();
        estimates.save("chinese-7", List.of(new NutritionEstimates.Ingredient("SAUCE", "마라 소스", new BigDecimal("50"), sauce)));
        assertNull(portions.forMenu("chinese-7", sauce).values());
    }

    @Test
    void keepsReferenceServingsIndependentOfMismatchedRawData() {
        var original = reviews.approved("ramen-4").orElseThrow();
        var ramen = portions.forMenu("ramen-4", original);
        assertEquals(550, ramen.grams().intValueExact());
        assertEquals(451, ramen.values().energyKcal().intValueExact());
        assertEquals(400, original.energyKcal().intValueExact());
        assertTrue(ramen.componentOnly());
        assertFalse(ramen.comparable());
        assertEquals(ramen, portions.forMenu("ramen-4", null));

        var porkBowl = portions.forMenu("japanese-2", reviews.approved("japanese-2").orElseThrow());
        assertEquals(782, porkBowl.values().energyKcal().intValueExact());
        assertFalse(porkBowl.comparable());
    }

    @Test
    void sumsIndependentlySourcedRecipeComponents() throws Exception {
        var ramen = reviews.approved("ramen-1").orElseThrow();
        var rice = reviews.approved("ramen-7").orElseThrow();
        var roll = reviews.approved("ramen-6").orElseThrow();
        var recipe = estimates.save("ramen-2", List.of(
                new NutritionEstimates.Ingredient("RAMEN", "조리 라면", new BigDecimal("300"), ramen),
                new NutritionEstimates.Ingredient("RICE_CAKE", "환산 검증용 재료", new BigDecimal("40"), rice),
                new NutritionEstimates.Ingredient("DUMPLING", "환산 검증용 재료", new BigDecimal("60"), roll)));
        var portion = portions.forMenu("ramen-2", null);
        assertEquals(MealPortions.Basis.INGREDIENT_ESTIMATE, portion.basis());
        assertEquals(400, portion.grams().intValueExact());
        assertEquals(recipe.energyKcal(), portion.values().energyKcal());
        assertEquals(0, new BigDecimal("396.4").compareTo(portion.values().energyKcal()));
    }

    @Test
    void ranksUsingPerServingEnergyAndKeepsUnverifiedMealsSeparate() throws Exception {
        var recommendations = new MealRecommendations(new CampusMealCatalog(json), reviews, null, portions);
        var groups = recommendations.recommend(new MealRecommendations.Criteria(
                3000, MealRecommendations.Goal.WEIGHT_MANAGEMENT, Set.of(), Set.of(), false, null,
                null, null, null, false, null, false, null, true));
        assertEquals("예상 1인분", groups.get(0).basis());
        assertEquals("ramen-6", groups.get(0).items().get(0).menuId());
        assertEquals(280, groups.get(0).items().get(0).portion().values().energyKcal().intValueExact());
        assertNull(groups.get(1).basis());
        assertTrue(groups.get(1).items().stream().noneMatch(item -> item.portion().comparable()));
    }

    @Test
    void appliesKnnOnlyToEligibleMenusWithPersonalSignals() throws Exception {
        var recommendations = new MealRecommendations(new CampusMealCatalog(json), reviews, null, portions);
        var baseline = recommendations.recommend(knnCriteria(false, Set.of("japanese-9"), Set.of(), null));
        var personalized = recommendations.recommend(knnCriteria(true, Set.of("japanese-9"), Set.of(), null));
        var baselineItems = baseline.stream().flatMap(group -> group.items().stream()).toList();
        var items = personalized.stream().flatMap(group -> group.items().stream()).toList();
        assertTrue(baselineItems.stream().allMatch(item -> item.ai() == null));
        assertTrue(items.stream().allMatch(item -> item.price() >= 2500 && item.price() <= 7000));
        assertTrue(items.stream().anyMatch(item -> item.ai() != null && item.ai().model().equals(MenuNeighbors.MODEL)
                && item.ai().reason().contains("마제소바")));
        assertNotEquals(baselineItems.stream().map(MealRecommendations.Entry::menuId).toList(),
                items.stream().map(MealRecommendations.Entry::menuId).toList());
        assertTrue(items.stream().filter(item -> item.ai() != null)
                .allMatch(item -> item.portion().comparable() && item.nutrition() != null));
        var noSignals = recommendations.recommend(knnCriteria(true, Set.of(), Set.of(), null));
        assertEquals(recommendations.recommend(knnCriteria(false, Set.of(), Set.of(), null)), noSignals);

        var diary = recommendations.recommend(knnCriteria(true, Set.of(), Set.of("japanese-9"), null));
        assertTrue(diary.stream().flatMap(group -> group.items().stream()).anyMatch(item ->
                item.ai() != null && item.ai().reason().contains("식단에 기록한 메뉴")));
        var allergies = new MealRecommendations.Taste(Set.of(), Set.of("우유"), Set.of(), Set.of(), Set.of());
        assertTrue(recommendations.recommend(knnCriteria(true, Set.of("japanese-9"), Set.of(), allergies)).isEmpty());
    }

    private static MealRecommendations.Criteria knnCriteria(boolean useKnn, Set<String> preferred, Set<String> eaten,
            MealRecommendations.Taste taste) {
        return new MealRecommendations.Criteria(7000, MealRecommendations.Goal.NONE, preferred, Set.of(), false, taste,
                false, 2500, eaten, false, null, false, 5, true, useKnn);
    }
}
