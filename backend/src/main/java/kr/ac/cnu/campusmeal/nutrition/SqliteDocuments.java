package kr.ac.cnu.campusmeal.nutrition;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Optional;

/** Stores existing typed aggregates while preserving their legacy import format. */
final class SqliteDocuments {
    @FunctionalInterface
    interface Decoder<T> {
        T decode(byte[] json) throws IOException;
    }

    private final ObjectMapper json;
    private final Path legacy;
    private final String jdbcUrl;
    private final String key;

    SqliteDocuments(ObjectMapper json, Path legacy) throws IOException {
        this.json = json;
        this.legacy = legacy.toAbsolutePath().normalize();
        jdbcUrl = databaseUrl(this.legacy);
        key = this.legacy.getFileName().toString();
        try (var connection = connect(jdbcUrl); var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS app_documents (
                        document_key TEXT PRIMARY KEY,
                        payload BLOB NOT NULL
                    ) WITHOUT ROWID
                    """);
        } catch (SQLException error) {
            throw new IOException("Could not initialize the Mealfit database", error);
        }
    }

    static String databaseUrl(Path legacy) throws IOException {
        var directory = legacy.toAbsolutePath().normalize().getParent();
        Files.createDirectories(directory);
        return "jdbc:sqlite:" + directory.resolve("mealfit.sqlite");
    }

    <T> Optional<T> load(Decoder<T> decoder) throws IOException {
        try (var connection = connect(jdbcUrl)) {
            var current = read(connection);
            if (current != null) return Optional.of(decoder.decode(current));
            if (!Files.isRegularFile(legacy)) return Optional.empty();
            byte[] backup = Files.readAllBytes(legacy);
            T decoded = decoder.decode(backup);
            try (var insert = connection.prepareStatement("""
                    INSERT INTO app_documents (document_key, payload) VALUES (?, ?)
                    ON CONFLICT(document_key) DO NOTHING
                    """)) {
                insert.setString(1, key);
                insert.setBytes(2, backup);
                return Optional.of(insert.executeUpdate() == 1 ? decoded : decoder.decode(read(connection)));
            }
        } catch (SQLException error) {
            throw new IOException("Could not load " + key, error);
        }
    }

    void save(Object payload) throws IOException {
        byte[] encoded = json.writeValueAsBytes(payload);
        try (var connection = connect(jdbcUrl); var write = connection.prepareStatement("""
                INSERT INTO app_documents (document_key, payload) VALUES (?, ?)
                ON CONFLICT(document_key) DO UPDATE SET payload = excluded.payload
                """)) {
            write.setString(1, key);
            write.setBytes(2, encoded);
            write.executeUpdate();
        } catch (SQLException error) {
            throw new IOException("Could not save " + key, error);
        }
    }

    static Connection connect(String jdbcUrl) throws SQLException {
        var connection = DriverManager.getConnection(jdbcUrl);
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA foreign_keys = ON");
            return connection;
        } catch (SQLException error) {
            connection.close();
            throw error;
        }
    }

    private byte[] read(Connection connection) throws SQLException {
        try (var query = connection.prepareStatement("SELECT payload FROM app_documents WHERE document_key = ?")) {
            query.setString(1, key);
            try (var result = query.executeQuery()) {
                return result.next() ? result.getBytes(1) : null;
            }
        }
    }
}
