package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

public record NutritionCandidate(
        String foodCode,
        String foodName,
        boolean exactMatch,
        String reviewStatus,
        String servingSize,
        BigDecimal energyKcal,
        BigDecimal proteinG,
        BigDecimal fatG,
        BigDecimal carbohydrateG,
        BigDecimal sugarsG,
        BigDecimal sodiumMg,
        String source,
        String searchTerm,
        @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean referenceOnly,
        @JsonInclude(JsonInclude.Include.NON_NULL) ApprovalEvidence approvalEvidence,
        @JsonInclude(JsonInclude.Include.NON_NULL) Provenance provenance
) {
    public record ApprovalEvidence(String relationship, String reason) {}
    public record Provenance(String manufacturer, String sourceUrl) {}

    public NutritionCandidate(String foodCode, String foodName, boolean exactMatch, String reviewStatus,
                              String servingSize, BigDecimal energyKcal, BigDecimal proteinG, BigDecimal fatG,
                              BigDecimal carbohydrateG, BigDecimal sugarsG, BigDecimal sodiumMg, String source,
                              String searchTerm) {
        this(foodCode, foodName, exactMatch, reviewStatus, servingSize, energyKcal, proteinG, fatG,
                carbohydrateG, sugarsG, sodiumMg, source, searchTerm, false, null, null);
    }

    public NutritionCandidate(String foodCode, String foodName, boolean exactMatch, String reviewStatus,
                              String servingSize, BigDecimal energyKcal, BigDecimal proteinG, BigDecimal fatG,
                              BigDecimal carbohydrateG, BigDecimal sugarsG, BigDecimal sodiumMg, String source) {
        this(foodCode, foodName, exactMatch, reviewStatus, servingSize, energyKcal, proteinG, fatG,
                carbohydrateG, sugarsG, sodiumMg, source, null);
    }

    NutritionCandidate withSearchTerm(String schoolName, String term) {
        return new NutritionCandidate(foodCode, foodName, NutritionSearchTerms.sameName(schoolName, foodName),
                reviewStatus, servingSize, energyKcal, proteinG, fatG, carbohydrateG, sugarsG, sodiumMg, source, term,
                referenceOnly, approvalEvidence, provenance);
    }

    NutritionCandidate withDecision(NutritionReviews.Status status, boolean referenceOnly, ApprovalEvidence evidence) {
        return new NutritionCandidate(foodCode, foodName, exactMatch, status.name(), servingSize, energyKcal, proteinG,
                fatG, carbohydrateG, sugarsG, sodiumMg, source, searchTerm, referenceOnly, evidence, provenance);
    }

    NutritionCandidate publicView() {
        return approvalEvidence == null ? this : new NutritionCandidate(foodCode, foodName, exactMatch,
                reviewStatus, servingSize, energyKcal, proteinG, fatG, carbohydrateG, sugarsG, sodiumMg, source,
                searchTerm, referenceOnly, null, provenance);
    }

    NutritionCandidate withProvenance(String manufacturer, String sourceUrl) {
        return new NutritionCandidate(foodCode, foodName, exactMatch, reviewStatus, servingSize, energyKcal, proteinG,
                fatG, carbohydrateG, sugarsG, sodiumMg, source, searchTerm, referenceOnly, approvalEvidence,
                new Provenance(manufacturer, sourceUrl));
    }
}
