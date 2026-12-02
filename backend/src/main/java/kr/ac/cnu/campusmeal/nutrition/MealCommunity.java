package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class MealCommunity {
    record Review(int rating, String comment) {}
    record Member(Set<String> hearts, Set<String> everLiked, Set<String> everReviewed,
                  Map<String, Review> reviews, String badge, String nickname) {
        Set<String> earned() {
            var result = new LinkedHashSet<String>();
            if (!everReviewed.isEmpty()) result.add("first");
            if (everReviewed.size() >= 5) result.add("explorer");
            if (everLiked.size() >= 10) result.add("collector");
            return result;
        }
    }
    record PublicReview(String nickname, String badge, int rating, String comment) {}
    record Stats(int hearts, int reviewCount, Double average) {}
    record Detail(Stats stats, List<PublicReview> reviews, Review mine) {}
    record Profile(Set<String> hearts, Set<String> earned, String badge, String nickname) {}

    private final ObjectMapper json;
    private final Path file;
    private Map<String, Member> members;

    MealCommunity(ObjectMapper json, @Value("${campusmeal.community-file:.campusmeal/community.json}") String file)
            throws IOException {
        this.json = json;
        this.file = Path.of(file).toAbsolutePath();
        members = Files.exists(this.file) ? json.readValue(this.file.toFile(), new TypeReference<>() {}) : Map.of();
    }

    static String identity(String secret) {
        if (secret == null || !secret.matches("[a-f0-9]{64}")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Member member(String id) {
        return members.getOrDefault(id, new Member(Set.of(), Set.of(), Set.of(), Map.of(), null,
                "밀핏 " + id.substring(0, 10)));
    }

    synchronized Profile profile(String id) {
        var user = member(id);
        return new Profile(user.hearts(), user.earned(), user.badge(), user.nickname());
    }

    synchronized void hearts(String id, Set<String> hearts) throws IOException {
        var user = member(id);
        var next = new HashSet<>(hearts);
        var history = new HashSet<>(user.everLiked());
        history.addAll(next);
        save(id, new Member(Set.copyOf(next), Set.copyOf(history), user.everReviewed(), user.reviews(),
                user.badge(), user.nickname()));
    }

    synchronized void review(String id, String menu, Review review) throws IOException {
        var user = member(id);
        var next = new HashMap<>(user.reviews());
        var history = new HashSet<>(user.everReviewed());
        if (review == null) next.remove(menu);
        else {
            next.put(menu, review);
            history.add(menu);
        }
        save(id, new Member(user.hearts(), user.everLiked(), Set.copyOf(history), Map.copyOf(next),
                user.badge(), user.nickname()));
    }

    synchronized void badge(String id, String badge) throws IOException {
        var user = member(id);
        if (badge != null && !user.earned().contains(badge)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        save(id, new Member(user.hearts(), user.everLiked(), user.everReviewed(), user.reviews(), badge, user.nickname()));
    }

    synchronized Stats stats(String menu) {
        int hearts = 0, count = 0, total = 0;
        for (var user : members.values()) {
            if (user.hearts().contains(menu)) hearts++;
            var review = user.reviews().get(menu);
            if (review != null) {
                count++;
                total += review.rating();
            }
        }
        return new Stats(hearts, count, count == 0 ? null : (double) total / count);
    }

    synchronized Detail detail(String id, String menu) {
        var publicReviews = members.values().stream().filter(user -> user.reviews().containsKey(menu))
                .sorted(Comparator.comparing(Member::nickname)).map(user -> {
                    var review = user.reviews().get(menu);
                    return new PublicReview(user.nickname(), user.badge(), review.rating(), review.comment());
                }).limit(100).toList();
        return new Detail(stats(menu), publicReviews, member(id).reviews().get(menu));
    }

    private void save(String id, Member user) throws IOException {
        if (user.equals(members.get(id))) return;
        var next = new HashMap<>(members);
        next.put(id, user);
        Files.createDirectories(file.getParent());
        var temporary = Files.createTempFile(file.getParent(), "community-", ".tmp");
        try {
            json.writeValue(temporary.toFile(), next);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            members = next;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
