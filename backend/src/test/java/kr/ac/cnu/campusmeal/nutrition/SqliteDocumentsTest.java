package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteDocumentsTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void importsLegacyOnceAndKeepsDocumentsIndependent() throws Exception {
        var legacy = directory.resolve("community.json");
        var original = "{\"visitors\":2}";
        Files.writeString(legacy, original);
        var community = new SqliteDocuments(json, legacy);
        assertEquals(2, community.load(json::readTree).orElseThrow().get("visitors").asInt());

        var nutrition = new SqliteDocuments(json, directory.resolve("nutrition-reviews.json"));
        nutrition.save(Map.of("approved", 39));
        community.save(Map.of("visitors", 3));

        assertEquals(original, Files.readString(legacy));
        var reopened = new SqliteDocuments(json, legacy);
        assertEquals(3, reopened.load(json::readTree).orElseThrow().get("visitors").asInt());
        assertEquals(39, nutrition.load(json::readTree).orElseThrow().get("approved").asInt());
        assertTrue(Files.isRegularFile(directory.resolve("mealfit.sqlite")));
    }

    @Test
    void canRetryAfterInvalidLegacyDataIsCorrected() throws IOException {
        var legacy = directory.resolve("nutrition-reviews.json");
        Files.writeString(legacy, "{");
        var storage = new SqliteDocuments(json, legacy);
        assertThrows(IOException.class, () -> storage.load(json::readTree));
        Files.writeString(legacy, "{\"approved\":39}");
        assertEquals(39, storage.load(json::readTree).orElseThrow().get("approved").asInt());
    }
}
