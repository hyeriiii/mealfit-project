package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MealCommunityTest {
    @TempDir Path temp;
    private static final String ROOT = "/api/tools/campusmeal/community";
    private static final String ID = "X-Mealfit-Visitor";

    @Test
    void aggregatesDistinctVisitorsAndPersistsReviewAndBadge() throws Exception {
        var mapper = new ObjectMapper();
        var file = temp.resolve("community.json").toString();
        var community = new MealCommunity(mapper, file);
        var mvc = MockMvcBuilders.standaloneSetup(new MealCommunityController(community, new CampusMealCatalog(mapper))).build();
        var a = "a".repeat(64);
        var b = "b".repeat(64);
        for (String visitor : new String[]{a, a, b}) {
            mvc.perform(put(ROOT + "/hearts").header(ID, visitor).contentType("application/json")
                    .content("{\"menuIds\":[\"ramen-1\"]}")).andExpect(status().isOk());
        }
        mvc.perform(put(ROOT + "/menus/ramen-1/review").header(ID, a).contentType("application/json")
                .content("{\"rating\":4,\"comment\":\"Good\"}")).andExpect(status().isOk());
        mvc.perform(put(ROOT + "/badge").header(ID, a).contentType("application/json")
                .content("{\"badge\":\"first\"}")).andExpect(status().isOk());
        mvc.perform(delete(ROOT + "/menus/ramen-1/review").header(ID, b)).andExpect(status().isOk());
        mvc.perform(get(ROOT + "/menus/ramen-1").header(ID, b)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.hearts").value(2)).andExpect(jsonPath("$.stats.average").value(4.0))
                .andExpect(jsonPath("$.reviews[0].badge").value("first")).andExpect(jsonPath("$.mine").doesNotExist());
        var reopened = new MealCommunity(mapper, file);
        assertEquals("first", reopened.profile(MealCommunity.identity(a)).badge());
        mvc.perform(delete(ROOT + "/menus/ramen-1/review").header(ID, a)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.reviewCount").value(0));
    }

    @Test
    void filtersExcludedMenuAndRestoresEligibilityWhenCleared() throws Exception {
        var mapper = new ObjectMapper();
        var service = new MealRecommendations(new CampusMealCatalog(mapper),
                new NutritionReviews(mapper, temp.resolve("nutrition.json").toString()));
        for (boolean excluded : new boolean[]{true, false}) {
            var taste = new MealRecommendations.Taste(excluded ? Set.of("ramen-1") : Set.of(), Set.of(),
                    Set.of(), Set.of(), Set.of());
            var result = service.recommend(new MealRecommendations.Criteria(4000, MealRecommendations.Goal.BALANCED,
                    Set.of("ramen-1"), Set.of(), false, taste));
            assertEquals(!excluded, result.stream().flatMap(group -> group.items().stream())
                    .anyMatch(item -> item.menuId().equals("ramen-1")));
        }
    }
}
