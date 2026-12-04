package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/tools/campusmeal/community")
class MealCommunityController {
    private static final String ID = "X-Mealfit-Visitor";
    private final MealCommunity community;
    private final CampusMealCatalog catalog;

    MealCommunityController(MealCommunity community, CampusMealCatalog catalog) {
        this.community = community;
        this.catalog = catalog;
    }

    @GetMapping("/stats")
    Map<String, MealCommunity.Stats> stats() {
        return catalog.meals().keySet().stream().collect(Collectors.toMap(id -> id, community::stats));
    }

    @GetMapping("/profile")
    ResponseEntity<MealCommunity.Profile> profile(@RequestHeader(ID) String secret) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(community.profile(MealCommunity.identity(secret)));
    }

    @GetMapping("/my-reviews")
    ResponseEntity<Map<String, MealCommunity.Review>> myReviews(@RequestHeader(ID) String secret) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(community.reviews(MealCommunity.identity(secret)));
    }

    record Hearts(Set<String> menuIds) {}
    @PutMapping("/hearts")
    MealCommunity.Profile hearts(@RequestHeader(ID) String secret, @RequestBody Hearts request) throws IOException {
        String id = MealCommunity.identity(secret);
        if (request.menuIds() == null || !catalog.meals().keySet().containsAll(request.menuIds())) throw invalid();
        community.hearts(id, request.menuIds());
        return community.profile(id);
    }

    @GetMapping("/menus/{menu}")
    ResponseEntity<MealCommunity.Detail> detail(@RequestHeader(ID) String secret, @PathVariable String menu) {
        checkMenu(menu);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(community.detail(MealCommunity.identity(secret), menu));
    }

    @PutMapping("/menus/{menu}/review")
    MealCommunity.Detail review(@RequestHeader(ID) String secret, @PathVariable String menu,
                                @RequestBody MealCommunity.Review review) throws IOException {
        checkMenu(menu);
        String id = MealCommunity.identity(secret);
        String comment = review.comment() == null ? "" : review.comment().strip();
        if (review.rating() < 1 || review.rating() > 5 || comment.length() > 140 ||
                comment.codePoints().anyMatch(Character::isISOControl)) throw invalid();
        community.review(id, menu, new MealCommunity.Review(review.rating(), comment));
        return community.detail(id, menu);
    }

    @DeleteMapping("/menus/{menu}/review")
    MealCommunity.Detail delete(@RequestHeader(ID) String secret, @PathVariable String menu) throws IOException {
        checkMenu(menu);
        String id = MealCommunity.identity(secret);
        community.review(id, menu, null);
        return community.detail(id, menu);
    }

    record Badge(String badge) {}
    @PutMapping("/badge")
    MealCommunity.Profile badge(@RequestHeader(ID) String secret, @RequestBody Badge request) throws IOException {
        String id = MealCommunity.identity(secret);
        community.badge(id, request.badge());
        return community.profile(id);
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private void checkMenu(String menu) {
        if (!catalog.meals().containsKey(menu)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
