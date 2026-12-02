package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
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
class CheeseReferenceController {
    private static final String MENU_ID = "korean-7";
    private static final Set<String> OFFICIAL_HOSTS = Set.of("www.data.go.kr", "data.go.kr",
            "various.foodsafetykorea.go.kr", "www.foodsafetykorea.go.kr", "koreanfood.rda.go.kr", "www.rda.go.kr");
    private final NutritionReviews reviews;
    private final CampusMealCatalog catalog;

    CheeseReferenceController(NutritionReviews reviews, CampusMealCatalog catalog) {
        this.reviews = reviews;
        this.catalog = catalog;
    }

    @PostMapping("/api/tools/campusmeal/admin/nutrition/korean-7/official-cheese")
    ResponseEntity<List<NutritionFoodGroups.Reviewed>> register(@RequestBody Import request) throws IOException {
        catalog.requireVisible(MENU_ID);
        if (!request.verified() || request.rows() == null || request.rows().isEmpty() || request.rows().size() > 50) {
            throw invalid();
        }
        var imported = new ArrayList<NutritionCandidate>();
        for (Row row : request.rows()) {
            if (row == null) throw invalid();
            String name = required(row.foodName(), 300);
            String basis = required(row.servingSize(), 30);
            if (!NutritionFoodGroups.cheeseIngredient(name) || !basis.matches("(?i)\\d+(?:\\.\\d+)?\\s*g")
                    || new BigDecimal(basis.replaceAll("[^0-9.]", "")).signum() <= 0) throw invalid();
            BigDecimal[] values = { row.energyKcal(), row.proteinG(), row.fatG(), row.carbohydrateG(), row.sodiumMg() };
            int known = 0;
            for (BigDecimal value : values) {
                if (value == null) continue;
                if (value.signum() < 0 || value.compareTo(BigDecimal.valueOf(1000000)) > 0) throw invalid();
                known++;
            }
            if (known == 0) throw invalid();
            String sourceUrl = officialUrl(row.sourceUrl());
            String manufacturer = row.manufacturer() == null || row.manufacturer().isBlank()
                    ? null : required(row.manufacturer(), 300);
            imported.add(new NutritionCandidate(required(row.foodCode(), 100), name, false, "PENDING_REVIEW", basis,
                    row.energyKcal(), row.proteinG(), row.fatG(), row.carbohydrateG(), null, row.sodiumMg(),
                    required(row.source(), 300)).withProvenance(manufacturer, sourceUrl));
        }
        var meal = catalog.meals().get(MENU_ID);
        var candidates = reviews.importCandidates(MENU_ID, imported).stream()
                .map(candidate -> NutritionFoodGroups.review(meal, candidate))
                .filter(candidate -> !candidate.unsuitable() || candidate.candidate().reviewStatus().equals("APPROVED"))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(candidates);
    }

    private static String officialUrl(String value) {
        String text = required(value, 1000);
        URI uri;
        try { uri = URI.create(text); } catch (IllegalArgumentException exception) { throw invalid(); }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || !OFFICIAL_HOSTS.contains(uri.getHost().toLowerCase(java.util.Locale.ROOT))
                || uri.getUserInfo() != null || uri.getPort() != -1
                || (uri.getRawQuery() != null && !uri.getRawQuery().matches("(?:food_cd=[a-zA-Z0-9_-]+|dType=STD)"))) throw invalid();
        return uri.toString();
    }

    private static String required(String value, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) throw invalid();
        return value.strip();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    record Import(boolean verified, List<Row> rows) {}
    record Row(String foodCode, String foodName, String manufacturer, String servingSize,
               BigDecimal energyKcal, BigDecimal carbohydrateG, BigDecimal proteinG, BigDecimal fatG, BigDecimal sodiumMg,
               String source, String sourceUrl) {}
}
