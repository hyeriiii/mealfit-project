package kr.ac.cnu.campusmeal.nutrition;

import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class MealRecommendationController {
    private final MealRecommendations recommendations;

    MealRecommendationController(MealRecommendations recommendations) {
        this.recommendations = recommendations;
    }

    @PostMapping("/api/tools/campusmeal/recommendations")
    ResponseEntity<List<MealRecommendations.Group>> recommend(@RequestBody MealRecommendations.Criteria criteria) {
        if (criteria.goal() == null || (criteria.maxBudget() != null && criteria.maxBudget() < 0)
                || (criteria.minBudget() != null && (criteria.minBudget() < 0
                        || (criteria.maxBudget() != null && criteria.minBudget() > criteria.maxBudget())))
                || (criteria.resultLimit() != null && (criteria.resultLimit() < 1 || criteria.resultLimit() > 5))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(recommendations.recommend(criteria));
    }
}
