package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class CampusMealCatalog {
    record Meal(String name, int price, boolean extra, Set<String> ingredients, Set<String> allergens, Set<String> tastes) {
        Meal {
            ingredients = ingredients == null ? Set.of() : Set.copyOf(ingredients);
            allergens = allergens == null ? Set.of() : Set.copyOf(allergens);
            tastes = tastes == null ? Set.of() : Set.copyOf(tastes);
        }

        Meal(String name, int price, boolean extra) {
            this(name, price, extra, null, null, null);
        }
    }

    private final Map<String, Meal> meals;

    private static final String DEFAULT_HIDDEN = "ramen-2,korean-7";
    private final Set<String> hiddenIds;

    CampusMealCatalog(ObjectMapper json) throws IOException {
        this(json, DEFAULT_HIDDEN);
    }

    @Autowired
    CampusMealCatalog(ObjectMapper json,
                      @Value("${campusmeal.hidden-menu-ids:" + DEFAULT_HIDDEN + "}") String hiddenIds) throws IOException {
        this.hiddenIds = Arrays.stream(hiddenIds.split(",")).map(String::strip)
                .filter(id -> !id.isEmpty()).collect(Collectors.toUnmodifiableSet());
        try (var input = new ClassPathResource("review-menus.json").getInputStream()) {
            Map<String, Meal> original = json.readValue(input, new TypeReference<Map<String, Meal>>() {});
            meals = original.entrySet().stream().filter(entry -> !this.hiddenIds.contains(entry.getKey()))
                    .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        }
    }

    void requireVisible(String menuId) {
        if (hiddenIds.contains(menuId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    Map<String, Meal> meals() {
        return meals;
    }
}
