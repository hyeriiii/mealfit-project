package kr.ac.cnu.campusmeal.nutrition;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestController
@RequestMapping("/api/tools/campusmeal/nutrition")
class NutritionController {
    private final FoodNutritionClient client;

    NutritionController(FoodNutritionClient client) {
        this.client = client;
    }

    @GetMapping("/search")
    ResponseEntity<?> search(@RequestParam(name = "name", defaultValue = "") String rawName,
                             @RequestParam(defaultValue = "1") int pageNo,
                             @RequestParam(defaultValue = "20") int numOfRows) {
        String name = rawName.strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 100
                || name.codePoints().anyMatch(Character::isISOControl)
                || pageNo < 1 || numOfRows < 1 || numOfRows > 100) {
            return invalidSearch();
        }
        return ResponseEntity.ok(client.search(name, pageNo, numOfRows));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> invalidSearch() {
        return ResponseEntity.badRequest().body(new ErrorResponse(
                "INVALID_SEARCH", "음식명은 1~100자, 페이지는 1 이상, 페이지 크기는 1~100이어야 합니다."));
    }

    @ExceptionHandler(FoodApiException.class)
    ResponseEntity<ErrorResponse> upstreamFailure(FoodApiException exception) {
        if (exception.keyMissing()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ErrorResponse("FOOD_API_NOT_CONFIGURED", "영양성분 검색을 사용할 수 없습니다."));
        }
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(new ErrorResponse("FOOD_API_UNAVAILABLE", "식약처에서 영양성분을 가져오지 못했습니다.",
                        exception.reason().name(), exception.diagnostic()));
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    record ErrorResponse(String code, String message, String reason, FoodApiException.Diagnostic upstream) {
        ErrorResponse(String code, String message) {
            this(code, message, null, null);
        }
    }
}
