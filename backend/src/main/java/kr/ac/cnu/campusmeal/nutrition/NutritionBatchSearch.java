package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("nutrition-review-local")
class NutritionBatchSearch {
    enum Match { EXACT_MATCH, SIMILAR_MATCH, NO_MATCH, REVIEW_REQUIRED }
    enum State { UNSEARCHED, SEARCHING, COMPLETE, FAILED }
    record Row(String menuId, String name, int price, boolean extra, State state, Match match,
               int candidateCount, String approvedFoodCode, String error, List<String> searchTerms,
               NutritionFoodGroups.Group foodGroup, int suitableCount, List<String> targetedTerms) {}
    record Progress(boolean running, List<Row> rows) {}

    private static final int MAX_ATTEMPTS = 3;
    private static final int PAGE_SIZE = 20;
    private final FoodNutritionClient client;
    private final CampusMealCatalog catalog;
    private final NutritionReviews reviews;
    private final ObjectMapper json;
    private final Path cacheFile;
    private final Path historyFile;
    private final long intervalMillis;
    private final Map<String, String> failures = new ConcurrentHashMap<>();
    private final java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Map<String, NutritionSearchResult> cache;
    private volatile Map<String, List<String>> history;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile String currentMenuId;
    private long nextCall;

    NutritionBatchSearch(FoodNutritionClient client, CampusMealCatalog catalog, NutritionReviews reviews, ObjectMapper json,
            @Value("${campusmeal.review-file:.campusmeal/nutrition-reviews.json}") String reviewFile,
            @Value("${campusmeal.search-interval-ms:750}") long intervalMillis) throws IOException {
        this.client = client;
        this.catalog = catalog;
        this.reviews = reviews;
        this.json = json;
        this.intervalMillis = Math.max(0, intervalMillis);
        Path file = Path.of(reviewFile).toAbsolutePath().normalize();
        cacheFile = file.resolveSibling(file.getFileName() + ".search-cache.json");
        historyFile = file.resolveSibling(file.getFileName() + ".search-terms.json");
        cache = Files.exists(cacheFile)
                ? Map.copyOf(json.readValue(cacheFile.toFile(), new TypeReference<Map<String, NutritionSearchResult>>() {}))
                : Map.of();
        history = Files.exists(historyFile)
                ? Map.copyOf(json.readValue(historyFile.toFile(), new TypeReference<Map<String, List<String>>>() {}))
                : Map.of();
    }

    boolean start() {
        return start(false);
    }

    boolean startUnapproved() {
        return start(true);
    }

    private boolean start(boolean unapprovedOnly) {
        if (!running.compareAndSet(false, true)) return false;
        worker.execute(() -> searchAll(unapprovedOnly));
        return true;
    }

    private void searchAll(boolean unapprovedOnly) {
        try {
            for (var row : orderedMenus()) {
                String id = row.getKey();
                if (Thread.currentThread().isInterrupted()) return;
                if (unapprovedOnly ? reviews.approved(id).isPresent() : !reviews.candidates(id).isEmpty()) continue;
                currentMenuId = id;
                try {
                    if (unapprovedOnly) searchUnapprovedMenu(id, row.getValue());
                    else searchMenu(id, row.getValue().name());
                } catch (FoodApiException failure) {
                    if (failure.keyMissing() || failure.reason() == FoodApiException.Reason.ACCESS_DENIED
                            || failure.reason() == FoodApiException.Reason.RATE_LIMITED) return;
                } catch (IOException failure) {
                    // A storage failure may affect every remaining menu.
                    return;
                }
            }
        } finally {
            currentMenuId = null;
            running.set(false);
        }
    }

    void searchUnapprovedMenu(String menuId, CampusMealCatalog.Meal meal) throws IOException {
        if (reviews.approved(menuId).isPresent() || hasReviewableCandidate(menuId, meal)) return;
        for (String term : NutritionFoodGroups.searchTerms(meal)) {
            if (reviews.approved(menuId).isPresent()) return;
            load(menuId, meal.name(), term, 1, true);
            if (hasReviewableCandidate(menuId, meal)) return;
        }
    }

