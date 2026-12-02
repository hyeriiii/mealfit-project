package kr.ac.cnu.campusmeal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class CampusMealApplicationTest {
    @Autowired MockMvc mvc;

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
