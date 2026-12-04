package kr.ac.cnu.campusmeal.nutrition;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
class MealRecommendations {
    enum Goal { BALANCED, WEIGHT_MANAGEMENT, HIGH_PROTEIN, LOW_SODIUM, HEARTY, NONE }

    record Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                    boolean prioritizeFavorites, Taste taste, Boolean useCommunitySignals, Integer minBudget,
                    Set<String> eatenMenuIds, boolean prioritizeNew, Map<String, Integer> personalRatings,
                    boolean excludeUnknownAllergens, Integer resultLimit, boolean portionRanking, boolean useKnn) {
        Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                 boolean prioritizeFavorites, Taste taste, Boolean useCommunitySignals, Integer minBudget,
                 Set<String> eatenMenuIds, boolean prioritizeNew, Map<String, Integer> personalRatings,
                 boolean excludeUnknownAllergens, Integer resultLimit, boolean portionRanking) {
            this(maxBudget, goal, preferredMenuIds, favoriteMenuIds, prioritizeFavorites, taste, useCommunitySignals,
                    minBudget, eatenMenuIds, prioritizeNew, personalRatings, excludeUnknownAllergens, resultLimit, portionRanking, false);
        }
        Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                 boolean prioritizeFavorites, Taste taste, Boolean useCommunitySignals, Integer minBudget,
                 Set<String> eatenMenuIds, boolean prioritizeNew, Map<String, Integer> personalRatings,
                 boolean excludeUnknownAllergens, Integer resultLimit) {
            this(maxBudget, goal, preferredMenuIds, favoriteMenuIds, prioritizeFavorites, taste, useCommunitySignals,
                    minBudget, eatenMenuIds, prioritizeNew, personalRatings, excludeUnknownAllergens, resultLimit, false);
        }

        Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                 boolean prioritizeFavorites, Taste taste) {
            this(maxBudget, goal, preferredMenuIds, favoriteMenuIds, prioritizeFavorites, taste,
                    null, null, null, false, null, false, null);
        }

        Criteria(Integer maxBudget, Goal goal, Set<String> preferredMenuIds, Set<String> favoriteMenuIds,
                 boolean prioritizeFavorites) {
            this(maxBudget, goal, preferredMenuIds, favoriteMenuIds, prioritizeFavorites, null);
        }
    }
    record Taste(Set<String> excluded, Set<String> allergies, Set<String> liked, Set<String> disliked, Set<String> tags) {}
    record AiRecommendation(String model, int neighbors, String reason) {}
    record Entry(String menuId, int price, List<String> reasons, NutritionCandidate nutrition, MealPortions.Portion portion,
                 @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
                 AiRecommendation ai) {}
    record Group(String basis, List<Entry> items) {}
    private record Option(Entry entry, int preference, double metric) {}

    private static final int MAX_RESULTS = 5;
    private static final int PREFERENCE_WEIGHT = 15;
    private static final int FAVORITE_WEIGHT = 5;
    private static final int NUTRITION_WEIGHT = 80;
    private static final int KNN_WEIGHT = 30;
    private static final Comparator<Option> FALLBACK_ORDER = Comparator.comparingInt(Option::preference).reversed()
            .thenComparingInt(o -> o.entry().price()).thenComparing(o -> o.entry().menuId());

    private final CampusMealCatalog catalog;
    private final NutritionReviews reviews;
    private final MealCommunity community;
    private final MealPortions portions;

    @org.springframework.beans.factory.annotation.Autowired
    MealRecommendations(CampusMealCatalog catalog, NutritionReviews reviews, MealCommunity community, MealPortions portions) {
        this.catalog = catalog;
        this.reviews = reviews;
        this.community = community;
        this.portions = portions;
    }

    MealRecommendations(CampusMealCatalog catalog, NutritionReviews reviews, MealCommunity community) {
        this(catalog, reviews, community, null);
    }

    MealRecommendations(CampusMealCatalog catalog, NutritionReviews reviews) {
        this(catalog, reviews, null);
    }

    List<Group> recommend(Criteria criteria) {
        var taste = criteria.taste() == null ? new Taste(null, null, null, null, null) : criteria.taste();
        Map<String, NutritionCandidate> approved = reviews.approvedByMenu();
        boolean applyKnn = criteria.useKnn() && criteria.portionRanking() && portions != null;
        var portionSnapshot = new HashMap<String, MealPortions.Portion>();
        var features = new HashMap<String, double[]>();
        var signals = new HashMap<String, MenuNeighbors.Signals>();
        if (applyKnn) catalog.meals().forEach((id, meal) -> {
            if (meal.extra() || contains(taste.excluded(), id)) return;
            var original = approved.get(id);
            var portion = portions.forMenu(id, original);
            portionSnapshot.put(id, portion);
            if (original == null || original.referenceOnly() || NutritionFoodGroups.review(meal, original).unsuitable()) return;
            var vector = MenuNeighbors.features(portion, meal.price());
            if (vector == null) return;
            features.put(id, vector);
            var signal = signal(criteria, id);
            if (signal != null) signals.put(id, signal);
        });
        Map<String, List<Option>> buckets = new LinkedHashMap<>();
        buckets.put("100g", new ArrayList<>());
        buckets.put("100mL", new ArrayList<>());
        buckets.put("예상 1인분", new ArrayList<>());
        buckets.put(null, new ArrayList<>());
        for (var row : catalog.meals().entrySet()) {
            var meal = row.getValue();
            if (meal.extra() || (criteria.maxBudget() != null && meal.price() > criteria.maxBudget())
                    || (criteria.minBudget() != null && meal.price() < criteria.minBudget())) continue;
            String id = row.getKey();
            if (contains(taste.excluded(), id) || !matches(taste.allergies(), meal.allergens()).isEmpty()) continue;
            if ((criteria.excludeUnknownAllergens() || applyKnn) && taste.allergies() != null && !taste.allergies().isEmpty()
                    && meal.allergens() == null) continue;
            var liked = matches(taste.liked(), meal.ingredients()).stream()
                    .filter(item -> !contains(taste.disliked(), item)).toList();
            var disliked = matches(taste.disliked(), meal.ingredients());
            var tags = new java.util.HashSet<>(meal.tastes());
            if (meal.name().contains("매운") || meal.name().contains("얼큰")) tags.add("매콤한 맛");
            if (meal.name().contains("국밥") || meal.name().endsWith("온면")) tags.add("국물 선호");
            var matchedTags = matches(taste.tags(), tags);
            NutritionCandidate nutrition = approved.get(id);
            var portion = portions == null ? null : portionSnapshot.containsKey(id)
                    ? portionSnapshot.get(id) : portions.forMenu(id, nutrition);
            boolean comparePortion = criteria.portionRanking() && portion != null;
            String basis = comparePortion ? (portion.comparable() ? "예상 1인분" : null) : basis(nutrition);
            var comparable = !comparePortion && nutrition != null
                    ? new MealPortions.Values(nutrition.energyKcal(), nutrition.carbohydrateG(), nutrition.proteinG(),
                        nutrition.fatG(), nutrition.sodiumMg())
                    : portion == null ? null : portion.values();
            double metric = basis == null ? Double.NaN : goalMetric(criteria.goal(), comparable);
            if (!Double.isFinite(metric)) basis = null;

            boolean preferred = criteria.preferredMenuIds() != null && criteria.preferredMenuIds().contains(id);
            boolean favorite = criteria.prioritizeFavorites() && criteria.favoriteMenuIds() != null
                    && criteria.favoriteMenuIds().contains(id);
            boolean eaten = contains(criteria.eatenMenuIds(), id);
            Integer rating = criteria.personalRatings() == null ? null : criteria.personalRatings().get(id);
            int ratingWeight = rating != null && rating >= 1 && rating <= 5 ? (rating - 3) * 4 : 0;
            int historyWeight = criteria.prioritizeNew() ? (eaten ? 0 : 8) : (eaten ? 4 : 0);
            int preference = (preferred ? PREFERENCE_WEIGHT : 0) + (favorite ? FAVORITE_WEIGHT : 0)
                    + (!liked.isEmpty() ? 8 : 0) - (!disliked.isEmpty() ? 12 : 0) + (!matchedTags.isEmpty() ? 5 : 0)
                    + historyWeight + ratingWeight;
            List<String> reasons = new ArrayList<>();
            reasons.add(criteria.maxBudget() == null && criteria.minBudget() == null
                    ? "예산 제한 없이 선택할 수 있어요." : "설정한 예산 범위에 들어요.");
            if (!liked.isEmpty()) reasons.set(0, reasons.get(0) + " 선호 재료 " + String.join(", ", liked) + "가 확인돼요.");
            else if (!matchedTags.isEmpty()) reasons.set(0, reasons.get(0) + " 메뉴 정보가 " + String.join(", ", matchedTags) + " 취향에 맞아요.");
            if (preferred) reasons.add("선호 메뉴에 포함돼 있어요.");
            if (favorite) reasons.add("즐겨찾기에 담은 메뉴예요.");
            if (ratingWeight > 0) reasons.add("내가 높은 별점을 준 메뉴예요.");
            if (historyWeight > 0) reasons.add(eaten ? "식단에 기록한 메뉴예요." : "아직 식단에 기록하지 않은 메뉴예요.");
            if (criteria.goal() == Goal.NONE) {
                reasons.add("예산과 선택한 선호 기준으로 추천했어요.");
            } else if (nutrition != null && nutrition.referenceOnly()) {
                reasons.add("별도 검토로 승인된 참고값이라 영양 순위에는 사용하지 않았어요.");
            } else if (basis == null) {
                reasons.add("비교 가능한 승인 영양정보가 부족해 식단 목표로 평가할 수 없어요.");
            } else {
                reasons.add(switch (criteria.goal()) {
                    case BALANCED -> basis + " 참고값의 탄수화물·단백질·지방 에너지 비율을 점수에 반영했어요.";
                    case WEIGHT_MANAGEMENT -> basis + " 참고값에서 열량이 낮을수록 높은 점수를 줬어요.";
                    case HIGH_PROTEIN -> basis + " 참고값에서 단백질이 많을수록 높은 점수를 줬어요.";
                    case LOW_SODIUM -> basis + " 참고값에서 나트륨이 적을수록 높은 점수를 줬어요.";
                    case HEARTY -> basis + " 참고값에서 열량이 높을수록 높은 점수를 줬어요.";
                    case NONE -> throw new IllegalStateException("No nutrition goal");
                });
            }
            buckets.get(basis).add(new Option(new Entry(id, meal.price(), List.copyOf(reasons), nutrition, portion, null),
                    preference, metric));
        }

        Map<String, MealCommunity.Stats> stats = new java.util.HashMap<>();
        if (community != null && !Boolean.FALSE.equals(criteria.useCommunitySignals())) {
            buckets.values().forEach(options -> options.forEach(option ->
                stats.put(option.entry().menuId(), community.stats(option.entry().menuId()))));
        }
        Comparator<Option> tie = Comparator.comparingInt(Option::preference).reversed()
                .thenComparing(Comparator.comparingDouble((Option option) -> {
                    var stat = stats.get(option.entry().menuId());
                    if (stat == null) return 0;
                    return Math.log1p(stat.hearts()) + (stat.average() == null ? 0
                            : (stat.average() - 3) * stat.reviewCount() / (stat.reviewCount() + 5.0));
                }).reversed()).thenComparing(FALLBACK_ORDER);
        buckets.forEach((basis, options) -> {
            Map<String, Double> scores = new HashMap<>();
            if (basis == null) {
                options.sort(tie);
                options.forEach(option -> scores.put(option.entry().menuId(), (double) option.preference()));
            } else {
                // Score only within this serving basis. Precompute before sorting the list.
                options.forEach(option -> {
                    long below = options.stream().filter(other -> other.metric() < option.metric()).count();
                    double rank = options.size() < 2 ? 0.5 : (double) below / (options.size() - 1);
                    scores.put(option.entry().menuId(), NUTRITION_WEIGHT * rank + option.preference());
                });
                options.sort(Comparator.<Option>comparingDouble(o -> scores.get(o.entry().menuId()))
                        .reversed().thenComparing(tie));
            }
            if (applyKnn && (basis != null || criteria.goal() == Goal.NONE)) {
                rerank(options, scores, tie, features, signals);
            }
        });

        // Take turns across independent sections without comparing their scores.
        Map<String, List<Entry>> selected = new LinkedHashMap<>();
        int limit = criteria.resultLimit() == null ? MAX_RESULTS : criteria.resultLimit();
        int count = 0;
        for (int index = 0; count < limit; index++) {
            boolean found = false;
            for (var section : buckets.entrySet()) {
                if (section.getValue().size() <= index) continue;
                selected.computeIfAbsent(section.getKey(), ignored -> new ArrayList<>())
                        .add(section.getValue().get(index).entry());
                found = true;
                if (++count == limit) break;
            }
            if (!found) break;
        }
        return selected.entrySet().stream().map(row -> new Group(row.getKey(), List.copyOf(row.getValue()))).toList();
    }

    private static boolean contains(Set<String> values, String individual) {
        return values != null && values.contains(individual);
    }

    private static MenuNeighbors.Signals signal(Criteria criteria, String id) {
        if (contains(criteria.preferredMenuIds(), id)) return new MenuNeighbors.Signals(3, "선호 메뉴");
        Integer rating = criteria.personalRatings() == null ? null : criteria.personalRatings().get(id);
        if (rating != null && rating >= 4 && rating <= 5) return new MenuNeighbors.Signals(2, "높은 별점을 준 메뉴");
        if (rating != null && rating >= 1 && rating <= 2) return null;
        if (criteria.prioritizeFavorites() && contains(criteria.favoriteMenuIds(), id)) {
            return new MenuNeighbors.Signals(2, "찜한 메뉴");
        }
        if (contains(criteria.eatenMenuIds(), id)) return new MenuNeighbors.Signals(1, "식단에 기록한 메뉴");
        return null;
    }

    private void rerank(List<Option> options, Map<String, Double> scores, Comparator<Option> tie,
                        Map<String, double[]> features, Map<String, MenuNeighbors.Signals> signals) {
        var matches = MenuNeighbors.score(features, signals, options.stream().map(o -> o.entry().menuId()).toList());
        if (matches.values().stream().map(MenuNeighbors.Match::similarity).distinct().limit(2).count() < 2) return;
        var ranked = options.stream().filter(o -> matches.containsKey(o.entry().menuId()))
                .sorted(Comparator.<Option>comparingDouble(o -> scores.get(o.entry().menuId())
                        + KNN_WEIGHT * matches.get(o.entry().menuId()).similarity()).reversed().thenComparing(tie))
                .iterator();
        // Leave rule-only options in their original positions.
        for (int i = 0; i < options.size(); i++) {
            if (!matches.containsKey(options.get(i).entry().menuId())) continue;
            var option = ranked.next();
            var entry = option.entry();
            var match = matches.get(entry.menuId());
            String reason = match.reason() + " ‘" + catalog.meals().get(match.nearestId()).name()
                    + "’에 가까운 예상 1인분 영양 구성과 가격을 반영했어요.";
            options.set(i, new Option(new Entry(entry.menuId(), entry.price(), entry.reasons(), entry.nutrition(),
                    entry.portion(), new AiRecommendation(MenuNeighbors.MODEL, match.neighbors(), reason)),
                    option.preference(), option.metric()));
        }
    }

    private static List<String> matches(Set<String> requested, Set<String> confirmed) {
        if (confirmed == null) return List.of();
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

    private static double goalMetric(Goal goal, MealPortions.Values nutrition) {
        return switch (goal) {
            case WEIGHT_MANAGEMENT -> -nonnegative(nutrition.energyKcal());
            case HIGH_PROTEIN -> nonnegative(nutrition.proteinG());
            case LOW_SODIUM -> -nonnegative(nutrition.sodiumMg());
            case HEARTY -> nonnegative(nutrition.energyKcal());
            case NONE -> Double.NaN;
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
