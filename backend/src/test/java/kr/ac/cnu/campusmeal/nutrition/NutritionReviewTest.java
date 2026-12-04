package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {"CAMPUSMEAL_ADMIN_TOKEN=local-test-token-not-a-secret-123456",
        "campusmeal.hidden-menu-ids="})
@AutoConfigureMockMvc
@ActiveProfiles("nutrition-review-local")
class NutritionReviewTest {
    private static final String BASE = "/api/tools/campusmeal";
    private static final String ADMIN = BASE + "/admin/nutrition/korean-1";
    private static final String PUBLIC = BASE + "/menus/korean-1/nutrition";
    private static final String TOKEN = "Bearer local-test-token-not-a-secret-123456";
    @TempDir static Path directory;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("campusmeal.review-file", () -> directory.resolve("review.json").toString());
        properties.add("campusmeal.community-file", () -> directory.resolve("community.json").toString());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired NutritionReviews reviews;
    @MockBean FoodNutritionClient client;

    @Test
    void deniesReviewWhenLocalProfileHasNoConfiguredToken() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("nutrition-review-local");
        var access = new NutritionReviewAccess(environment, "");
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", TOKEN);
        var denied = assertThrows(ResponseStatusException.class,
                () -> access.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertEquals(403, denied.getStatusCode().value());
    }

