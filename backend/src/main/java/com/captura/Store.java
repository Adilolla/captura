package com.captura;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.dao.EmptyResultDataAccessException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static com.captura.Models.*;

@Component
class Store {
    final JdbcTemplate db;
    final ObjectMapper json;
    Store(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }
    String id() { return UUID.randomUUID().toString(); }
    Timestamp now() { return Timestamp.from(Instant.now()); }
    String encode(Object value) { try { return json.writeValueAsString(value); } catch (Exception ex) { throw new IllegalStateException(ex); } }
    <T> T decode(String value, Class<T> type) { try { return json.readValue(value, type); } catch (Exception ex) { throw new IllegalStateException(ex); } }
    List<String> strings(String value) { try { return json.readValue(value, new TypeReference<>() {}); } catch (Exception ex) { throw new IllegalStateException(ex); } }
    Project project(String id) {
        try { return db.queryForObject("SELECT * FROM projects WHERE id=?", (rs, n) -> projectRow(rs), id); }
        catch (EmptyResultDataAccessException ex) { throw ApiException.notFound(); }
    }
    Project bySlug(String slug) {
        try { return db.queryForObject("SELECT id,draft_token_hash,owner_id,state,notes,published_profile_json AS profile_json,published_site_json AS site_json,qa_json,warnings_json,slug FROM projects WHERE slug=? AND state='PUBLISHED' AND published_profile_json IS NOT NULL AND published_site_json IS NOT NULL", (rs, n) -> projectRow(rs), slug); }
        catch (EmptyResultDataAccessException ex) { throw ApiException.notFound(); }
    }
    private Project projectRow(ResultSet r) throws SQLException {
        return new Project(r.getString("id"), r.getString("draft_token_hash"), r.getString("owner_id"), r.getString("state"), r.getString("notes"), decode(r.getString("profile_json"), Profile.class), decode(r.getString("site_json"), Site.class), decode(r.getString("qa_json"), Qa.class), strings(r.getString("warnings_json")), r.getString("slug"));
    }
    void create(String id, String tokenHash, String notes) {
        db.update("INSERT INTO projects (id,draft_token_hash,state,notes,profile_json,site_json,qa_json,warnings_json,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)", id, tokenHash, "CREATED", notes, encode(Profile.empty()), encode(Site.empty()), encode(Qa.empty()), "[]", now(), now());
    }
    void state(String id, String state) { db.update("UPDATE projects SET state=?,updated_at=? WHERE id=?", state, now(), id); }
    void notes(String id, String notes) { db.update("UPDATE projects SET notes=?,updated_at=? WHERE id=?", notes, now(), id); }
    void profile(String id, Profile profile) { db.update("UPDATE projects SET profile_json=?,updated_at=? WHERE id=?", encode(profile), now(), id); }
    void site(String id, Site site, Qa qa) { db.update("UPDATE projects SET site_json=?,qa_json=?,updated_at=? WHERE id=?", encode(site), encode(qa), now(), id); }
    void warnings(String id, List<String> warnings) { db.update("UPDATE projects SET warnings_json=?,updated_at=? WHERE id=?", encode(warnings), now(), id); }
    boolean hasUnpublishedChanges(String id) { Integer count=db.queryForObject("SELECT COUNT(*) FROM projects WHERE id=? AND state='PUBLISHED' AND (site_json <> published_site_json OR profile_json <> published_profile_json)",Integer.class,id); return count != null && count > 0; }
    List<Asset> assets(String project) { return db.query("SELECT * FROM assets WHERE project_id=? ORDER BY created_at,id", (r,n) -> new Asset(r.getString("id"), r.getString("project_id"), r.getString("storage_key"), r.getString("original_name"), r.getString("mime_type"), r.getLong("size_bytes"), r.getString("sha256"), r.getString("classification"), r.getString("ocr_text")), project); }
    Asset asset(String project, String id) { return assets(project).stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow(ApiException::notFound); }
    void saveAsset(Asset a) { db.update("INSERT INTO assets (id,project_id,storage_key,original_name,mime_type,size_bytes,sha256,classification,ocr_text,created_at) VALUES (?,?,?,?,?,?,?,?,?,?)", a.id(), a.projectId(), a.storageKey(), a.originalName(), a.mimeType(), a.sizeBytes(), a.sha256(), a.classification(), a.ocrText(), now()); }
    void ocr(String id, String text) { db.update("UPDATE assets SET ocr_text=? WHERE id=?", text, id); }
    void role(String project, String id, String role) { if (db.update("UPDATE assets SET classification=? WHERE project_id=? AND id=?", role, project, id) == 0) throw ApiException.notFound(); }
    void deleteAsset(String project, String id) { if(db.update("DELETE FROM assets WHERE project_id=? AND id=?",project,id)!=1) throw ApiException.notFound(); }
    void run(String project, String agent, String provider, String model, String status, long latency, String error) {
        db.update("INSERT INTO agent_runs (id,project_id,agent_type,provider,model,status,latency_ms,error_code,created_at) VALUES (?,?,?,?,?,?,?,?,?)", id(), project, agent, provider, model, status, latency, error, now());
    }
    List<Run> runs(String project) { return db.query("SELECT * FROM agent_runs WHERE project_id=? ORDER BY created_at,id", (r,n) -> new Run(r.getString("agent_type"),r.getString("provider"),r.getString("model"),r.getString("status"),r.getLong("latency_ms"),r.getString("error_code"),r.getTimestamp("created_at").toInstant().toString()), project); }
    List<Lead> leads(String project) { return db.query("SELECT * FROM leads WHERE project_id=? ORDER BY created_at DESC", (r,n) -> new Lead(r.getString("id"),r.getString("name"),r.getString("phone"),r.getString("email"),r.getString("message"),r.getString("status"),r.getTimestamp("created_at").toInstant().toString()), project); }
}
