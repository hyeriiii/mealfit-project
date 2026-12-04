package kr.ac.cnu.campusmeal.nutrition;

import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/mealfit")
class MealfitChatController {
    private record Attempts(long resetAt, int count) {}
    record ChatInput(String text, String clientId) {}

    private final MealfitChat chat;
    private final Map<String, Attempts> attempts = new HashMap<>();

    MealfitChatController(MealfitChat chat) {
        this.chat = chat;
    }

    @PostMapping("/accounts")
    ResponseEntity<MealfitChat.Session> register(@RequestBody MealfitChat.Credentials input, HttpServletRequest request)
            throws SQLException {
        limitAttempts(request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(chat.register(input));
    }

    @PostMapping("/sessions")
    ResponseEntity<MealfitChat.Session> login(@RequestBody MealfitChat.Credentials input, HttpServletRequest request)
            throws SQLException {
        limitAttempts(request.getRemoteAddr());
        return privateResponse(chat.login(input));
    }

    @GetMapping("/sessions/current")
    ResponseEntity<MealfitChat.Account> me(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth)
            throws SQLException {
        return privateResponse(chat.account(auth));
    }

    @DeleteMapping("/sessions/current")
    ResponseEntity<Void> logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth)
            throws SQLException {
        chat.logout(auth);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/chat/messages")
    ResponseEntity<List<MealfitChat.Message>> messages(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) throws SQLException {
        chat.account(auth);
        return privateResponse(chat.messages());
    }

    @PostMapping("/chat/messages")
    ResponseEntity<MealfitChat.Message> send(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody ChatInput input) throws SQLException {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(chat.send(chat.account(auth), input.text(), input.clientId()));
    }

    private synchronized void limitAttempts(String address) {
        long now = System.currentTimeMillis();
        attempts.values().removeIf(entry -> entry.resetAt() <= now);
        Attempts current = attempts.get(address);
        if (current == null) {
            if (attempts.size() >= 2000) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            attempts.put(address, new Attempts(now + 60_000, 1));
        } else {
            if (current.count() >= 10) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
            attempts.put(address, new Attempts(current.resetAt(), current.count() + 1));
        }
    }

    private static <T> ResponseEntity<T> privateResponse(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