    private boolean hasReviewableCandidate(String menuId, CampusMealCatalog.Meal meal) {
        return reviews.candidates(menuId).stream()
                .anyMatch(c -> !c.reviewStatus().equals("REJECTED") && !NutritionFoodGroups.review(meal, c).unsuitable());
    }

    void searchMenu(String menuId, String schoolName) throws IOException {
        for (String term : NutritionSearchTerms.forMenu(schoolName)) {
            if (!reviews.candidates(menuId).isEmpty()) return;
            if (!load(menuId, schoolName, term, 1).candidates().isEmpty()) return;
        }
    }

    NutritionSearchResult load(String menuId, String name, int page) throws IOException {
        return load(menuId, name, name, page);
    }

    NutritionSearchResult ingredientCandidates(RamenIngredients ingredient, int page) throws IOException {
        var result = cachedSearch(ingredient.term, page);
        var candidates = result.candidates().stream().filter(ingredient::includes).toList();
        return new NutritionSearchResult(result.query(), page, PAGE_SIZE, result.totalCount(), candidates);
    }

    java.util.Optional<NutritionCandidate> cachedIngredient(RamenIngredients ingredient, int page, String foodCode) {
        var result = cache.get(cacheKey(ingredient.term, page));
        return result == null ? java.util.Optional.empty() : result.candidates().stream()
                .filter(ingredient::includes).filter(c -> c.foodCode().equals(foodCode)).findFirst();
    }

    NutritionSearchResult load(String menuId, String schoolName, String requestedTerm, int page) throws IOException {
        return load(menuId, schoolName, requestedTerm, page, false);
    }

    private NutritionSearchResult load(String menuId, String schoolName, String requestedTerm, int page,
                                       boolean unapprovedOnly) throws IOException {
        String term = NutritionSearchTerms.normalize(requestedTerm);
        try {
            var found = cachedSearch(term, page);
            var candidates = found.candidates().stream()
                    .filter(candidate -> !menuId.equals("korean-7") || NutritionFoodGroups.cheeseIngredient(candidate.foodName()))
                    .map(candidate -> candidate.withSearchTerm(schoolName, term)).toList();
            if (unapprovedOnly) reviews.importForUnapproved(menuId, candidates);
            else reviews.importCandidates(menuId, candidates);
            recordTerm(menuId, term);
            failures.remove(menuId);
            return new NutritionSearchResult(term, page, PAGE_SIZE, found.totalCount(), candidates);
        } catch (FoodApiException failure) {
            failures.put(menuId, failure.reason().name());
            throw failure;
        } catch (IOException failure) {
            failures.put(menuId, "STORAGE_ERROR");
            throw failure;
        }
    }

    private synchronized void recordTerm(String menuId, String term) throws IOException {
        var terms = new LinkedHashSet<>(history.getOrDefault(menuId, List.of()));
        if (!terms.add(term)) return;
        var next = new LinkedHashMap<>(history);
        next.put(menuId, List.copyOf(terms));
        NutritionReviews.writeAtomically(json, historyFile, next);
        history = Map.copyOf(next);
    }

    private synchronized NutritionSearchResult cachedSearch(String name, int page) throws IOException {
        String key = cacheKey(name, page);
        NutritionSearchResult existing = cache.get(key);
        if (existing != null) return existing;
        for (int attempt = 1; ; attempt++) {
            try {
                pace();
                var found = client.search(name, page, PAGE_SIZE);
                var result = new NutritionSearchResult(name, page, PAGE_SIZE, found.totalCount(),
                        found.candidates().stream().filter(candidate -> related(name, candidate)).toList());
                var next = new LinkedHashMap<>(cache);
                next.put(key, result);
                NutritionReviews.writeAtomically(json, cacheFile, next);
                cache = Map.copyOf(next);
                return result;
            } catch (FoodApiException failure) {
                if (attempt >= MAX_ATTEMPTS || !retryable(failure.reason())) throw failure;
                long wait = Math.max(intervalMillis * attempt, failure.reason() == FoodApiException.Reason.RATE_LIMITED
                        ? intervalMillis * 4 : 0);
                nextCall = Math.max(nextCall, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(wait));
            }
        }
    }

