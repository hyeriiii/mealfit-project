package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class MealfitLounge {
    record Draft(String category, String title, String body) {}
    record Post(long id, String category, String title, String body, String nickname, long createdAt,
                int likes, int comments, boolean liked, boolean mine) {}
    record Comment(long id, String body, long createdAt, boolean mine, boolean author) {}
    record Detail(Post post, List<Comment> comments) {}
    record Feed(List<Post> posts, Long nextBefore) {}

    private static final Set<String> CATEGORIES = Set.of("review", "info", "talk");
    private static final String POST_COLUMNS = """
            SELECT p.id, p.category, p.title, p.body, p.created_at, p.author_id,
                (SELECT COUNT(*) FROM lounge_likes WHERE post_id = p.id) AS likes,
                (SELECT COUNT(*) FROM lounge_comments WHERE post_id = p.id) AS comments,
                EXISTS(SELECT 1 FROM lounge_likes WHERE post_id = p.id AND account_id = ?) AS liked
            FROM lounge_posts p
            """;
    private final String url;

    MealfitLounge(@Value("${campusmeal.community-file:.campusmeal/community.json}") String file)
            throws IOException, SQLException {
        url = SqliteDocuments.databaseUrl(Path.of(file));
        try (var connection = connect(); var schema = connection.createStatement()) {
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS lounge_posts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        author_id INTEGER NOT NULL REFERENCES accounts(id),
                        category TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, created_at INTEGER NOT NULL
                    )
                    """);
            schema.execute("CREATE INDEX IF NOT EXISTS lounge_posts_category ON lounge_posts(category, id)");
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS lounge_comments (
                        id INTEGER PRIMARY KEY,
                        post_id INTEGER NOT NULL REFERENCES lounge_posts(id) ON DELETE CASCADE,
                        author_id INTEGER NOT NULL REFERENCES accounts(id), body TEXT NOT NULL, created_at INTEGER NOT NULL
                    )
                    """);
            schema.execute("CREATE INDEX IF NOT EXISTS lounge_comments_post ON lounge_comments(post_id, id)");
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS lounge_likes (
                        post_id INTEGER NOT NULL REFERENCES lounge_posts(id) ON DELETE CASCADE,
                        account_id INTEGER NOT NULL REFERENCES accounts(id),
                        PRIMARY KEY (post_id, account_id)
                    ) WITHOUT ROWID
                    """);
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS lounge_reports (
                        post_id INTEGER NOT NULL REFERENCES lounge_posts(id) ON DELETE CASCADE,
                        account_id INTEGER NOT NULL REFERENCES accounts(id), reason TEXT NOT NULL, created_at INTEGER NOT NULL,
                        PRIMARY KEY (post_id, account_id)
                    ) WITHOUT ROWID
                    """);
        }
    }

    Feed feed(long viewer, String category, Long before, int limit) throws SQLException {
        if (category != null) category(category);
        if (limit < 1 || limit > 30 || before != null && before < 1) throw invalid();
        var posts = new ArrayList<Post>();
        String where = (category == null ? "" : " AND p.category = ?") + (before == null ? "" : " AND p.id < ?");
        try (var connection = connect(); var query = connection.prepareStatement(
                POST_COLUMNS + " WHERE 1 = 1" + where + " ORDER BY p.id DESC LIMIT ?")) {
            query.setLong(1, viewer);
            int parameter = 2;
            if (category != null) query.setString(parameter++, category);
            if (before != null) query.setLong(parameter++, before);
            query.setInt(parameter, limit + 1);
            try (var rows = query.executeQuery()) {
                while (rows.next()) posts.add(post(rows, viewer, true));
            }
        }
        boolean more = posts.size() > limit;
        if (more) posts.remove(posts.size() - 1);
        return new Feed(posts, more ? posts.get(posts.size() - 1).id() : null);
    }

    Detail detail(long viewer, long id) throws SQLException {
        try (var connection = connect()) {
            connection.setAutoCommit(false);
            Post post;
            long author;
            try (var query = connection.prepareStatement(POST_COLUMNS + " WHERE p.id = ?")) {
                query.setLong(1, viewer);
                query.setLong(2, id);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw missing();
                    post = post(rows, viewer, false);
                    author = rows.getLong("author_id");
                }
            }
            var comments = new ArrayList<Comment>();
            try (var query = connection.prepareStatement("""
                    SELECT id, body, created_at, author_id FROM lounge_comments WHERE post_id = ? ORDER BY id
                    """)) {
                query.setLong(1, id);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        long commenter = rows.getLong("author_id");
                        comments.add(new Comment(rows.getLong("id"), rows.getString("body"),
                                rows.getLong("created_at"), commenter == viewer, commenter == author));
                    }
                }
            }
            connection.commit();
            return new Detail(post, comments);
        }
    }

    long create(long author, Draft draft) throws SQLException {
        Draft validated = validate(draft);
        try (var connection = connect(); var insert = connection.prepareStatement("""
                INSERT INTO lounge_posts (category, title, body, author_id, created_at) VALUES (?, ?, ?, ?, ?) RETURNING id
                """)) {
            bindDraft(insert, validated);
            insert.setLong(4, author);
            insert.setLong(5, System.currentTimeMillis());
            try (var rows = insert.executeQuery()) {
                if (!rows.next()) throw new SQLException("Post insert returned no id");
                return rows.getLong(1);
            }
        }
    }

    void edit(long author, long id, Draft draft) throws SQLException {
        Draft validated = validate(draft);
        try (var connection = connect(); var update = connection.prepareStatement("""
                UPDATE lounge_posts SET category = ?, title = ?, body = ? WHERE id = ? AND author_id = ?
                """)) {
            bindDraft(update, validated);
            update.setLong(4, id);
            update.setLong(5, author);
            if (update.executeUpdate() == 0) throw missing();
        }
    }

    void delete(long author, long id) throws SQLException {
        try (var connection = connect(); var delete = connection.prepareStatement(
                "DELETE FROM lounge_posts WHERE id = ? AND author_id = ?")) {
            delete.setLong(1, id);
            delete.setLong(2, author);
            if (delete.executeUpdate() == 0) throw missing();
        }
    }

    void comment(long author, long id, String value) throws SQLException {
        String body = text(value, 500);
        try (var connection = connect(); var insert = connection.prepareStatement("""
                INSERT INTO lounge_comments (post_id, author_id, body, created_at)
                SELECT id, ?, ?, ? FROM lounge_posts WHERE id = ?
                """)) {
            insert.setLong(1, author);
            insert.setString(2, body);
            insert.setLong(3, System.currentTimeMillis());
            insert.setLong(4, id);
            if (insert.executeUpdate() == 0) throw missing();
        }
    }

    void like(long viewer, long id, boolean liked) throws SQLException {
        String sql = liked ? """
                INSERT INTO lounge_likes (post_id, account_id)
                SELECT id, ? FROM lounge_posts WHERE id = ? ON CONFLICT(post_id, account_id) DO NOTHING
                """ : "DELETE FROM lounge_likes WHERE account_id = ? AND post_id = ?";
        try (var connection = connect(); var update = connection.prepareStatement(sql)) {
            update.setLong(1, viewer);
            update.setLong(2, id);
            if (update.executeUpdate() == 0) requirePost(connection, id);
        }
    }

    void report(long viewer, long id, String reason) throws SQLException {
        reason = text(reason, 300);
        try (var connection = connect(); var insert = connection.prepareStatement("""
                INSERT INTO lounge_reports (post_id, account_id, reason, created_at)
                SELECT id, ?, ?, ? FROM lounge_posts WHERE id = ? ON CONFLICT(post_id, account_id) DO NOTHING
                """)) {
            insert.setLong(1, viewer);
            insert.setString(2, reason);
            insert.setLong(3, System.currentTimeMillis());
            insert.setLong(4, id);
            if (insert.executeUpdate() == 0) requirePost(connection, id);
        }
    }

    private Connection connect() throws SQLException { return SqliteDocuments.connect(url); }

    private static void requirePost(Connection connection, long id) throws SQLException {
        try (var query = connection.prepareStatement("SELECT 1 FROM lounge_posts WHERE id = ?")) {
            query.setLong(1, id);
            try (var rows = query.executeQuery()) { if (!rows.next()) throw missing(); }
        }
    }

    private static Post post(ResultSet rows, long viewer, boolean preview) throws SQLException {
        long id = rows.getLong("id");
        String body = rows.getString("body");
        if (preview && body.codePointCount(0, body.length()) > 120) {
            body = body.substring(0, body.offsetByCodePoints(0, 120)) + "…";
        }
        return new Post(id, rows.getString("category"), rows.getString("title"), body, "익명 " + id,
                rows.getLong("created_at"), rows.getInt("likes"), rows.getInt("comments"),
                rows.getBoolean("liked"), rows.getLong("author_id") == viewer);
    }

    private static Draft validate(Draft draft) {
        if (draft == null) throw invalid();
        return new Draft(category(draft.category()), text(draft.title(), 80), text(draft.body(), 3000));
    }

    private static void bindDraft(java.sql.PreparedStatement statement, Draft draft) throws SQLException {
        statement.setString(1, draft.category());
        statement.setString(2, draft.title());
        statement.setString(3, draft.body());
    }

    private static String category(String value) {
        if (value == null || !CATEGORIES.contains(value)) throw invalid();
        return value;
    }

    private static String text(String value, int limit) {
        if (value == null || value.length() > limit) throw invalid();
        String trimmed = value.strip();
        if (trimmed.isEmpty() || trimmed.codePoints().anyMatch(c -> Character.isISOControl(c)
                && c != '\n' && c != '\r' && c != '\t')) throw invalid();
        return trimmed;
    }

    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
}
