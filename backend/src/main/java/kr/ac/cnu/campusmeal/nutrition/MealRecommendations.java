package kr.ac.cnu.campusmeal.nutrition;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
class MealRecommendations {
    enum Goal { BALANCED, WEIGHT_MANAGEMENT, HIGH_PROTEIN, LOW_SODIUM }

    record Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                    boolean prioritizeFavorites, Taste taste) {
        Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                 boolean prioritizeFavorites) {
            this(maxBudget, goal, preferredMenuIds, favoriteMenuIds, prioritizeFavorites, null);
        }
    }
    record Taste(Set<String> excluded, Set<String> allergies, Set<String> liked, Set<String> disliked, Set<String> tags) {}
    record Entry(String menuId, int price, List<String> reasons, NutritionCandidate nutrition) {}
    record Group(String basis, List<Entry> items) {}
    private record Option(Entry entry, int preference, double metric) {}

    private static final int MAX_RESULTS = 5;
    private static final int PREFERENCE_WEIGHT = 15;
    private static final int FAVORITE_WEIGHT = 5;
    private static final int NUTRITION_WEIGHT = 80;
    private static final Comparator<Option> FALLBACK_ORDER = Comparator.comparingInt(Option::preference).reversed()
            .thenComparingInt(o -> o.entry().price()).thenComparing(o -> o.entry().menuId());

    private final CampusMealCatalog catalog;
    private final NutritionReviews reviews;
    private final MealCommunity community;

    @org.springframework.beans.factory.annotation.Autowired
    MealRecommendations(CampusMealCatalog catalog, NutritionReviews reviews, MealCommunity community) {
        this.catalog = catalog;
        this.reviews = reviews;
        this.community = community;
    }

    MealRecommendations(CampusMealCatalog catalog, NutritionReviews reviews) {
        this(catalog, reviews, null);
    }

    List<Group> recommend(Criteria criteria) {
        var taste = criteria.taste() == null ? new Taste(null, null, null, null, null) : criteria.taste();
        Map<String, NutritionCandidate> approved = reviews.approvedByMenu();
        Map<String, List<Option>> buckets = new LinkedHashMap<>();
        buckets.put("100g", new ArrayList<>());
        buckets.put("100mL", new ArrayList<>());
        buckets.put(null, new ArrayList<>());
        for (var row : catalog.meals().entrySet()) {
            var meal = row.getValue();
            if (meal.extra() || (criteria.maxBudget() != null && meal.price() > criteria.maxBudget())) continue;
            String id = row.getKey();
            if (contains(taste.excluded(), id) || !matches(taste.allergies(), meal.allergens()).isEmpty()) continue;
            var liked = matches(taste.liked(), meal.ingredients()).stream()
                    .filter(item -> !contains(taste.disliked(), item)).toList();
            var disliked = matches(taste.disliked(), meal.ingredients());
            var tags = new java.util.HashSet<>(meal.tastes());
            if (meal.name().contains("매운") || meal.name().contains("얼큰")) tags.add("매콤한 맛");
            if (meal.name().contains("국밥") || meal.name().endsWith("온면")) tags.add("국물 선호");
            var matchedTags = matches(taste.tags(), tags);
            NutritionCandidate nutrition = approved.get(id);
            String basis = basis(nutrition);
            double metric = basis == null ? Double.NaN : goalMetric(criteria.goal(), nutrition);
            if (!Double.isFinite(metric)) basis = null;

            boolean preferred = criteria.preferredMenuIds() != null && criteria.preferredMenuIds().contains(id);
            boolean favorite = criteria.prioritizeFavorites() && criteria.favoriteMenuIds() != null
                    && criteria.favoriteMenuIds().contains(id);
            int preference = (preferred ? PREFERENCE_WEIGHT : 0) + (favorite ? FAVORITE_WEIGHT : 0)
                    + (!liked.isEmpty() ? 8 : 0) - (!disliked.isEmpty() ? 12 : 0) + (!matchedTags.isEmpty() ? 5 : 0);
            List<String> reasons = new ArrayList<>();
            reasons.add(criteria.maxBudget() == null ? "예산 제한 없이 선택할 수 있어요." : "설정한 예산 이내예요.");
            if (!liked.isEmpty()) reasons.set(0, reasons.get(0) + " 선호 재료 " + String.join(", ", liked) + "가 확인돼요.");
            else if (!matchedTags.isEmpty()) reasons.set(0, reasons.get(0) + " 메뉴 정보가 " + String.join(", ", matchedTags) + " 취향에 맞아요.");
            if (preferred) reasons.add("선호 메뉴에 포함돼 있어요.");
            if (favorite) reasons.add("즐겨찾기에 담은 메뉴예요.");
            if (nutrition != null && nutrition.referenceOnly()) {
                reasons.add("별도 검토로 승인된 참고값이라 영양 순위에는 사용하지 않았어요.");
            } else if (basis == null) {
                reasons.add("비교 가능한 승인 영양정보가 부족해 식단 목표로 평가할 수 없어요.");
            } else {
                reasons.add(switch (criteria.goal()) {
                    case BALANCED -> basis + " 참고값의 탄수화물·단백질·지방 에너지 비율을 점수에 반영했어요.";
                    case WEIGHT_MANAGEMENT -> basis + " 참고값에서 열량이 낮을수록 높은 점수를 줬어요.";
                    case HIGH_PROTEIN -> basis + " 참고값에서 단백질이 많을수록 높은 점수를 줬어요.";
                    case LOW_SODIUM -> basis + " 참고값에서 나트륨이 적을수록 높은 점수를 줬어요.";
                });
            }
            buckets.get(basis).add(new Option(new Entry(id, meal.price(), List.copyOf(reasons), nutrition), preference, metric));
        }

        Map<String, MealCommunity.Stats> stats = new java.util.HashMap<>();
        if (community != null) buckets.values().forEach(options -> options.forEach(option ->
                stats.put(option.entry().menuId(), community.stats(option.entry().menuId()))));
        Comparator<Option> tie = Comparator.comparingInt(Option::preference).reversed()
                .thenComparing(Comparator.comparingDouble((Option option) -> {
                    var stat = stats.get(option.entry().menuId());
                    if (stat == null) return 0;
                    return Math.log1p(stat.hearts()) + (stat.average() == null ? 0
                            : (stat.average() - 3) * stat.reviewCount() / (stat.reviewCount() + 5.0));
                }).reversed()).thenComparing(FALLBACK_ORDER);
        buckets.forEach((basis, options) -> {
            if (basis == null) {
                options.sort(tie);
            } else {
                // Score only within this serving basis. Precompute before sorting the list.
                Map<String, Double> scores = new java.util.HashMap<>();
                options.forEach(option -> {
                    long below = options.stream().filter(other -> other.metric() < option.metric()).count();
                    double rank = options.size() < 2 ? 0.5 : (double) below / (options.size() - 1);
                    scores.put(option.entry().menuId(), NUTRITION_WEIGHT * rank + option.preference());
                });
                options.sort(Comparator.<Option>comparingDouble(o -> scores.get(o.entry().menuId()))
                        .reversed().thenComparing(tie));
            }
        });

        // Take turns across independent sections without comparing their scores.
        Map<String, List<Entry>> selected = new LinkedHashMap<>();
        int count = 0;
        for (int index = 0; count < MAX_RESULTS; index++) {
            boolean found = false;
            for (var section : buckets.entrySet()) {
                if (section.getValue().size() <= index) continue;
                selected.computeIfAbsent(section.getKey(), ignored -> new ArrayList<>())
                        .add(section.getValue().get(index).entry());
                found = true;
                if (++count == MAX_RESULTS) break;
            }
            if (!found) break;
        }
        return selected.entrySet().stream().map(row -> new Group(row.getKey(), List.copyOf(row.getValue()))).toList();
    }

    private static boolean contains(Set<String> values, String individual) {
        return values != null && values.contains(individual);
    }

    private static List<String> matches(Set<String> requested, Set<String> confirmed) {
        return confirmed.stream().filter(value -> contains(requested, value)).sorted().toList();
    }

    private static String basis(NutritionCandidate nutrition) {
        if (nutrition == null || nutrition.referenceOnly() || nutrition.servingSize() == null) return null;
        return switch (nutrition.servingSize().replaceAll("\\s+", "").toLowerCase(Locale.ROOT)) {
            case "100g" -> "100g";
            case "100ml" -> "100mL";
            default -> null;
        };
    }

    private static double goalMetric(Goal goal, NutritionCandidate nutrition) {
        return switch (goal) {
            case WEIGHT_MANAGEMENT -> -nonnegative(nutrition.energyKcal());
            case HIGH_PROTEIN -> nonnegative(nutrition.proteinG());
            case LOW_SODIUM -> -nonnegative(nutrition.sodiumMg());
            case BALANCED -> {
                double carb = 4 * nonnegative(nutrition.carbohydrateG());
                double protein = 4 * nonnegative(nutrition.proteinG());
                double fat = 9 * nonnegative(nutrition.fatG());
                double total = carb + protein + fat;
                // Product heuristic for relative ranking, not a personalized nutrition target.
                yield total > 0 && Double.isFinite(total)
                        ? -(Math.abs(carb / total - .55) + Math.abs(protein / total - .20) + Math.abs(fat / total - .25))
                        : Double.NaN;
            }
        };
    }

    private static double nonnegative(BigDecimal value) {
        return value != null && value.signum() >= 0 ? value.doubleValue() : Double.NaN;
    }
}