    @Test
    void requiresTokenAndLoopbackForAllCandidateEndpoints() throws Exception {
        mvc.perform(put(ADMIN + "/decision").contentType("application/json")
                .content("{\"foodCode\":\"A\",\"status\":\"APPROVED\"}")).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/nutrition/search").param("name", "비빔밥"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN).header("Authorization", TOKEN).header("X-Forwarded-For", "127.0.0.1")
                .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; }))
                .andExpect(status().isForbidden());
    }

    @Test
    void authorizedManualSearchPreservesSchoolNameAndPriorApproval() throws Exception {
        String menuId = "japanese-5";
        String route = BASE + "/admin/nutrition/" + menuId + "/search";
        var current = new NutritionCandidate("current", "치킨가라아게마요", true, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "식약처");
        var found = new NutritionCandidate("other", "치킨마요덮밥", true, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "식약처");
        reviews.importCandidates(menuId, List.of(current));
        reviews.decide(menuId, "current", NutritionReviews.Status.APPROVED);
        when(client.search("치킨마요덮밥", 1, 20)).thenReturn(
                new NutritionSearchResult("치킨마요덮밥", 1, 20, 1L, List.of(found)));
        mvc.perform(post(route).param("term", "치킨마요덮밥")).andExpect(status().isUnauthorized());
        mvc.perform(post(route).header("Authorization", TOKEN).param("term", " 치킨마요덮밥 "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.searchTerm").value("치킨마요덮밥"))
                .andExpect(jsonPath("$.candidates[1].foodName").value("치킨마요덮밥"))
                .andExpect(jsonPath("$.candidates[1].exactMatch").value(false))
                .andExpect(jsonPath("$.candidates[1].reviewStatus").value("PENDING_REVIEW"));
        mvc.perform(get(BASE + "/menus/" + menuId + "/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCode").value("current"));
        mvc.perform(put(BASE + "/admin/nutrition/" + menuId + "/decision").header("Authorization", TOKEN)
                .contentType("application/json").content("""
                        {"foodCode":"other","status":"APPROVED"}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(put(BASE + "/admin/nutrition/" + menuId + "/replacement").header("Authorization", TOKEN)
                .contentType("application/json").content("""
                        {"foodCode":"other","previousFoodCode":"current","confirmed":true}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(BASE + "/menus/" + menuId + "/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCode").value("current"));
        mvc.perform(put(BASE + "/admin/nutrition/" + menuId + "/replacement").header("Authorization", TOKEN)
                .contentType("application/json").content("""
                        {"foodCode":"other","previousFoodCode":"current","confirmed":true,
                         "relationship":"치킨과 마요 덮밥 비교","reason":"조리 자료를 기준으로 검토"}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$[1].reviewStatus").value("APPROVED"))
                .andExpect(jsonPath("$[1].approvalEvidence.reason").value("조리 자료를 기준으로 검토"));
    }

    @Test
    void bulkApprovalChecksAuthorizationAndOnlyCommitsExplicitValidSelections() throws Exception {
        String bulk = BASE + "/admin/nutrition/batch/approvals";
        var a = new NutritionCandidate("batch-a", "라면", true, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "식약처");
        var b = new NutritionCandidate("batch-b", "떡만두라면", true, "PENDING_REVIEW", "100mL",
                null, null, null, null, null, null, "식약처");
        reviews.importCandidates("ramen-1", List.of(a, b));
        reviews.importCandidates("ramen-2", List.of(b));
        var invalid = """
                {"selections":[{"menuId":"ramen-1","foodCode":"batch-a"},{"menuId":"ramen-2","foodCode":"invalid"}]}
                """;
        var valid = """
                {"selections":[{"menuId":"ramen-1","foodCode":"batch-a"},{"menuId":"ramen-2","foodCode":"batch-b"}]}
                """;
        mvc.perform(put(bulk).contentType("application/json").content(valid)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/admin/nutrition/batch/search")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/admin/nutrition/batch/search-unapproved")).andExpect(status().isUnauthorized());
        mvc.perform(put(bulk).header("Authorization", TOKEN).contentType("application/json").content(invalid))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/menus/ramen-1/nutrition")).andExpect(status().isNoContent());
        mvc.perform(put(bulk).header("Authorization", TOKEN).contentType("application/json").content(valid))
                .andExpect(status().isOk());
        mvc.perform(get(BASE + "/menus/ramen-1/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCode").value("batch-a"));
        mvc.perform(get(BASE + "/menus/ramen-2/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCode").value("batch-b"));
        mvc.perform(get(BASE + "/admin/nutrition/ramen-1").header("Authorization", TOKEN))
                .andExpect(jsonPath("$[1].reviewStatus").value("PENDING_REVIEW"));
        mvc.perform(put(bulk).header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"selections":[{"menuId":"ramen-1","foodCode":"batch-b"}]}
                        """)).andExpect(status().isConflict());
        mvc.perform(post(BASE + "/recommendations").contentType("application/json")
                .content("{\"maxBudget\":4000,\"goal\":\"BALANCED\",\"preferredMenuIds\":[\"ramen-1\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].items[0].nutrition.reviewStatus").value("APPROVED"));
    }

    @Test
    void importsOfficialCheeseAsPendingAndFiltersPreparedDishes() throws Exception {
        String route = BASE + "/admin/nutrition/korean-7";
        var pizza = new NutritionCandidate("pizza", "모짜렐라 치즈피자", false, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "테스트 자료");
        var cheese = new NutritionCandidate("cheese-api", "모짜렐라치즈", true, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "테스트 자료").withProvenance("API 제조사", null);
        when(client.search("모짜렐라치즈", 1, 20))
                .thenReturn(new NutritionSearchResult("모짜렐라치즈", 1, 20, 2L, List.of(pizza, cheese)));
        mvc.perform(post(route + "/search").header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates.length()").value(1))
                .andExpect(jsonPath("$.candidates[0].provenance.manufacturer").value("API 제조사"));

        String row = """
                {"verified":true,"rows":[{"foodCode":"cheese-file","foodName":"치즈, 모차렐라",
                  "manufacturer":"테스트 제조사","servingSize":"100g","energyKcal":100,"sodiumMg":0,
                  "source":"테스트 공식 자료","sourceUrl":"https://www.data.go.kr/data/15100066/standard.do"}]}
                """;
        mvc.perform(post(route + "/official-cheese").contentType("application/json").content(row))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(route + "/official-cheese").header("Authorization", TOKEN).contentType("application/json")
                .content(row.replace("치즈, 모차렐라", "모차렐라 치즈치밥"))).andExpect(status().isUnprocessableEntity());
        mvc.perform(post(route + "/official-cheese").header("Authorization", TOKEN).contentType("application/json")
                .content(row.replace("www.data.go.kr", "example.com"))).andExpect(status().isUnprocessableEntity());
        mvc.perform(post(route + "/official-cheese").header("Authorization", TOKEN).contentType("application/json")
                .content(row)).andExpect(status().isOk())
                .andExpect(jsonPath("$[1].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$[1].provenance.manufacturer").value("테스트 제조사"))
                .andExpect(jsonPath("$[1].sodiumMg").value(0));
        mvc.perform(get(BASE + "/menus/korean-7/nutrition")).andExpect(status().isNoContent());
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"cheese-file","status":"APPROVED","confirmed":true}
                        """)).andExpect(status().isOk());
        mvc.perform(get(BASE + "/menus/korean-7/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCode").value("cheese-file"))
                .andExpect(jsonPath("$.provenance.sourceUrl").value("https://www.data.go.kr/data/15100066/standard.do"));
    }

    @Test
    void ingredientSearchDoesNotAddWholeMealApprovalCandidates() throws Exception {
        String route = BASE + "/admin/nutrition/ramen-2/ingredients/";
        String[] ingredients = {"RAMEN", "RICE_CAKE", "DUMPLING"};
        String[] terms = {"라면", "떡국떡", "만두"};
        for (int i = 0; i < terms.length; i++) {
            String term = terms[i];
            String code = "ingredient-" + i;
            var candidate = new NutritionCandidate(code, term, true, "PENDING_REVIEW", "100g",
                    null, null, null, null, null, null, "식약처");
            when(client.search(term, 1, 20)).thenReturn(new NutritionSearchResult(term, 1, 20, 1L, List.of(candidate)));
            mvc.perform(post(route + ingredients[i] + "/search").header("Authorization", TOKEN))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.searchTerm").value(term))
                    .andExpect(jsonPath("$.candidates[0].foodCode").value(code));
            assertEquals(false, reviews.candidates("ramen-2").stream().anyMatch(c -> c.foodCode().equals(code)));
        }
        mvc.perform(post(route + "RAMEN/search")).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE + "/admin/nutrition/ramen-1/ingredients/RAMEN/search").header("Authorization", TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void requiresIndividualConfirmationAndEvidenceForCompositionWarnings() throws Exception {
        String id = "chinese-4";
        String route = BASE + "/admin/nutrition/" + id;
        var candidate = new NutritionCandidate("meatless", "얼큰채소국밥", false, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "식약처");
        reviews.importCandidates(id, List.of(candidate));
        mvc.perform(get(route).header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].unsuitable").value(false))
                .andExpect(jsonPath("$[0].compositionWarning").isNotEmpty())
                .andExpect(jsonPath("$[0].evidenceRequired").value(true));
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"meatless","status":"APPROVED"}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(put(BASE + "/admin/nutrition/batch/approvals").header("Authorization", TOKEN)
                .contentType("application/json").content("""
                        {"selections":[{"menuId":"chinese-4","foodCode":"meatless"}]}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(BASE + "/menus/" + id + "/nutrition")).andExpect(status().isNoContent());
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"meatless","status":"APPROVED","confirmed":true,
                         "relationship":"육류가 없는 국밥의 참고 자료","reason":"채소 국물 구성을 별도로 비교함"}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].referenceOnly").value(true));
    }

    @Test
    void allowsAnExplicitUnsuitableOverrideWithPrivateEvidenceAndRejectCanBeUndone() throws Exception {
        String id = "chinese-7";
        var popcorn = new NutritionCandidate("popcorn", "마라맛팝콘", false, "PENDING_REVIEW", "100g",
                null, null, null, null, null, null, "식약처");
        reviews.importCandidates(id, List.of(popcorn));
        String route = BASE + "/admin/nutrition/" + id;
        mvc.perform(get(route).header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].foodName").value("마라맛팝콘"))
                .andExpect(jsonPath("$[0].unsuitable").value(true));
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"popcorn","status":"APPROVED"}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(put(BASE + "/admin/nutrition/batch/approvals").header("Authorization", TOKEN)
                .contentType("application/json").content("""
                        {"selections":[{"menuId":"chinese-7","foodCode":"popcorn"}]}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(BASE + "/menus/" + id + "/nutrition")).andExpect(status().isNoContent());
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"popcorn","status":"APPROVED","confirmed":true,"relationship":"향신료가 같음"}
                        """)).andExpect(status().isUnprocessableEntity());
        var documented = """
                {"foodCode":"popcorn","status":"APPROVED","confirmed":true,
                 "relationship":"향신료 관련 비교 자료","reason":"관리자가 확인한 별도 참고 자료"}
                """;
        mvc.perform(put(route + "/decision").contentType("application/json").content(documented))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content(documented)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].approvalEvidence.reason").value("관리자가 확인한 별도 참고 자료"));
        mvc.perform(get(BASE + "/menus/" + id + "/nutrition")).andExpect(status().isOk())
                .andExpect(jsonPath("$.foodName").value("마라맛팝콘"))
                .andExpect(jsonPath("$.referenceOnly").value(true))
                .andExpect(jsonPath("$.approvalEvidence").doesNotExist());
        var restarted = new NutritionReviews(mapper, directory.resolve("review.json").toString());
        assertEquals("향신료 관련 비교 자료", restarted.approved(id).orElseThrow().approvalEvidence().relationship());
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"popcorn","status":"REJECTED"}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$[0].reviewStatus").value("REJECTED"));
        mvc.perform(put(route + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"popcorn","status":"PENDING_REVIEW"}
                        """)).andExpect(status().isOk()).andExpect(jsonPath("$[0].reviewStatus").value("PENDING_REVIEW"));
        mvc.perform(get(BASE + "/menus/" + id + "/nutrition")).andExpect(status().isNoContent());
        String estimate = """
                {"confirmed":true,"ingredients":[{"role":"SAUCE","product":"확인한 제품","grams":12,
                  "foodCode":"verified-sauce","pageNo":1}]}
                """;
        reviews.importCandidates(id, List.of(new NutritionCandidate("verified-sauce", "마라소스", false,
                "PENDING_REVIEW", "100g", new BigDecimal("200"), null, null, null, null, null, "공식 테스트 자료")));
        mvc.perform(put(route + "/estimate").contentType("application/json").content(estimate))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(route + "/estimate").header("Authorization", TOKEN).contentType("application/json")
                .content(estimate.replace("verified-sauce", "popcorn"))).andExpect(status().isUnprocessableEntity());
        mvc.perform(put(route + "/estimate").header("Authorization", TOKEN).contentType("application/json")
                .content(estimate)).andExpect(status().isOk()).andExpect(jsonPath("$.energyKcal").value(24));
        mvc.perform(get(BASE + "/menus/" + id + "/estimate")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ingredients[0].source.foodCode").value("verified-sauce"));
        mvc.perform(get(BASE + "/menus/" + id + "/nutrition")).andExpect(status().isNoContent());
    }

    @Test
    void searchesReviewsReplacesPersistsAndRevokesApproval() throws Exception {
        var first = new NutritionCandidate("A", "비빔밥", true, "PENDING_REVIEW",
                "100g", new BigDecimal("142"), null, null, null, null, BigDecimal.ZERO, "식약처");
        var second = new NutritionCandidate("B", "비빔밥", true, "PENDING_REVIEW",
                "100mL", null, new BigDecimal("10"), null, null, null, null, "식약처");
        var untouched = new NutritionCandidate("untouched", "닭다리살스테이크", true, "PENDING_REVIEW",
                "100g", new BigDecimal("123.457"), null, null, null, null, null, "식약처");
        reviews.importCandidates("western-5", List.of(untouched));
        reviews.decide("western-5", untouched.foodCode(), NutritionReviews.Status.APPROVED);
        when(client.search("비빔밥", 1, 20)).thenReturn(new NutritionSearchResult("비빔밥", 1, 20, 2L, List.of(first, second)));

        mvc.perform(get(PUBLIC)).andExpect(status().isNoContent());
        mvc.perform(post(ADMIN + "/search").header("Authorization", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates[0].reviewStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.candidates[1].reviewStatus").value("PENDING_REVIEW"));
        mvc.perform(get(PUBLIC)).andExpect(status().isNoContent());
        mvc.perform(decision("unknown", "APPROVED")).andExpect(status().isNotFound());
        mvc.perform(decision("A", "PENDING_REVIEW")).andExpect(status().isNotFound());
        mvc.perform(decision("A", "APPROVED")).andExpect(status().isOk());
        mvc.perform(post(ADMIN + "/search").header("Authorization", TOKEN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.candidates[0].reviewStatus").value("APPROVED"));
        mvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(jsonPath("$.foodCode").value("A"))
                .andExpect(jsonPath("$.servingSize").value("100g")).andExpect(jsonPath("$.sodiumMg").value(0));
        mvc.perform(decision("B", "APPROVED")).andExpect(status().isConflict());
        mvc.perform(put(ADMIN + "/replacement").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"B","previousFoodCode":"A"}
                        """)).andExpect(status().isUnprocessableEntity());
        mvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(jsonPath("$.foodCode").value("A"));
        mvc.perform(put(ADMIN + "/replacement").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"B","previousFoodCode":"STALE","confirmed":true}
                        """)).andExpect(status().isConflict());
        mvc.perform(put(ADMIN + "/replacement").header("Authorization", TOKEN).contentType("application/json")
                .content("""
                        {"foodCode":"B","previousFoodCode":"A","confirmed":true}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reviewStatus").value("PENDING_REVIEW"));
        mvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(jsonPath("$.foodCode").value("B"))
                .andExpect(jsonPath("$.servingSize").value("100mL"));
        var restarted = new NutritionReviews(mapper, directory.resolve("review.json").toString());
        assertEquals("B", restarted.approved("korean-1").orElseThrow().foodCode());
        assertEquals("A", restarted.history("korean-1").get(0).previous().foodCode());
        assertEquals(new BigDecimal("123.457"), restarted.approved("western-5").orElseThrow().energyKcal());
        mvc.perform(get(ADMIN + "/history")).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN + "/history").header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].previous.foodCode").value("A"))
                .andExpect(jsonPath("$[0].previous.energyKcal").value(142))
                .andExpect(jsonPath("$[0].next.foodCode").value("B"));
        mvc.perform(post(BASE + "/recommendations").contentType("application/json")
                .content("""
                        {"maxBudget":7000,"goal":"HIGH_PROTEIN","preferredMenuIds":["korean-1"]}
                        """)).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.basis == '100mL')].items[*].nutrition.foodCode",
                        org.hamcrest.Matchers.hasItem("B")));
        mvc.perform(decision("B", "REJECTED")).andExpect(status().isOk())
                .andExpect(jsonPath("$[1].reviewStatus").value("REJECTED"));
        mvc.perform(get(PUBLIC)).andExpect(status().isNoContent());
        mvc.perform(get(ADMIN + "/history").header("Authorization", TOKEN)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].previous.reviewStatus").value("APPROVED"));
    }

    private MockHttpServletRequestBuilder decision(String foodCode, String status) {
        return put(ADMIN + "/decision").header("Authorization", TOKEN).contentType("application/json")
                .content("{\"foodCode\":\"" + foodCode + "\",\"status\":\"" + status + "\"}");
    }
}
