package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Profile("nutrition-review-local")
@RestController
@RequestMapping("/api/tools/campusmeal/admin/nutrition")
class NutritionEstimateAdminController {
    private final NutritionEstimates estimates;
    private final NutritionBatchSearch searches;
    private final NutritionReviews reviews;
    private final CampusMealCatalog catalog;

    NutritionEstimateAdminController(NutritionEstimates estimates, NutritionBatchSearch searches,
                                     NutritionReviews reviews, CampusMealCatalog catalog) {
        this.estimates = estimates;
        this.searches = searches;
        this.reviews = reviews;
        this.catalog = catalog;
    }

    @PutMapping("/{menuId}/estimate")
    ResponseEntity<NutritionEstimates.Estimate> save(@PathVariable String menuId, @RequestBody Request request)
            throws IOException {
        catalog.requireVisible(menuId);
        Set<String> expected = switch (menuId) {
            case "ramen-2" -> Set.of("RAMEN", "RICE_CAKE", "DUMPLING");
            case "chinese-7" -> Set.of("SAUCE");
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        };
        if (!request.confirmed() || request.ingredients() == null || request.ingredients().size() != expected.size()) {
            throw invalid();
        }
        var roles = new HashSet<String>();
        var ingredients = new ArrayList<NutritionEstimates.Ingredient>();
        for (Input input : request.ingredients()) {
            if (input == null || input.role() == null || !expected.contains(input.role()) || !roles.add(input.role())
                    || input.product() == null || input.product().isBlank() || input.product().length() > 150
                    || input.foodCode() == null || input.foodCode().isBlank() || input.pageNo() < 1) throw invalid();
            NutritionCandidate source;
            if (input.role().equals("SAUCE")) {
                var meal = catalog.meals().get(menuId);
                source = reviews.candidates(menuId).stream().filter(candidate -> candidate.foodCode().equals(input.foodCode()))
                        .filter(candidate -> !candidate.reviewStatus().equals("REJECTED"))
                        .filter(candidate -> !NutritionFoodGroups.review(meal, candidate).unsuitable())
                        .findFirst().orElseThrow(NutritionEstimateAdminController::invalid);
            } else {
                source = searches.cachedIngredient(RamenIngredients.valueOf(input.role()), input.pageNo(), input.foodCode())
                        .orElseThrow(NutritionEstimateAdminController::invalid);
            }
            ingredients.add(new NutritionEstimates.Ingredient(input.role(), input.product().strip(), input.grams(), source.publicView()));
        }
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(estimates.save(menuId, ingredients));
        } catch (IllegalArgumentException invalid) {
            throw invalid();
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    record Request(boolean confirmed, List<Input> ingredients) {}
    record Input(String role, String product, BigDecimal grams, String foodCode, int pageNo) {}
}
