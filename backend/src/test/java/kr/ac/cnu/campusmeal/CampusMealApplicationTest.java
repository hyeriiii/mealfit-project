package kr.ac.cnu.campusmeal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@AutoConfigureMockMvc
class CampusMealApplicationTest {
    @TempDir static Path directory;
    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        properties.add("campusmeal.review-file", () -> directory.resolve("nutrition-reviews.json").toString());
        properties.add("campusmeal.community-file", () -> directory.resolve("community.json").toString());
    }

    @Test
    void loadsApplicationWithRequestedRuntime() {
        assertEquals(17, Runtime.version().feature());
        assertEquals("3.3.10", SpringBootVersion.getVersion());
    }

    @Test
    void hidesPublicNutritionAndEstimatesForExcludedMenus() throws Exception {
        for (String id : new String[] {"ramen-2", "korean-7"}) {
            mvc.perform(get("/api/tools/campusmeal/menus/" + id + "/nutrition")).andExpect(status().isNotFound());
            mvc.perform(get("/api/tools/campusmeal/menus/" + id + "/estimate")).andExpect(status().isNotFound());
        }
    }

    @Test
    void reviewEndpointsAreUnavailableInDefaultProfile() throws Exception {
        mvc.perform(get("/api/tools/campusmeal/admin/nutrition/korean-1")).andExpect(status().isNotFound());
        mvc.perform(get("/api/tools/campusmeal/nutrition/search")).andExpect(status().isNotFound());
    }
}
