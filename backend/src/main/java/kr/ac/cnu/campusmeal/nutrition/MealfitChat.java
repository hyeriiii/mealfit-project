package kr.ac.cnu.campusmeal.nutrition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class MealfitChat {
    record Credentials(String username, String password, String displayName) {}
    record Account(long id, String displayName) {}
    record Session(String token, Account account) {}
    record Message(long id, long authorId, String displayName, String text, long sentAt) {}

    private static final int PASSWORD_ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String jdbcUrl;

    MealfitChat(@Value("${campusmeal.community-file:.campusmeal/community.json}") String file)
            throws IOException, SQLException {
        jdbcUrl = SqliteDocuments.databaseUrl(Path.of(file));
        try (var connection = connection(); var schema = connection.createStatement()) {
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS accounts (
                        id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE, display_name TEXT NOT NULL,
                        password_salt BLOB NOT NULL, password_hash BLOB NOT NULL
                    )
                    """);
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS account_sessions (
                        token_hash TEXT PRIMARY KEY, account_id INTEGER NOT NULL REFERENCES accounts(id),
                        expires_at INTEGER NOT NULL
                    ) WITHOUT ROWID
                    """);
            schema.execute("""
                    CREATE TABLE IF NOT EXISTS chat_messages (
                        id INTEGER PRIMARY KEY, account_id INTEGER NOT NULL REFERENCES accounts(id),
                        client_id TEXT NOT NULL, message TEXT NOT NULL, sent_at INTEGER NOT NULL,
                        UNIQUE(account_id, client_id)
                    )
                    """);
        }
    }

    Session register(Credentials input) throws SQLException {
        String username = username(input);
        String displayName = input.displayName() == null ? "" : input.displayName().strip();
        if (displayName.isEmpty() || displayName.length() > 24 || displayName.codePoints().anyMatch(Character::isISOControl)) {
            throw invalid();
        }
        byte[] salt = randomBytes(16);
        byte[] digest = hashPassword(input.password(), salt);
        try (var connection = connection()) {
            connection.setAutoCommit(false);
            Account account;
            try (var insert = connection.prepareStatement("""
                    INSERT INTO accounts (username, display_name, password_salt, password_hash)
                    VALUES (?, ?, ?, ?) ON CONFLICT(username) DO NOTHING RETURNING id
                    """)) {
                insert.setString(1, username);
                insert.setString(2, displayName);
                insert.setBytes(3, salt);
                insert.setBytes(4, digest);
                try (var rows = insert.executeQuery()) {
                    if (!rows.next()) throw new ResponseStatusException(HttpStatus.CONFLICT);
                    account = new Account(rows.getLong(1), displayName);
                }
            }
            Session session = newSession(connection, account);
            connection.commit();
            return session;
        }
    }

    Session login(Credentials input) throws SQLException {
        String username = username(input);
        try (var connection = connection()) {
            Account account = null;
            byte[] salt = new byte[16];
            byte[] expected = new byte[32];
            try (var query = connection.prepareStatement("""
                    SELECT id, display_name, password_salt, password_hash FROM accounts WHERE username = ?
                    """)) {
                query.setString(1, username);
                try (var rows = query.executeQuery()) {
                    if (rows.next()) {
                        account = new Account(rows.getLong(1), rows.getString(2));
                        salt = rows.getBytes(3);
                        expected = rows.getBytes(4);
                    }
                }
            }
            boolean matches = MessageDigest.isEqual(expected, hashPassword(input.password(), salt));
            if (!matches || account == null) throw unauthorized();
            return newSession(connection, account);
        }
    }

    Account account(String authorization) throws SQLException {
        String hash = tokenHash(authorization);
        try (var connection = connection(); var query = connection.prepareStatement("""
                SELECT accounts.id, accounts.display_name
                FROM account_sessions JOIN accounts ON accounts.id = account_sessions.account_id
                WHERE token_hash = ? AND expires_at > ?
                """)) {
            query.setString(1, hash);
            query.setLong(2, Instant.now().toEpochMilli());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw unauthorized();
                return new Account(rows.getLong(1), rows.getString(2));
            }
        }
    }

    void logout(String authorization) throws SQLException {
        try (var connection = connection();
             var delete = connection.prepareStatement("DELETE FROM account_sessions WHERE token_hash = ?")) {
            delete.setString(1, tokenHash(authorization));
            delete.executeUpdate();
        }
    }

    List<Message> messages() throws SQLException {
        try (var connection = connection(); var query = connection.prepareStatement("""
                SELECT recent.id, recent.account_id, accounts.display_name, recent.message, recent.sent_at
                FROM (SELECT * FROM chat_messages ORDER BY id DESC LIMIT 100) AS recent
                JOIN accounts ON accounts.id = recent.account_id ORDER BY recent.id
                """); var rows = query.executeQuery()) {
            var messages = new ArrayList<Message>();
            while (rows.next()) {
                messages.add(new Message(rows.getLong(1), rows.getLong(2), rows.getString(3),
                        rows.getString(4), rows.getLong(5)));
            }
            return messages;
        }
    }

    Message send(Account account, String value, String clientId) throws SQLException {
        String text = value == null ? "" : value.strip();
        if (clientId == null || !clientId.matches("[a-f0-9]{32}")
                || text.isEmpty() || text.length() > 500 || text.codePoints()
                .anyMatch(cp -> Character.isISOControl(cp) && cp != '\n' && cp != '\t')) throw invalid();
        long now = Instant.now().toEpochMilli();
        try (var connection = connection(); var insert = connection.prepareStatement("""
                INSERT INTO chat_messages (account_id, client_id, message, sent_at) VALUES (?, ?, ?, ?)
                ON CONFLICT(account_id, client_id) DO NOTHING
                """)) {
            insert.setLong(1, account.id());
            insert.setString(2, clientId);
            insert.setString(3, text);
            insert.setLong(4, now);
            insert.executeUpdate();
            try (var query = connection.prepareStatement("""
                    SELECT id, message, sent_at FROM chat_messages WHERE account_id = ? AND client_id = ?
                    """)) {
                query.setLong(1, account.id());
                query.setString(2, clientId);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw new SQLException("Message insertion produced no id");
                    if (!text.equals(rows.getString(2))) throw new ResponseStatusException(HttpStatus.CONFLICT);
                    return new Message(rows.getLong(1), account.id(), account.displayName(), text, rows.getLong(3));
                }
            }
        }
    }

    private Connection connection() throws SQLException {
        return SqliteDocuments.connect(jdbcUrl);
    }

    private static Session newSession(Connection connection, Account account) throws SQLException {
        long now = Instant.now().toEpochMilli();
        try (var delete = connection.prepareStatement("DELETE FROM account_sessions WHERE expires_at <= ?")) {
            delete.setLong(1, now);
            delete.executeUpdate();
        }
        String token = HexFormat.of().formatHex(randomBytes(32));
        try (var insert = connection.prepareStatement("""
                INSERT INTO account_sessions (token_hash, account_id, expires_at) VALUES (?, ?, ?)
                """)) {
            insert.setString(1, tokenHash("Bearer " + token));
            insert.setLong(2, account.id());
            insert.setLong(3, Instant.ofEpochMilli(now).plus(7, ChronoUnit.DAYS).toEpochMilli());
            insert.executeUpdate();
        }
        return new Session(token, account);
    }

    private static String username(Credentials input) {
        if (input == null || input.username() == null || input.password() == null
                || input.password().length() < 8 || input.password().length() > 128) throw invalid();
        String value = input.username().strip().toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z0-9_]{3,24}")) throw invalid();
        return value;
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static byte[] hashPassword(String password, byte[] salt) {
        char[] characters = password.toCharArray();
        var spec = new PBEKeySpec(characters, salt, PASSWORD_ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Password hashing failed", error);
        } finally {
            spec.clearPassword();
            Arrays.fill(characters, '\0');
        }
    }

    private static String tokenHash(String authorization) {
        if (authorization == null || !authorization.matches("Bearer [a-f0-9]{64}")) throw unauthorized();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(authorization.substring(7).getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Session hashing failed", error);
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
