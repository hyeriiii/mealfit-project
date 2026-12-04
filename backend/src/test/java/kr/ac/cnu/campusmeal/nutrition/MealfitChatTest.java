package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MealfitChatTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void twoAccountsExchangeMessagesAndRetainThemAfterRestart() throws Exception {
        String file = directory.resolve("community.json").toString();
        MockMvc first = mvc(file);
        first.perform(get("/api/mealfit/chat/messages")).andExpect(status().isUnauthorized());
        String firstToken = register(first, "phone_a", "서연");
        String secondToken = register(first, "phone_b", "지민");
        first.perform(post("/api/mealfit/accounts").contentType("application/json")
                .content(json.writeValueAsString(new MealfitChat.Credentials("PHONE_A", "test-password", "다른 이름"))))
                .andExpect(status().isConflict());
        String hello = json.writeValueAsString(new MealfitChatController.ChatInput("안녕하세요", "a".repeat(32)));
        for (int attempt = 0; attempt < 2; attempt++) {
            first.perform(post("/api/mealfit/chat/messages").header("Authorization", firstToken)
                    .contentType("application/json").content(hello)).andExpect(status().isCreated());
        }
        first.perform(get("/api/mealfit/chat/messages").header("Authorization", secondToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].text").value("안녕하세요"))
                .andExpect(jsonPath("$[0].displayName").value("서연")).andExpect(jsonPath("$.length()").value(1));
        first.perform(post("/api/mealfit/chat/messages").header("Authorization", secondToken)
                .contentType("application/json").content(json.writeValueAsString(
                        new MealfitChatController.ChatInput("반가워요", "b".repeat(32))))).andExpect(status().isCreated());

        MockMvc restarted = mvc(file);
        restarted.perform(get("/api/mealfit/chat/messages").header("Authorization", firstToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$[1].text").value("반가워요"))
                .andExpect(jsonPath("$[1].displayName").value("지민"));
        restarted.perform(post("/api/mealfit/sessions").contentType("application/json")
                .content(json.writeValueAsString(new MealfitChat.Credentials("phone_a", "wrong-password", null))))
                .andExpect(status().isUnauthorized());
        restarted.perform(post("/api/mealfit/sessions").contentType("application/json")
                .content(json.writeValueAsString(new MealfitChat.Credentials("phone_a", "test-password", null))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.account.displayName").value("서연"));
        restarted.perform(delete("/api/mealfit/sessions/current").header("Authorization", firstToken))
                .andExpect(status().isNoContent());
        restarted.perform(get("/api/mealfit/chat/messages").header("Authorization", firstToken))
                .andExpect(status().isUnauthorized());

        try (var db = SqliteDocuments.connect(SqliteDocuments.databaseUrl(Path.of(file)));
                var rows = db.createStatement().executeQuery("SELECT password_salt, password_hash FROM accounts ORDER BY id")) {
            assertTrue(rows.next());
            byte[] firstHash = rows.getBytes("password_hash");
            assertEquals(16, rows.getBytes("password_salt").length);
            assertEquals(32, firstHash.length);
            assertTrue(rows.next());
            assertFalse(java.util.Arrays.equals(firstHash, rows.getBytes("password_hash")));
        }
    }

    private MockMvc mvc(String file) throws Exception {
        return MockMvcBuilders.standaloneSetup(new MealfitChatController(new MealfitChat(file))).build();
    }

    private String register(MockMvc mvc, String username, String name) throws Exception {
        var response = mvc.perform(post("/api/mealfit/accounts").contentType("application/json")
                .content(json.writeValueAsString(new MealfitChat.Credentials(username, "test-password", name))))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).get("token").asText();
    }
}
