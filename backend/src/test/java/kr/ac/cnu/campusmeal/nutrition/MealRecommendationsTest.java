package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MealRecommendationsTest {
    @TempDir Path directory;
    private NutritionReviews reviews;
    private MealRecommendations recommendations;

    @BeforeEach
    void setup() throws Exception {
        ObjectMapper json = new ObjectMapper();
        reviews = new NutritionReviews(json, directory.resolve("reviews.json").toString());
        recommendations = new MealRecommendations(new CampusMealCatalog(json, ""), reviews);
    }

    @Test
    void excludesHiddenMenusEvenWhenApprovedAndPreferred() throws Exception {
        save("ramen-2", "100g", 170, 12, 15, 8, 100, NutritionReviews.Status.APPROVED);
        var active = new MealRecommendations(new CampusMealCatalog(new ObjectMapper()), reviews);
        var hidden = Set.of("ramen-2", "korean-7");
        var result = items(active.recommend(criteria(null, MealRecommendations.Goal.HIGH_PROTEIN,
                hidden, hidden, true)));
        assertFalse(result.isEmpty());
        assertTrue(result.stream().noneMatch(item -> hidden.contains(item.menuId())));
        assertTrue(reviews.approved("ramen-2").isPresent());
    }

    @Test
    void respectsEveryBudgetAndExcludesExtras() {
        for (int limit : List.of(4000, 5000, 6000, 7000)) {
            var result = items(recommendations.recommend(criteria(limit, MealRecommendations.Goal.BALANCED,
                    Set.of("korean-1", "ramen-7"), Set.of(), false)));
            assertEquals(5, result.size());
            assertTrue(result.stream().allMatch(item -> item.price() <= limit));
            assertFalse(result.stream().anyMatch(item -> item.menuId().equals("ramen-7")));
            assertEquals(limit == 7000, result.stream().anyMatch(item -> item.menuId().equals("korean-1")));
        }
        assertTrue(items(recommendations.recommend(criteria(100, MealRecommendations.Goal.BALANCED,
                Set.of(), Set.of(), false))).isEmpty());
    }

    @Test
    void ranksEachGoalWithinTheSameBasisAndSeparatesVolume() throws Exception {
        save("ramen-1", "100 g", 120, 5, 10, 7, 500, NutritionReviews.Status.APPROVED);
        save("ramen-2", "100g", 170, 12, 15, 8, 100, NutritionReviews.Status.APPROVED);
        save("ramen-3", "100g", 200, 10, 27.5, 5.55, 700, NutritionReviews.Status.APPROVED);
        save("ramen-4", "100mL", 75, 35, 4, 0, 20, NutritionReviews.Status.APPROVED);
        assertFirst(MealRecommendations.Goal.BALANCED, "ramen-3");
        assertFirst(MealRecommendations.Goal.WEIGHT_MANAGEMENT, "ramen-1");
        assertFirst(MealRecommendations.Goal.HIGH_PROTEIN, "ramen-2");
        assertFirst(MealRecommendations.Goal.LOW_SODIUM, "ramen-2");
        assertFirst(MealRecommendations.Goal.HEARTY, "ramen-3");
    }

    @Test
    void limitsPersonalizedResultsToTheSelectedPriceRange() throws Exception {
        save("ramen-1", "100g", 120, 5, 10, 7, 500, NutritionReviews.Status.APPROVED);
        var groups = recommendations.recommend(new MealRecommendations.Criteria(3000, MealRecommendations.Goal.NONE,
                Set.of("ramen-1"), Set.of(), false, null, false, 3000,
                Set.of("ramen-3"), true, Map.of("ramen-2", 5), true, 3));
        var entries = items(groups);
        assertEquals(3, entries.size());
        assertNull(groups.get(0).basis());
        assertEquals("ramen-2", entries.get(0).menuId());
        assertTrue(entries.stream().allMatch(entry -> entry.price() == 3000));
        assertFalse(entries.stream().anyMatch(entry -> entry.menuId().equals("ramen-3")));
        assertTrue(entries.get(0).reasons().stream().anyMatch(reason -> reason.contains("높은 별점")));
    }

    @Test
    void strictAllergyFilteringExcludesMenusWithUnknownIngredients() {
        var taste = new MealRecommendations.Taste(Set.of(), Set.of("우유"), Set.of(), Set.of(), Set.of());
        assertTrue(recommendations.recommend(new MealRecommendations.Criteria(7000, MealRecommendations.Goal.NONE,
                Set.of(), Set.of(), false, taste, false, null, Set.of(), false, Map.of(), true, 3)).isEmpty());
    }

    @Test
    void fallbackUsesPreferencesAndOnlyReturnsApprovedNutrition() throws Exception {
        save("ramen-1", "100g", 120, 5, 10, 7, 500, NutritionReviews.Status.PENDING_REVIEW);
        save("ramen-2", "100g", 170, 12, 15, 8, 100, NutritionReviews.Status.REJECTED);
        save("ramen-3", "100g", 200, null, 27.5, 5.55, 700, NutritionReviews.Status.APPROVED);
        var result = recommendations.recommend(criteria(null, MealRecommendations.Goal.HIGH_PROTEIN,
                Set.of("ramen-2", "ramen-3"), Set.of("ramen-3"), true));
        assertEquals(1, result.size());
        assertNull(result.get(0).basis());
        var entries = items(result);
        assertEquals("ramen-3", entries.get(0).menuId());
        assertNotNull(entries.get(0).nutrition());
        assertNull(entries.get(0).nutrition().proteinG());
        assertTrue(entries.get(0).reasons().stream().anyMatch(reason -> reason.contains("평가할 수 없")));
        assertNull(entries.get(1).nutrition());
        assertTrue(entries.stream().filter(item -> item.menuId().equals("ramen-1")).allMatch(item -> item.nutrition() == null));
        var withoutFavorites = items(recommendations.recommend(criteria(null, MealRecommendations.Goal.HIGH_PROTEIN,
                Set.of("ramen-2", "ramen-3"), Set.of("ramen-3"), false)));
        assertEquals("ramen-2", withoutFavorites.get(0).menuId());
    }

    @Test
    void documentedOverridesArePublicReferencesWithoutInfluencingNutritionRanks() throws Exception {
        save("ramen-1", "100g", 120, 50, 10, 7, 500, NutritionReviews.Status.PENDING_REVIEW);
        reviews.decide("ramen-1", "ramen-1", NutritionReviews.Status.APPROVED, true,
                new NutritionCandidate.ApprovalEvidence("검토용 관련성", "검토용 근거"));
        var result = recommendations.recommend(criteria(null, MealRecommendations.Goal.HIGH_PROTEIN,
                Set.of("ramen-1"), Set.of(), false));
        assertEquals(1, result.size());
        assertNull(result.get(0).basis());
        var item = result.get(0).items().get(0);
        assertEquals("ramen-1", item.menuId());
        assertTrue(item.nutrition().referenceOnly());
        assertNull(item.nutrition().approvalEvidence());
    }

    @Test
    void exposesPublicRecommendationEndpointAndValidatesBudget() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new MealRecommendationController(recommendations)).build();
        mvc.perform(post("/api/tools/campusmeal/recommendations").contentType("application/json")
                .content("{\"maxBudget\":4000,\"goal\":\"LOW_SODIUM\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].items.length()").value(5));
        mvc.perform(post("/api/tools/campusmeal/recommendations").contentType("application/json")
                .content("{\"maxBudget\":-1,\"goal\":\"LOW_SODIUM\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/tools/campusmeal/recommendations").contentType("application/json")
                .content("{\"minBudget\":5000,\"maxBudget\":4000,\"goal\":\"NONE\"}"))
                .andExpect(status().isBadRequest());
    }

    private void assertFirst(MealRecommendations.Goal goal, String expected) {
        var groups = recommendations.recommend(criteria(4000, goal, Set.of(), Set.of(), false));
        assertEquals(List.of("100g", "100mL"), groups.stream().map(MealRecommendations.Group::basis)
                .filter(java.util.Objects::nonNull).toList());
        assertEquals(expected, groups.get(0).items().get(0).menuId());
        assertEquals("ramen-4", groups.get(1).items().get(0).menuId());
        assertEquals(5, items(groups).size());
    }

    private void save(String id, String basis, Number energy, Number protein, Number carb, Number fat,
                      Number sodium, NutritionReviews.Status status) throws Exception {
        var item = new NutritionCandidate(id, id, true, "PENDING_REVIEW", basis, decimal(energy), decimal(protein),
                decimal(fat), decimal(carb), null, decimal(sodium), "식약처");
        reviews.importCandidates(id, List.of(item));
        if (status != NutritionReviews.Status.PENDING_REVIEW) reviews.decide(id, id, status);
    }

    private static BigDecimal decimal(Number value) {
        return value == null ? null : new BigDecimal(value.toString());
    }

    private static MealRecommendations.Criteria criteria(Integer budget, MealRecommendations.Goal goal,
            Set<String> preferred, Set<String> favorites, boolean prioritizeFavorites) {
        return new MealRecommendations.Criteria(budget, goal, preferred, favorites, prioritizeFavorites);
    }

    private static List<MealRecommendations.Entry> items(List<MealRecommendations.Group> groups) {
        return groups.stream().flatMap(group -> group.items().stream()).toList();
    }
}
