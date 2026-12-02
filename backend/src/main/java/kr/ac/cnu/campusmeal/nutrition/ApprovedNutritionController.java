package kr.ac.cnu.campusmeal.nutrition;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ApprovedNutritionController {
    private final NutritionReviews reviews;

    private final CampusMealCatalog catalog;

    ApprovedNutritionController(NutritionReviews reviews, CampusMealCatalog catalog) {
        this.catalog = catalog;
        this.reviews = reviews;
    }

    @GetMapping("/api/tools/campusmeal/menus/{menuId}/nutrition")
    ResponseEntity<NutritionCandidate> approved(@PathVariable String menuId) {
        catalog.requireVisible(menuId);
        return reviews.approved(menuId)
                .map(NutritionCandidate::publicView)
                .map(candidate -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(candidate))
                .orElseGet(() -> ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build());
    }
}
