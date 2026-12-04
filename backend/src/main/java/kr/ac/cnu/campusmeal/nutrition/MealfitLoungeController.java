package kr.ac.cnu.campusmeal.nutrition;

import java.sql.SQLException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/mealfit/lounge/posts")
class MealfitLoungeController {
    record Created(long id) {}
    record Body(String body) {}
    record Like(boolean liked) {}
    record Report(String reason) {}

    private final MealfitLounge lounge;
    private final MealfitChat accounts;

    MealfitLoungeController(MealfitLounge lounge, MealfitChat accounts) {
        this.lounge = lounge;
        this.accounts = accounts;
    }

    @GetMapping
    ResponseEntity<MealfitLounge.Feed> feed(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false) String category, @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "15") int limit) throws SQLException {
        return response(lounge.feed(viewer(auth), category, before, limit));
    }

    @GetMapping("/{id}")
    ResponseEntity<MealfitLounge.Detail> detail(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) throws SQLException {
        return response(lounge.detail(viewer(auth), id));
    }

    @PostMapping
    ResponseEntity<Created> create(@RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody MealfitLounge.Draft draft) throws SQLException {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(new Created(lounge.create(accounts.account(auth).id(), draft)));
    }

    @PutMapping("/{id}")
    ResponseEntity<Void> edit(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id, @RequestBody MealfitLounge.Draft draft) throws SQLException {
        lounge.edit(accounts.account(auth).id(), id, draft);
        return done();
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id) throws SQLException {
        lounge.delete(accounts.account(auth).id(), id);
        return done();
    }

    @PostMapping("/{id}/comments")
    ResponseEntity<Void> comment(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id, @RequestBody Body input) throws SQLException {
        lounge.comment(accounts.account(auth).id(), id, input.body());
        return done();
    }

    @PutMapping("/{id}/like")
    ResponseEntity<Void> like(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id, @RequestBody Like input) throws SQLException {
        lounge.like(accounts.account(auth).id(), id, input.liked());
        return done();
    }

    @PostMapping("/{id}/report")
    ResponseEntity<Void> report(@RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable long id, @RequestBody Report input) throws SQLException {
        lounge.report(accounts.account(auth).id(), id, input.reason());
        return done();
    }

    private long viewer(String auth) throws SQLException {
        if (auth != null) {
            try { return accounts.account(auth).id(); }
            catch (ResponseStatusException error) {
                if (error.getStatusCode() != HttpStatus.UNAUTHORIZED) throw error;
            }
        }
        return 0;
    }

    private static <T> ResponseEntity<T> response(T payload) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(payload);
    }

    private static ResponseEntity<Void> done() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
