package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Profile("nutrition-review-local")
@RestController
@RequestMapping("/api/tools/campusmeal/admin/nutrition")
class NutritionReviewController {
    private final NutritionBatchSearch batch;
    private final NutritionReviews reviews;
    private final CampusMealCatalog catalog;

    NutritionReviewController(NutritionBatchSearch batch, NutritionReviews reviews, CampusMealCatalog catalog) {
        this.batch = batch;
        this.reviews = reviews;
        this.catalog = catalog;
    }

    @GetMapping("/batch")
    ResponseEntity<NutritionBatchSearch.Progress> progress() {
        return ResponseEntity.ok(batch.progress());
    }

    @PostMapping("/batch/search")
    ResponseEntity<NutritionBatchSearch.Progress> searchAll() {
        batch.start();
        return ResponseEntity.accepted().body(batch.progress());
    }

    @PostMapping("/batch/search-unapproved")
    ResponseEntity<NutritionBatchSearch.Progress> searchUnapproved() {
        batch.startUnapproved();
        return ResponseEntity.accepted().body(batch.progress());
    }

    @PutMapping("/batch/approvals")
    ResponseEntity<NutritionBatchSearch.Progress> approve(@RequestBody ApprovalBatch request) throws IOException {
        if (request.selections() == null || request.selections().isEmpty()
                || request.selections().size() > catalog.meals().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var selections = new LinkedHashMap<String, String>();
        for (var selection : request.selections()) {
            if (selection == null || selection.menuId() == null || selection.foodCode() == null
                    || selection.foodCode().isBlank() || selections.putIfAbsent(selection.menuId(), selection.foodCode()) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            if (reviewCandidate(selection.menuId(), selection.foodCode()).confirmationRequired()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
            }
            if (reviews.approved(selection.menuId()).filter(c -> !c.foodCode().equals(selection.foodCode())).isPresent()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
        }
        if (!reviews.approveSelected(selections)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok(batch.progress());
    }

    @GetMapping("/{menuId}")
    ResponseEntity<List<NutritionFoodGroups.Reviewed>> list(@PathVariable String menuId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reviewed(menuId, reviews.candidates(menuId)));
    }

    @PostMapping("/{menuId}/search")
    ResponseEntity<SearchPage> search(@PathVariable String menuId,
            @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(required = false) String term) throws IOException {
        String name = menuName(menuId);
        if (pageNo < 1 || (term != null && (term.isBlank() || term.codePointCount(0, term.length()) > 100
                || term.codePoints().anyMatch(Character::isISOControl)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var found = batch.load(menuId, name, term == null && menuId.equals("korean-7")
                ? "모짜렐라치즈" : term == null ? name : term, pageNo);
        var candidates = reviewed(menuId, reviews.candidates(menuId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SearchPage(found.totalCount(), pageNo, 20, found.candidates().size(), found.query(), candidates));
    }

    @PutMapping("/{menuId}/decision")
    ResponseEntity<List<NutritionFoodGroups.Reviewed>> decide(
            @PathVariable String menuId, @RequestBody Decision decision) throws IOException {
        menuName(menuId);
        if (decision.status() == null || decision.foodCode() == null || decision.foodCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        boolean referenceOnly = false;
        NutritionCandidate.ApprovalEvidence evidence = null;
        if (decision.status() == NutritionReviews.Status.APPROVED) {
            var candidate = reviewCandidate(menuId, decision.foodCode());
            requireConfirmation(candidate, decision.confirmed());
            if (candidate.evidenceRequired()) {
                evidence = new NutritionCandidate.ApprovalEvidence(textOfEvidence(decision.relationship()),
                        textOfEvidence(decision.reason()));
                referenceOnly = true;
            }
        }
        return reviews.decide(menuId, decision.foodCode(), decision.status(), referenceOnly, evidence)
                .map(candidates -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reviewed(menuId, candidates)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PutMapping("/{menuId}/replacement")
    ResponseEntity<List<NutritionFoodGroups.Reviewed>> replace(
            @PathVariable String menuId, @RequestBody ReplacementRequest request) throws IOException {
        if (request.previousFoodCode() == null || request.previousFoodCode().isBlank()
                || request.foodCode() == null || request.foodCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var candidate = reviewCandidate(menuId, request.foodCode());
        if (!request.confirmed()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        var evidence = candidate.confirmationRequired()
                ? new NutritionCandidate.ApprovalEvidence(textOfEvidence(request.relationship()), textOfEvidence(request.reason()))
                : null;
        return reviews.replace(menuId, request.previousFoodCode(), request.foodCode(), candidate.evidenceRequired(), evidence)
                .map(candidates -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reviewed(menuId, candidates)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/{menuId}/history")
    ResponseEntity<List<NutritionReviews.Replacement>> history(@PathVariable String menuId) {
        menuName(menuId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reviews.history(menuId));
    }

    @ExceptionHandler(NutritionReviews.ApprovalConflict.class)
    ResponseEntity<Void> approvalConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @PostMapping("/{menuId}/ingredients/{ingredient}/search")
    ResponseEntity<IngredientPage> searchIngredient(@PathVariable String menuId,
            @PathVariable RamenIngredients ingredient, @RequestParam(defaultValue = "1") int pageNo) throws IOException {
        catalog.requireVisible(menuId);
        if (!menuId.equals("ramen-2")) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (pageNo < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var found = batch.ingredientCandidates(ingredient, pageNo);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new IngredientPage(ingredient.label, found.query(), found.pageNo(), found.totalCount(), found.candidates()));
    }

    @ExceptionHandler(FoodApiException.class)
    ResponseEntity<?> upstreamFailure(FoodApiException failure) {
        return ResponseEntity.status(failure.keyMissing() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY)
                .body(Map.of("reason", failure.reason().name()));
    }

    private String menuName(String id) {
        return meal(id).name();
    }

    private CampusMealCatalog.Meal meal(String id) {
        var meal = catalog.meals().get(id);
        if (meal == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return meal;
    }

    private List<NutritionFoodGroups.Reviewed> reviewed(String id, List<NutritionCandidate> candidates) {
        var meal = meal(id);
        return candidates.stream().map(candidate -> NutritionFoodGroups.review(meal, candidate))
                .filter(candidate -> !id.equals("korean-7") || !candidate.unsuitable()
                        || candidate.candidate().reviewStatus().equals("APPROVED")).toList();
    }

    private NutritionFoodGroups.Reviewed reviewCandidate(String id, String foodCode) {
        var meal = meal(id);
        var candidate = reviews.candidates(id).stream().filter(c -> c.foodCode().equals(foodCode)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var review = NutritionFoodGroups.review(meal, candidate);
        if (id.equals("korean-7") && review.unsuitable()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        return review;
    }

    private static String textOfEvidence(String text) {
        if (text == null || text.isBlank() || text.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        }
        return text.strip();
    }

    private static void requireConfirmation(NutritionFoodGroups.Reviewed candidate, boolean confirmed) {
        if (candidate.confirmationRequired() && !confirmed) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    record Decision(String foodCode, NutritionReviews.Status status, boolean confirmed, String relationship, String reason) {}
    record ReplacementRequest(String previousFoodCode, String foodCode, boolean confirmed, String relationship, String reason) {}
    record Selection(String menuId, String foodCode) {}
    record ApprovalBatch(List<Selection> selections) {}
    record SearchPage(Long totalCount, int pageNo, int numOfRows, int returnedCount, String searchTerm,
                      List<NutritionFoodGroups.Reviewed> candidates) {}
    record IngredientPage(String ingredient, String searchTerm, int pageNo, Long totalCount,
                          List<NutritionCandidate> candidates) {}
}
