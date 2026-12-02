package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class NutritionReviews {
    enum Status { PENDING_REVIEW, APPROVED, REJECTED }
    record Replacement(String replacedAt, NutritionCandidate previous, NutritionCandidate next) {}
    private record Snapshot(Map<String, List<NutritionCandidate>> records,
                            Map<String, List<Replacement>> replacementHistory) {}
    static final class ApprovalConflict extends RuntimeException {}

    private final ObjectMapper json;
    private final Path file;
    private Map<String, List<NutritionCandidate>> records;
    private Map<String, List<Replacement>> replacementHistory = Map.of();

    NutritionReviews(ObjectMapper json, @Value("${campusmeal.review-file:.campusmeal/nutrition-reviews.json}") String file) throws IOException {
        this.json = json;
        this.file = Path.of(file).toAbsolutePath().normalize();
        records = Map.of();
        if (Files.exists(this.file)) {
            byte[] raw = Files.readAllBytes(this.file);
            var stored = json.readTree(raw);
            if (stored.has("replacementHistory")) {
                var snapshot = json.readValue(raw, Snapshot.class);
                records = snapshot.records();
                replacementHistory = snapshot.replacementHistory();
            } else {
                records = json.readValue(raw, new TypeReference<>() {});
            }
        }
    }

    synchronized List<NutritionCandidate> candidates(String menuId) {
        return records.getOrDefault(menuId, List.of());
    }

    synchronized Optional<NutritionCandidate> approved(String menuId) {
        return candidates(menuId).stream().filter(c -> c.reviewStatus().equals(Status.APPROVED.name())).findFirst();
    }

    synchronized List<Replacement> history(String menuId) {
        return replacementHistory.getOrDefault(menuId, List.of());
    }

    synchronized Map<String, NutritionCandidate> approvedByMenu() {
        var result = new LinkedHashMap<String, NutritionCandidate>();
        records.keySet().forEach(id -> approved(id).ifPresent(candidate -> result.put(id, candidate.publicView())));
        return Map.copyOf(result);
    }

    synchronized List<NutritionCandidate> importCandidates(String menuId, List<NutritionCandidate> found) throws IOException {
        var byCode = new LinkedHashMap<String, NutritionCandidate>();
        candidates(menuId).forEach(c -> byCode.put(c.foodCode(), c));
        found.forEach(c -> byCode.putIfAbsent(c.foodCode(), withStatus(c, Status.PENDING_REVIEW)));
        List<NutritionCandidate> updated = List.copyOf(byCode.values());
        if (!updated.equals(candidates(menuId))) save(menuId, updated);
        return updated;
    }

    synchronized void importForUnapproved(String menuId, List<NutritionCandidate> found) throws IOException {
        if (approved(menuId).isEmpty()) importCandidates(menuId, found);
    }

    synchronized Optional<List<NutritionCandidate>> decide(String menuId, String foodCode, Status decision) throws IOException {
        return decide(menuId, foodCode, decision, false, null);
    }

    synchronized Optional<List<NutritionCandidate>> decide(String menuId, String foodCode, Status decision,
            boolean referenceOnly, NutritionCandidate.ApprovalEvidence evidence) throws IOException {
        List<NutritionCandidate> current = candidates(menuId);
        var selected = current.stream().filter(c -> Objects.equals(c.foodCode(), foodCode)).findFirst();
        if (selected.isEmpty() || (decision == Status.PENDING_REVIEW
                && !selected.get().reviewStatus().equals(Status.REJECTED.name()))) return Optional.empty();
        if (decision == Status.APPROVED && approved(menuId).filter(c -> !c.foodCode().equals(foodCode)).isPresent()) {
            throw new ApprovalConflict();
        }
        List<NutritionCandidate> updated = applyDecision(current, foodCode, decision, referenceOnly, evidence);
        if (!updated.equals(current)) save(menuId, updated);
        return Optional.of(updated);
    }

    synchronized Optional<List<NutritionCandidate>> replace(String menuId, String previousFoodCode, String foodCode,
            boolean referenceOnly, NutritionCandidate.ApprovalEvidence evidence) throws IOException {
        NutritionCandidate previous = approved(menuId).orElseThrow(ApprovalConflict::new);
        if (!previous.foodCode().equals(previousFoodCode) || previousFoodCode.equals(foodCode)) {
            throw new ApprovalConflict();
        }
        List<NutritionCandidate> current = candidates(menuId);
        var selected = current.stream().filter(c -> c.foodCode().equals(foodCode)).findFirst();
        if (selected.isEmpty()) return Optional.empty();

        var updated = applyDecision(current, foodCode, Status.APPROVED, referenceOnly, evidence);
        var next = new LinkedHashMap<>(records);
        next.put(menuId, updated);
        var entries = new ArrayList<>(history(menuId));
        entries.add(new Replacement(Instant.now().toString(), previous,
                selected.get().withDecision(Status.APPROVED, referenceOnly, evidence)));
        var nextHistory = new LinkedHashMap<>(replacementHistory);
        nextHistory.put(menuId, List.copyOf(entries));
        writeAtomically(json, file, new Snapshot(next, nextHistory));
        records = next;
        replacementHistory = nextHistory;
        return Optional.of(updated);
    }

    synchronized boolean approveSelected(Map<String, String> selections) throws IOException {
        var next = new LinkedHashMap<>(records);
        for (var selection : selections.entrySet()) {
            List<NutritionCandidate> current = candidates(selection.getKey());
            if (approved(selection.getKey()).filter(c -> !c.foodCode().equals(selection.getValue())).isPresent()) return false;
            if (current.stream().noneMatch(c -> c.foodCode().equals(selection.getValue()))) return false;
            if (approved(selection.getKey()).isEmpty()) {
                next.put(selection.getKey(), applyDecision(current, selection.getValue(), Status.APPROVED, false, null));
            }
        }
        if (!next.equals(records)) {
            saveRecords(next);
            records = next;
        }
        return true;
    }

    private static List<NutritionCandidate> applyDecision(List<NutritionCandidate> current, String foodCode,
            Status decision, boolean referenceOnly, NutritionCandidate.ApprovalEvidence evidence) {
        return current.stream().map(c -> {
            if (c.foodCode().equals(foodCode)) {
                if (decision == Status.APPROVED && c.reviewStatus().equals(Status.APPROVED.name())) return c;
                return c.withDecision(decision, referenceOnly, evidence);
            }
            if (decision == Status.APPROVED && c.reviewStatus().equals(Status.APPROVED.name())) {
                return withStatus(c, Status.PENDING_REVIEW);
            }
            return c;
        }).toList();
    }

    private void save(String menuId, List<NutritionCandidate> updated) throws IOException {
        var next = new LinkedHashMap<>(records);
        next.put(menuId, updated);
        saveRecords(next);
        records = next;
    }

    private void saveRecords(Map<String, List<NutritionCandidate>> next) throws IOException {
        writeAtomically(json, file, replacementHistory.isEmpty() ? next : new Snapshot(next, replacementHistory));
    }

    static void writeAtomically(ObjectMapper json, Path file, Object payload) throws IOException {
        Files.createDirectories(file.getParent());
        Path temporary = Files.createTempFile(file.getParent(), "nutrition-", ".tmp");
        try {
            json.writeValue(temporary.toFile(), payload);
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static NutritionCandidate withStatus(NutritionCandidate c, Status status) {
        return c.withDecision(status, false, null);
    }
}
