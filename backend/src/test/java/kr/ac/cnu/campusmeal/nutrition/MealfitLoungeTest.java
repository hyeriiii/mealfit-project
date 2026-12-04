package kr.ac.cnu.campusmeal.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MealfitLoungeTest {
    @TempDir Path directory;
    private static final String BASE = "/api/mealfit/lounge/posts";

    @Test
    void sharesRealAnonymousContentAndGuardsOwnership() throws Exception {
        String file = directory.resolve("community.json").toString();
        var accounts = new MealfitChat(file);
        var a = accounts.register(new MealfitChat.Credentials("writer", "test-password", "Private writer"));
        var b = accounts.register(new MealfitChat.Credentials("reader", "test-password", "Private reader"));
        String owner = "Bearer " + a.token();
        String reader = "Bearer " + b.token();
        var lounge = new MealfitLounge(file);
        var mvc = MockMvcBuilders.standaloneSetup(new MealfitLoungeController(lounge, accounts)).build();
        mvc.perform(get(BASE)).andExpect(status().isOk()).andExpect(jsonPath("$.posts.length()").value(0));
        String draft = "{\"category\":\"review\",\"title\":\"Lunch\",\"body\":\"A real review\"}";
        mvc.perform(post(BASE).contentType("application/json").content(draft)).andExpect(status().isUnauthorized());
        mvc.perform(post(BASE).header("Authorization", owner).contentType("application/json").content(draft))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(1));
        mvc.perform(put(BASE + "/1").header("Authorization", reader).contentType("application/json").content(draft))
                .andExpect(status().isNotFound());
        mvc.perform(delete(BASE + "/1").header("Authorization", reader)).andExpect(status().isNotFound());
        for (int i = 0; i < 2; i++) {
            mvc.perform(put(BASE + "/1/like").header("Authorization", reader).contentType("application/json")
                    .content("{\"liked\":true}")).andExpect(status().isNoContent());
            mvc.perform(post(BASE + "/1/report").header("Authorization", reader).contentType("application/json")
                    .content("{\"reason\":\"Report reason\"}")).andExpect(status().isNoContent());
        }
        mvc.perform(post(BASE + "/1/comments").header("Authorization", reader).contentType("application/json")
                .content("{\"body\":\"Real comment\"}")).andExpect(status().isNoContent());
        mvc.perform(get(BASE + "/1").header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.post.nickname").value("익명 1"))
                .andExpect(jsonPath("$.post.authorId").doesNotExist())
                .andExpect(jsonPath("$.comments[0].body").value("Real comment"))
                .andExpect(jsonPath("$.comments[0].authorId").doesNotExist());

        var reopened = new MealfitLounge(file);
        assertEquals(1, reopened.detail(b.account().id(), 1).post().likes());
        assertTrue(reopened.detail(b.account().id(), 1).post().liked());
        assertEquals("Real comment", reopened.detail(a.account().id(), 1).comments().get(0).body());
        try (var connection = SqliteDocuments.connect(SqliteDocuments.databaseUrl(Path.of(file)));
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM lounge_reports")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
        }

        reopened.edit(a.account().id(), 1, new MealfitLounge.Draft("talk", "Updated", "Updated content"));
        assertTrue(reopened.feed(0, "review", null, 3).posts().isEmpty());
        for (int i = 0; i < 4; i++) reopened.create(a.account().id(), new MealfitLounge.Draft("talk", "New", "New content"));
        var latest = reopened.feed(0, "talk", null, 3);
        assertEquals(3, latest.posts().size());
        assertEquals(5, latest.posts().get(0).id());
        assertEquals("Updated", reopened.feed(0, "talk", latest.nextBefore(), 3).posts().get(1).title());
        reopened.like(b.account().id(), 1, false);
        assertEquals(0, reopened.detail(0, 1).post().likes());
        reopened.delete(a.account().id(), 1);
        assertEquals(4, reopened.feed(0, null, null, 15).posts().size());
    }
}
