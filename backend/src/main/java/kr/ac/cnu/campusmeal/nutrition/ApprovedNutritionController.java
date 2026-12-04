package kr.ac.cnu.campusmeal.nutrition;

import org.springframework.http.CacheControl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class ApprovedNutritionController {
    private final NutritionReviews reviews;

    private final CampusMealCatalog catalog;
    private final MealPortions portions;

    ApprovedNutritionController(NutritionReviews reviews, CampusMealCatalog catalog) {
        this(reviews, catalog, null);
    }

    @Autowired
    ApprovedNutritionController(NutritionReviews reviews, CampusMealCatalog catalog, MealPortions portions) {
        this.catalog = catalog;
        this.reviews = reviews;
        this.portions = portions;
    }

    @GetMapping("/api/tools/campusmeal/menus/{menuId}/nutrition")
    ResponseEntity<NutritionCandidate> approved(@PathVariable String menuId) {
        catalog.requireVisible(menuId);
        return reviews.approved(menuId)
                .map(NutritionCandidate::publicView)
                .map(candidate -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(candidate))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }

    record NutritionView(NutritionCandidate original, MealPortions.Portion portion) {}

    @GetMapping("/api/tools/campusmeal/menus/{menuId}/portion")
    ResponseEntity<NutritionView> portion(@PathVariable String menuId) {
        if (!catalog.meals().containsKey(menuId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var original = reviews.approved(menuId).map(NutritionCandidate::publicView).orElse(null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new NutritionView(original, portions.forMenu(menuId, original)));
    }
}
