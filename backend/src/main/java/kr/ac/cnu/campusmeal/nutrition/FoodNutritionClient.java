package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.util.UriComponentsBuilder;

import static kr.ac.cnu.campusmeal.nutrition.FoodApiException.Reason.*;

final class FoodNutritionClient {
    private static final String ENDPOINT =
            "https://apis.data.go.kr/1471000/FoodNtrCpntDbInfo03/getFoodNtrCpntDbInq03";
    private static final String SOURCE = "식품의약품안전처 식품영양성분DB정보 Open API";
    private static final Pattern ENCODED_KEY = Pattern.compile("(?i)%(?:2b|2f|3d)");
    private static final Pattern GATEWAY_CODE = Pattern.compile(
            "<returnReasonCode>\\s*(\\d{2})\\s*</returnReasonCode>");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private final RestClient http;
    private final String apiKey;

    FoodNutritionClient(RestClient http, String apiKey) {
        this.http = http;
        String key = apiKey.strip();
        this.apiKey = ENCODED_KEY.matcher(key).replaceAll(match ->
                Character.toString(Integer.parseInt(match.group().substring(1), 16)));
    }

    NutritionSearchResult search(String name, int pageNo, int numOfRows) {
        if (apiKey.isBlank()) {
            throw new FoodApiException(KEY_MISSING);
        }

        var uri = UriComponentsBuilder.fromUriString(ENDPOINT)
                .queryParam("serviceKey", "{key}")
                .queryParam("FOOD_NM_KR", "{name}")
                .queryParam("pageNo", pageNo)
                .queryParam("numOfRows", numOfRows)
                .queryParam("type", "json")
                .encode()
                .buildAndExpand(Map.of("key", apiKey, "name", name))
                .toUri();

        try {
            return http.get().uri(uri).accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> readResponse(response, name, pageNo, numOfRows));
        } catch (ResourceAccessException exception) {
            throw new FoodApiException(CONNECTION_ERROR);
        } catch (RestClientException exception) {
            throw new FoodApiException(INVALID_RESPONSE);
        }
    }

    private NutritionSearchResult readResponse(ClientHttpResponse response, String name, int pageNo, int numOfRows)
            throws IOException {
        int status = response.getStatusCode().value();
        String type = safeContentType(response.getHeaders().getFirst("Content-Type"));
        byte[] bytes = response.getBody().readNBytes(MAX_RESPONSE_BYTES + 1);
        String raw = new String(bytes, StandardCharsets.UTF_8).strip();
        boolean empty = raw.isEmpty();
        String stage = "http-status";
        try {
            if (bytes.length > MAX_RESPONSE_BYTES) {
                stage = "body-too-large";
                throw new FoodApiException(INVALID_RESPONSE);
            }
            if (raw.startsWith("<")) {
                var gatewayCode = GATEWAY_CODE.matcher(raw);
                if (gatewayCode.find()) {
                    stage = "xml-gateway-error";
                    throw providerFailure(gatewayCode.group(1));
                }
            }
            if (status < 200 || status >= 300) {
                throw switch (status) {
                    case 401, 403 -> new FoodApiException(ACCESS_DENIED);
                    case 429 -> new FoodApiException(RATE_LIMITED);
                    default -> new FoodApiException(HTTP_ERROR);
                };
            }
            stage = "empty-body";
            if (empty) {
                throw new FoodApiException(INVALID_RESPONSE);
            }
            if (!type.equals("application/json") && !type.equals("application/*+json")) {
                stage = raw.startsWith("<") ? "markup-body" : "unexpected-content-type";
                throw new FoodApiException(INVALID_RESPONSE);
            }
            stage = "json-decode";
            JsonNode root = JSON.readTree(bytes);
            stage = jsonStage(root);
            return readResult(root, name, pageNo, numOfRows);
        } catch (IOException exception) {
            throw new FoodApiException(INVALID_RESPONSE)
                    .withDiagnostic(new FoodApiException.Diagnostic(status, type, empty, stage));
        } catch (FoodApiException exception) {
            throw exception.withDiagnostic(new FoodApiException.Diagnostic(status, type, empty, stage));
        }
    }

    private static String safeContentType(String header) {
        if (header == null) {
            return "missing";
        }
        String type = header.split(";", 2)[0].strip().toLowerCase(java.util.Locale.ROOT);
        return switch (type) {
            case "application/json", "application/xml", "text/xml", "text/plain", "text/html",
                    "application/octet-stream" -> type;
            default -> type.startsWith("application/") && type.endsWith("+json") ? "application/*+json" : "other";
        };
    }

    private static String jsonStage(JsonNode root) {
        if (root == null || !root.isObject()) {
            return "json-root";
        }
        JsonNode wrapped = root.path("response");
        if (!wrapped.isObject()) {
            if (root.has("header") && root.has("body")) {
                return root.path("body").path("items").isArray()
                        ? "top-level-header-body-items-array" : "top-level-header-body";
            }
            return "missing-response-wrapper";
        }
        if (!wrapped.path("header").has("resultCode")) {
            return "missing-result-code";
        }
        return switch (wrapped.path("body").path("items").getNodeType()) {
            case ARRAY -> "response-body-items-array";
            case OBJECT -> wrapped.path("body").path("items").has("item")
                    ? "response-body-items-item" : "response-body-items-object";
            default -> "response-body-items-other";
        };
    }

    private NutritionSearchResult readResult(JsonNode root, String name, int pageNo, int numOfRows) {
        if (root == null) {
            throw new FoodApiException(INVALID_RESPONSE);
        }
        JsonNode response = root.path("header").isObject() ? root : root.path("response");
        String code = response.path("header").path("resultCode").asText("").strip();
        if (code.equals("03") || code.equals("NODATA_ERROR")) {
            return new NutritionSearchResult(name, pageNo, numOfRows, 0L, List.of());
        }
        if (!code.equals("00") && !code.equals("0000") && !code.equals("0")) {
            throw code.isEmpty() ? new FoodApiException(INVALID_RESPONSE) : providerFailure(code);
        }

        JsonNode body = response.path("body");
        Long total = count(body.path("totalCount"));
        JsonNode items = body.path("items");
        if (items.isObject() && items.has("item")) {
            items = items.get("item");
        }

        List<NutritionCandidate> candidates = new ArrayList<>();
        if (items.isArray()) {
            for (JsonNode item : items) {
                candidates.add(candidate(item, name));
            }
        } else if (items.isObject() && !items.isEmpty()) {
            candidates.add(candidate(items, name));
        } else if (!body.isObject() || !(items.isMissingNode() || items.isNull()
                || (items.isTextual() && items.asText().isBlank()) || items.isEmpty() && items.isObject())) {
            throw new FoodApiException(INVALID_RESPONSE);
        }

        return new NutritionSearchResult(name, pageNo, numOfRows, total, List.copyOf(candidates));
    }

    private NutritionCandidate candidate(JsonNode item, String query) {
        String code = text(item, "FOOD_CD");
        String name = text(item, "FOOD_NM_KR");
        if (code == null || name == null) {
            throw new FoodApiException(INVALID_RESPONSE);
        }
        return new NutritionCandidate(code, name, normalize(name).equals(normalize(query)),
                "PENDING_REVIEW", text(item, "SERVING_SIZE"), number(item, "AMT_NUM1"),
                number(item, "AMT_NUM3"), number(item, "AMT_NUM4"), number(item, "AMT_NUM6"),
                number(item, "AMT_NUM7"), number(item, "AMT_NUM13"), SOURCE)
                .withProvenance(text(item, "MAKER_NM"), null);
    }

    private static FoodApiException providerFailure(String code) {
        return new FoodApiException(switch (code) {
            case "20", "30", "31", "32" -> ACCESS_DENIED;
            case "22", "23" -> RATE_LIMITED;
            default -> PROVIDER_ERROR;
        });
    }

    private static String normalize(String name) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC);
    }

    private static String text(JsonNode row, String field) {
        String value = row.path(field).asText("").strip();
        return value.isEmpty() ? null : value;
    }

    private static BigDecimal number(JsonNode row, String field) {
        String value = text(row, field);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static Long count(JsonNode node) {
        try {
            long value = Long.parseLong(node.asText("").strip());
            return value < 0 ? null : value;
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
