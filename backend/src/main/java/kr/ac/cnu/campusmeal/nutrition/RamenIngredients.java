package kr.ac.cnu.campusmeal.nutrition;

enum RamenIngredients {
    RAMEN("라면", "라면"),
    RICE_CAKE("떡", "떡국떡"),
    DUMPLING("만두", "만두");

    final String label;
    final String term;

    RamenIngredients(String label, String term) {
        this.label = label;
        this.term = term;
    }

    boolean includes(NutritionCandidate candidate) {
        String name = candidate.foodName().replaceAll("[^\\p{L}\\p{N}]", "");
        if (name.matches(".*(소스|분말|스프|육수|국물|세트)$")) return false;
        return switch (this) {
            case RAMEN -> name.contains("라면") && !name.matches(".*(떡만두|만두|덮밥|과자|스낵|땅콩).*");
            case RICE_CAKE -> name.contains("떡국떡") && !name.endsWith("떡국")
                    && !name.matches(".*(라면|떡볶이|간편식).*");
            case DUMPLING -> name.contains("만두") && !name.matches(".*(만두국|만둣국|만두전골|라면|덮밥).*");
        };
    }
}
