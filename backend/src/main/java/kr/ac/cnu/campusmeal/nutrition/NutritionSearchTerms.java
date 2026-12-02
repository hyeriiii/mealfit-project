package kr.ac.cnu.campusmeal.nutrition;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

final class NutritionSearchTerms {
    private static final int MAX_TERMS = 5;
    private static final Map<String, List<String>> ALIASES = Map.ofEntries(
            Map.entry("고소한카레덮밥", List.of("카레덮밥", "카레라이스")),
            Map.entry("차돌온면", List.of("차돌국수", "소고기국수")),
            Map.entry("매운차돌온면", List.of("매운 차돌국수", "차돌국수", "소고기국수")),
            Map.entry("치킨가라아게마요", List.of("치킨마요덮밥")),
            Map.entry("닭다리살스테이크", List.of("닭다리살 스테이크", "치킨스테이크")),
            Map.entry("파닭스테이크", List.of("파닭 스테이크", "치킨스테이크")),
            Map.entry("베이컨로제파스타", List.of("베이컨 로제파스타", "로제파스타")),
            Map.entry("컵버터감자칩", List.of("버터 감자칩", "감자칩")),
            Map.entry("묵은지김치찌개", List.of("묵은지 찌개", "김치찌개")),
            Map.entry("우삼겹된장찌개", List.of("소고기된장찌개", "된장찌개")),
            Map.entry("뚝배기닭갈비덮밥", List.of("닭갈비덮밥", "닭갈비 덮밥")),
            Map.entry("매운부타동고기덮밥", List.of("매운 돼지고기덮밥", "돼지고기덮밥")),
            Map.entry("부타동고기덮밥", List.of("부타동", "돼지고기덮밥")),
            Map.entry("새콤비빔생우동", List.of("비빔우동", "비빔 우동")),
            Map.entry("마제소바", List.of("마제 소바")),
            Map.entry("컵가라아게4p", List.of("가라아게", "닭고기가라아게")),
            Map.entry("1/2우동", List.of("우동")),
            Map.entry("온국밥", List.of("온 국밥", "국밥")),
            Map.entry("매운온국밥", List.of("매운 국밥")),
            Map.entry("마라맛", List.of("마라소스"))
    );

    private NutritionSearchTerms() {}

    static List<String> forMenu(String schoolName) {
        var terms = new LinkedHashSet<String>();
        terms.add(normalize(schoolName));
        ALIASES.getOrDefault(schoolName, List.of()).forEach(term -> terms.add(normalize(term)));
        if (schoolName.endsWith("라면") && !schoolName.equals("라면")) {
            terms.add(schoolName.substring(0, schoolName.length() - 2) + " 라면");
        }
        String core = schoolName.replaceFirst("(?i)\\s+(토핑|추가|\\d+개)$", "").strip();
        terms.add(normalize(core));
        return terms.stream().limit(MAX_TERMS).toList();
    }

    static String normalize(String value) {
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFC).replaceAll("\\s+", " ");
    }

    static boolean sameName(String first, String second) {
        return Normalizer.normalize(first.strip(), Normalizer.Form.NFC)
                .equals(Normalizer.normalize(second.strip(), Normalizer.Form.NFC));
    }
}
