package com.captura;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import static com.captura.Models.Project;

@Service
class AuthService {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(12);
    private final SecureRandom random = new SecureRandom();
    AuthService(JdbcTemplate db) { this.db = db; }
    String token() { byte[] bytes = new byte[32]; random.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    String hash(String token) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); } }
    String signup(String email, String password) {
        String address = normalizeEmail(email);
        if (password == null || password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72) throw ApiException.bad("Password must be at least 10 characters and at most 72 UTF-8 bytes.");
        String id = UUID.randomUUID().toString();
        try { db.update("INSERT INTO users (id,email,password_hash,created_at) VALUES (?,?,?,?)", id, address, passwordEncoder.encode(password), Timestamp.from(Instant.now())); }
        catch (DuplicateKeyException ex) { throw ApiException.bad("An account with that email already exists. Please sign in."); }
        return session(id);
    }
    String login(String email, String password) {
        String address = normalizeEmail(email);
        var users = db.queryForList("SELECT id,password_hash FROM users WHERE email=?", address);
        if (users.isEmpty() || password == null || !passwordEncoder.matches(password, String.valueOf(users.get(0).get("password_hash")))) throw ApiException.unauthorized();
        return session(String.valueOf(users.get(0).get("id")));
    }
    private String session(String id) { String token = token(); db.update("INSERT INTO sessions (token_hash,user_id,expires_at) VALUES (?,?,?)", hash(token), id, Timestamp.from(Instant.now().plus(30, ChronoUnit.DAYS))); return token; }
    String user(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        var matches = db.queryForList("SELECT user_id FROM sessions WHERE token_hash=? AND expires_at>?", String.class, hash(authorization.substring(7)), Timestamp.from(Instant.now()));
        return matches.isEmpty() ? null : matches.get(0);
    }
    String requireUser(String authorization) { String id = user(authorization); if (id == null) throw ApiException.unauthorized(); return id; }
    void logout(String authorization) { if (authorization != null && authorization.startsWith("Bearer ")) db.update("DELETE FROM sessions WHERE token_hash=?",hash(authorization.substring(7))); }
    void authorize(Project project, String authorization, String draftToken) {
        if (project.ownerId() != null) { if (!project.ownerId().equals(user(authorization))) throw ApiException.notFound(); return; }
        if (draftToken == null || !MessageDigest.isEqual(project.draftTokenHash().getBytes(StandardCharsets.UTF_8), hash(draftToken).getBytes(StandardCharsets.UTF_8))) throw ApiException.notFound();
    }
    String normalizeEmail(String email) {
        String value = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || !value.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw ApiException.bad("Enter a valid email address.");
        return value;
    }
}
