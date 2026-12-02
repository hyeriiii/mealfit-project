package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NutritionBatchSearchTest {
    @TempDir Path directory;

    @Test
    void searchesWholeCatalogOncePerDistinctNameAndReusesSavedAndEmptyResultsAfterRestart() throws Exception {
        var json = new ObjectMapper();
        var catalog = new CampusMealCatalog(json);
        String file = directory.resolve("reviews.json").toString();
        var reviews = new NutritionReviews(json, file);
        reviews.importCandidates("korean-1", List.of(candidate("legacy", "비빔밥", true, "100g")));
        var client = mock(FoodNutritionClient.class);
        var entered = new CountDownLatch(1);
        var allow = new CountDownLatch(1);
        var attempts = new AtomicInteger();
        when(client.search(anyString(), eq(1), eq(20))).thenAnswer(call -> {
            if (attempts.incrementAndGet() == 1) {
                entered.countDown();
                if (!allow.await(2, TimeUnit.SECONDS)) throw new IllegalStateException("test timed out");
                throw new FoodApiException(FoodApiException.Reason.CONNECTION_ERROR);
            }
            String name = call.getArgument(0);
            var found = name.equals("공기밥")
                    ? List.of(candidate("rice", name, true, "100g"), candidate("unrelated", "커피", false, "100g"))
                    : List.<NutritionCandidate>of();
            return new NutritionSearchResult(name, 1, 20, (long) found.size(), found);
        });
        var process = new NutritionBatchSearch(client, catalog, reviews, json, file, 0);
        try {
            assertTrue(process.start());
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertFalse(process.start());
            allow.countDown();
            finish(process);
            var rows = process.progress().rows();
            assertEquals(39, rows.size());
            assertFalse(catalog.meals().containsKey("ramen-2"));
            assertFalse(catalog.meals().containsKey("korean-7"));
            assertTrue(rows.stream().allMatch(row -> row.state() == NutritionBatchSearch.State.COMPLETE));
            assertTrue(rows.stream().filter(row -> row.name().equals("공기밥"))
                    .allMatch(row -> row.extra() && row.candidateCount() == 1 && row.approvedFoodCode() == null));
            assertEquals(NutritionBatchSearch.Match.NO_MATCH, rows.stream()
                    .filter(row -> row.menuId().equals("ramen-1")).findFirst().orElseThrow().match());
            long terms = catalog.meals().entrySet().stream().filter(row -> !row.getKey().equals("korean-1"))
                    .flatMap(row -> NutritionSearchTerms.forMenu(row.getValue().name()).stream()).distinct().count();
            verify(client, times(Math.toIntExact(terms + 1))).search(anyString(), eq(1), eq(20));
            verify(client, never()).search(eq("비빔밥"), anyInt(), anyInt());
            verify(client, times(1)).search("공기밥", 1, 20);
        } finally {
            allow.countDown();
            process.stop();
        }

        var restarted = new NutritionBatchSearch(client, catalog, new NutritionReviews(json, file), json, file, 0);
        try {
            clearInvocations(client);
            assertTrue(restarted.start());
            finish(restarted);
            verifyNoInteractions(client);
        } finally {
            restarted.stop();
        }
    }

    @Test
    void fallsBackFromCachedEmptyOriginalAndStopsAfterFindingAReviewCandidate() throws Exception {
        var json = new ObjectMapper();
        var catalog = new CampusMealCatalog(json);
        String file = directory.resolve("fallback.json").toString();
        var reviews = new NutritionReviews(json, file);
        var client = mock(FoodNutritionClient.class);
        when(client.search(eq("고소한카레덮밥"), eq(1), eq(20))).thenReturn(
                new NutritionSearchResult("고소한카레덮밥", 1, 20, 0L, List.of()));
        when(client.search(eq("카레덮밥"), eq(1), eq(20))).thenReturn(
                new NutritionSearchResult("카레덮밥", 1, 20, 1L, List.of(candidate("curry", "카레덮밥", true, "100g"))));
        try {
            var first = new NutritionBatchSearch(client, catalog, reviews, json, file, 0);
            try {
                first.load("japanese-3", "고소한카레덮밥", 1);
                assertNull(first.progress().rows().stream().filter(row -> row.menuId().equals("japanese-3"))
                        .findFirst().orElseThrow().match());
            } finally { first.stop(); }

            var resumed = new NutritionBatchSearch(client, catalog, reviews, json, file, 0);
            try {
                resumed.searchMenu("japanese-3", "고소한카레덮밥");
                var result = reviews.candidates("japanese-3").get(0);
                assertEquals("카레덮밥", result.searchTerm());
                assertFalse(result.exactMatch());
                assertEquals("PENDING_REVIEW", result.reviewStatus());
                assertTrue(reviews.approved("japanese-3").isEmpty());
                var row = resumed.progress().rows().stream().filter(r -> r.menuId().equals("japanese-3")).findFirst().orElseThrow();
                assertEquals(List.of("고소한카레덮밥", "카레덮밥"), row.searchTerms());
                assertEquals(NutritionBatchSearch.Match.REVIEW_REQUIRED, row.match());
            } finally { resumed.stop(); }
        } finally {
            verify(client, times(1)).search("고소한카레덮밥", 1, 20);
            verify(client, never()).search(eq("카레라이스"), anyInt(), anyInt());
        }
    }

    @Test
    void targetsOnlyUnapprovedMenusAndLooksPastPersistedPopcorn() throws Exception {
        var json = new ObjectMapper();
        var catalog = new CampusMealCatalog(json);
        String file = directory.resolve("targeted.json").toString();
        var reviews = new NutritionReviews(json, file);
        var client = mock(FoodNutritionClient.class);
        var approved = candidate("approved", "비빔밥", true, "100g");
        reviews.importCandidates("korean-1", List.of(approved));
        reviews.decide("korean-1", approved.foodCode(), NutritionReviews.Status.APPROVED);
        reviews.importCandidates("chinese-7", List.of(candidate("pop", "마라맛팝콘", false, "100g")));
        when(client.search("마라장", 1, 20)).thenReturn(new NutritionSearchResult("마라장", 1, 20, 0L, List.of()));
        when(client.search("마라소스", 1, 20)).thenReturn(
                new NutritionSearchResult("마라소스", 1, 20, 1L, List.of(candidate("sauce", "마라소스", true, "100g"))));
        var batch = new NutritionBatchSearch(client, catalog, reviews, json, file, 0);
        try {
            batch.searchUnapprovedMenu("korean-1", catalog.meals().get("korean-1"));
            verifyNoInteractions(client);
            batch.searchUnapprovedMenu("chinese-7", catalog.meals().get("chinese-7"));
            verify(client, times(1)).search("마라장", 1, 20);
            batch.searchUnapprovedMenu("chinese-7", catalog.meals().get("chinese-7"));
            verify(client, times(1)).search("마라소스", 1, 20);
            verifyNoMoreInteractions(client);
            assertEquals("approved", reviews.approved("korean-1").orElseThrow().foodCode());
            assertTrue(reviews.approved("chinese-7").isEmpty());
            var row = batch.progress().rows().stream().filter(r -> r.menuId().equals("chinese-7"))
                    .findFirst().orElseThrow();
            assertEquals(NutritionFoodGroups.Group.SAUCE, row.foodGroup());
            assertEquals(2, row.candidateCount());
            assertEquals(1, row.suitableCount());
        } finally { batch.stop(); }
    }

    @Test
    void appliesConfirmedFoodCompositionToTheRemainingMenuTypes() {
        var cheese = new CampusMealCatalog.Meal("치즈 추가", 1500, true);
        assertFalse(NutritionFoodGroups.review(cheese, candidate("a", "슈레드 모짜렐라 치즈", false, "100g")).unsuitable());
        assertTrue(NutritionFoodGroups.review(cheese, candidate("b", "모짜렐라 치즈돈가스", false, "100g")).unsuitable());
        assertTrue(NutritionFoodGroups.review(cheese, candidate("c", "모짜렐라 치즈피자", false, "100g")).unsuitable());
        var sauce = new CampusMealCatalog.Meal("마라맛", 500, true);
        assertFalse(NutritionFoodGroups.review(sauce, candidate("d", "사천 마라장", false, "100g")).unsuitable());
        assertFalse(NutritionFoodGroups.review(sauce, candidate("e", "마라탕소스", false, "100mL")).unsuitable());
        assertTrue(NutritionFoodGroups.review(sauce, candidate("f", "마라탕 완성 음식", false, "100g")).unsuitable());
        var soup = new CampusMealCatalog.Meal("매운온국밥", 6500, false);
        assertTrue(NutritionFoodGroups.review(soup, candidate("g", "얼큰소고기국밥", false, "100g")).unsuitable());
        assertTrue(NutritionFoodGroups.review(soup, candidate("h", "매운돼지머리국밥", false, "100g")).unsuitable());
        assertNotNull(NutritionFoodGroups.review(soup, candidate("i", "얼큰채소국밥", false, "100g")).compositionWarning());
    }

    @Test
    void classifiesExactSimilarMissingBasisAndMultipleCandidates() {
        var exact = candidate("a", "비빔밥", true, "100g");
        var similar = candidate("b", "돌솥 비빔밥", false, "100mL");
        assertTrue(NutritionBatchSearch.related("비빔밥", similar));
        assertFalse(NutritionBatchSearch.related("비빔밥", candidate("c", "커피", false, "100mL")));
        assertEquals(NutritionBatchSearch.Match.NO_MATCH, NutritionBatchSearch.classify(List.of(), "비빔밥"));
        assertEquals(NutritionBatchSearch.Match.EXACT_MATCH, NutritionBatchSearch.classify(List.of(exact), "비빔밥"));
        assertEquals(NutritionBatchSearch.Match.SIMILAR_MATCH, NutritionBatchSearch.classify(List.of(similar), "비빔밥"));
        assertEquals(NutritionBatchSearch.Match.REVIEW_REQUIRED, NutritionBatchSearch.classify(List.of(exact, similar), "비빔밥"));
        assertEquals(NutritionBatchSearch.Match.REVIEW_REQUIRED,
                NutritionBatchSearch.classify(List.of(candidate("d", "비빔밥", true, null)), "비빔밥"));
    }

    private static void finish(NutritionBatchSearch process) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (process.progress().running() && System.nanoTime() < deadline) Thread.sleep(10);
        assertFalse(process.progress().running());
    }

    private static NutritionCandidate candidate(String code, String name, boolean exact, String basis) {
        return new NutritionCandidate(code, name, exact, "PENDING_REVIEW", basis, BigDecimal.ONE,
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, null, BigDecimal.ONE, "식약처");
    }
}