    private void pace() throws IOException {
        long remaining = nextCall - System.nanoTime();
        try {
            if (remaining > 0) TimeUnit.NANOSECONDS.sleep(remaining);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Nutrition search interrupted");
        }
        nextCall = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(intervalMillis);
    }

    static boolean retryable(FoodApiException.Reason reason) {
        return switch (reason) {
            case CONNECTION_ERROR, RATE_LIMITED, HTTP_ERROR, PROVIDER_ERROR -> true;
            default -> false;
        };
    }

    Progress progress() {
        return new Progress(running.get(), orderedMenus().stream().map(row -> {
            String id = row.getKey();
            var meal = row.getValue();
            var candidates = reviews.candidates(id);
            var suitable = candidates.stream().filter(c -> !NutritionFoodGroups.review(meal, c).unsuitable()).toList();
            String error = failures.get(id);
            boolean exhausted = NutritionSearchTerms.forMenu(meal.name()).stream().allMatch(term -> {
                var firstPage = cache.get(cacheKey(term, 1));
                return firstPage != null && firstPage.candidates().isEmpty();
            });
            boolean checked = !candidates.isEmpty() || exhausted;
            State state = id.equals(currentMenuId) ? State.SEARCHING : error != null ? State.FAILED
                    : checked ? State.COMPLETE : State.UNSEARCHED;
            return new Row(id, meal.name(), meal.price(), meal.extra(), state,
                    checked ? classify(suitable, meal.name()) : null, candidates.size(),
                    candidates.stream().filter(c -> c.reviewStatus().equals("APPROVED"))
                            .map(NutritionCandidate::foodCode).findFirst().orElse(null), error,
                    history.getOrDefault(id, List.of()), NutritionFoodGroups.group(meal), suitable.size(),
                    NutritionFoodGroups.searchTerms(meal));
        }).toList());
    }

    private List<Map.Entry<String, CampusMealCatalog.Meal>> orderedMenus() {
        return catalog.meals().entrySet().stream().sorted(Comparator
                .<Map.Entry<String, CampusMealCatalog.Meal>, Boolean>comparing(row -> row.getValue().extra())
                .thenComparing(Map.Entry::getKey)).toList();
    }

    static Match classify(List<NutritionCandidate> candidates, String schoolName) {
        if (candidates.isEmpty()) return Match.NO_MATCH;
        NutritionCandidate first = candidates.get(0);
        if (candidates.size() > 1
                || (first.searchTerm() != null && !NutritionSearchTerms.sameName(first.searchTerm(), schoolName))
                || first.energyKcal() == null || first.carbohydrateG() == null || first.proteinG() == null
                || first.fatG() == null || first.sodiumMg() == null || first.servingSize() == null
                || !first.servingSize().strip().matches("(?i)\\d+(?:[.,]\\d+)?\\s*(g|ml)")) return Match.REVIEW_REQUIRED;
        return first.exactMatch() ? Match.EXACT_MATCH : Match.SIMILAR_MATCH;
    }

    static boolean related(String query, NutritionCandidate candidate) {
        if (candidate.exactMatch()) return true;
        String a = comparableName(query);
        String b = comparableName(candidate.foodName());
        return Math.min(a.length(), b.length()) >= 2 && (a.contains(b) || b.contains(a));
    }

    private static String comparableName(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String cacheKey(String name, int page) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC) + "#" + page;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
