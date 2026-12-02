package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

final class NutritionFoodGroups {
    enum Group { SAUCE, TOPPING, DAIRY_CHEESE, RICE, PREPARED_DISH, SIDE_DISH }
    record Reviewed(@JsonUnwrapped NutritionCandidate candidate, boolean unsuitable, String suitabilityReason,
                    String compositionWarning, boolean confirmationRequired, boolean evidenceRequired) {}

    private NutritionFoodGroups() {}

    static Group group(CampusMealCatalog.Meal meal) {
        String name = meal.name();
        if (name.equals("마라맛") || name.endsWith("소스")) return Group.SAUCE;
        if (name.equals("공기밥")) return Group.RICE;
        if (name.equals("치즈 추가")) return Group.DAIRY_CHEESE;
        if (name.endsWith(" 토핑")) return Group.TOPPING;
        return !meal.extra() || name.equals("1/2우동") ? Group.PREPARED_DISH : Group.SIDE_DISH;
    }

    static List<String> searchTerms(CampusMealCatalog.Meal meal) {
        return switch (meal.name()) {
            case "마라맛" -> List.of("마라장", "마라소스", "마라양념", "마라탕소스");
            case "공기밥" -> List.of("쌀밥", "백미밥", "쌀 밥");
            case "치즈 추가" -> List.of("모짜렐라치즈", "모차렐라", "슈레드 모짜렐라", "모짜렐라치즈(슈레드)");
            case "치즈 토핑" -> List.of("자연치즈", "가공치즈");
            case "1/2우동" -> List.of("일식 우동", "가쓰오 우동", "우동");
            case "떡만두라면" -> List.of("떡 만두 라면", "라면 떡만두", "떡만두라면");
            case "매운온국밥" -> List.of("매운국밥", "얼큰국밥", "얼큰 국밥");
            default -> NutritionSearchTerms.forMenu(meal.name());
        };
    }

    static Reviewed review(CampusMealCatalog.Meal meal, NutritionCandidate candidate) {
        String name = compact(candidate.foodName());
        boolean unsuitable = switch (meal.name()) {
            case "마라맛" -> !name.contains("마라") || !contains(name, "마라장", "소스", "양념", "페이스트")
                    || contains(name, "팝콘", "과자", "스낵", "칩", "크래커", "쿠키", "라면", "덮밥", "밀키트", "전골");
            case "공기밥" -> !contains(name, "쌀밥", "백미밥", "흰밥", "공기밥")
                    || contains(name, "볶음", "김밥", "주먹밥", "덮밥", "카레", "잡곡", "현미", "보리");
            case "치즈 추가" -> !cheeseIngredient(name);
            case "치즈 토핑" -> !name.contains("치즈")
                    || contains(name, "밥", "빵", "피자", "라면", "과자", "크래커", "소스", "스낵", "케이크", "쿠키", "분말");
            case "1/2우동" -> !name.contains("우동")
                    || contains(name, "볶음", "김치", "비빔", "쫄우동", "카레", "우동면", "우동소스", "스프", "냉우동");
            case "떡만두라면" -> !(name.contains("떡") && name.contains("만두") && name.contains("라면"))
                    || contains(name, "세트", "소스", "스프", "분말");
            case "매운온국밥" -> !name.contains("국밥") || !contains(name, "매운", "얼큰")
                    || contains(name, "소고기", "쇠고기", "우육", "돼지", "돈육", "닭", "순대", "내장",
                    "사골", "곰탕", "설렁탕", "소스", "분말", "스프");
            default -> switch (group(meal)) {
                case PREPARED_DISH -> !candidate.exactMatch() && (contains(name, "팝콘", "크래커", "쿠키", "과자")
                        || name.matches(".*(소스|양념|스프|분말)$"));
                case TOPPING -> !candidate.exactMatch() && contains(name, "덮밥", "김밥", "볶음밥", "라면", "피자", "샌드위치");
                case SAUCE -> !contains(name, "소스", "양념", "페이스트") || contains(name, "팝콘", "크래커", "과자");
                default -> false;
            };
        };
        String warning = compositionWarning(meal);
        boolean evidenceRequired = unsuitable || warning != null;
        return new Reviewed(candidate, unsuitable,
                unsuitable ? "메뉴 종류나 핵심 구성이 달라 실제 학교 음식과의 관련성을 확인해야 해요." : null,
                warning, evidenceRequired || !candidate.exactMatch() || candidate.servingSize() == null
                        || !candidate.servingSize().strip().matches("(?i)\\d+(?:[.,]\\d+)?\\s*(g|ml)"), evidenceRequired);
    }

    private static String compositionWarning(CampusMealCatalog.Meal meal) {
        return meal.name().equals("매운온국밥")
                ? "학교 국물과 주요 재료 구성을 확인해야 하는 후보예요." : null;
    }

    static boolean cheeseIngredient(String foodName) {
        String name = compact(foodName);
        boolean mozzarella = contains(name, "모짜렐라", "모차렐라", "모짜렐러", "모차렐러");
        boolean shredded = contains(name, "슈레드", "슈레디드") && name.contains("치즈");
        return (mozzarella || shredded)
                && !contains(name, "피자", "돈가스", "돈가츠", "돈까스", "커틀릿", "핫도그", "라면", "덮밥", "치밥", "쌀밥",
                    "샌드위치", "버거", "김밥", "볶음", "케이크", "치즈볼", "소스", "과자", "크래커")
                && (mozzarella || !contains(name, "체다", "고다", "파마산"));
    }

    private static boolean contains(String name, String... fragments) {
        return java.util.Arrays.stream(fragments).anyMatch(name::contains);
    }

    private static String compact(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
