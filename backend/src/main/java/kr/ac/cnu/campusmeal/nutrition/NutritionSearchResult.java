package kr.ac.cnu.campusmeal.nutrition;

import java.util.List;

public record NutritionSearchResult(
        String query, int pageNo, int numOfRows, Long totalCount, List<NutritionCandidate> candidates
) {}
