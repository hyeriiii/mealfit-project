package kr.ac.cnu.campusmeal.nutrition;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NutritionEstimateController {
    private final NutritionEstimates estimates;

    private final CampusMealCatalog catalog;

    NutritionEstimateController(NutritionEstimates estimates, CampusMealCatalog catalog) {
        this.catalog = catalog;
        this.estimates = estimates;
    }

    @GetMapping("/api/tools/campusmeal/menus/{menuId}/estimate")
    ResponseEntity<NutritionEstimates.Estimate> get(@PathVariable String menuId) {
        catalog.requireVisible(menuId);
        var estimate = estimates.find(menuId);
        return estimate == null ? ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(estimate);
    }
}
