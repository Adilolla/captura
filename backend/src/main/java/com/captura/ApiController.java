package com.captura;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import static com.captura.Models.*;

@RestController
class ApiController {
    private final Store store; private final AuthService auth; private final AssetStorage storage; private final SiteBuilder builder; private final SiteRenderer renderer;
    private final Map<String,ArrayDeque<Long>> limits=new ConcurrentHashMap<>();
    ApiController(Store store, AuthService auth, AssetStorage storage, SiteBuilder builder, SiteRenderer renderer) { this.store=store; this.auth=auth; this.storage=storage; this.builder=builder; this.renderer=renderer; }
    record CreateRequest(String notes) {}
    record NotesRequest(String notes) {}
    record RoleRequest(String role) {}
    record Credentials(String email, String password) {}
    record PublishRequest(String slug) {}
    record LeadRequest(String name, String phone, String email, String message, String website) {}
    record StatusRequest(String status) {}

    @PostMapping("/api/projects")
    Map<String,Object> create(@RequestBody(required=false) CreateRequest request, HttpServletRequest http) {
        limit("create:"+http.getRemoteAddr(),20,60_000); String token=auth.token(), id=store.id();
        store.create(id,auth.hash(token),notes(request==null?"":request.notes()));
        return Map.of("id",id,"draftToken",token,"project",view(store.project(id)));
    }
    @GetMapping("/api/projects")
    List<Map<String,Object>> projects(@RequestHeader(value="Authorization",required=false) String authorization) {
        String owner=auth.requireUser(authorization);
        return store.db.queryForList("SELECT id FROM projects WHERE owner_id=? ORDER BY updated_at DESC",String.class,owner).stream().map(id->view(store.project(id))).toList();
    }
    @GetMapping("/api/projects/{id}")
    Map<String,Object> project(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) { return view(authorized(id,authorization,draft)); }
    @PostMapping(value="/api/projects/{id}/assets",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String,Object> upload(@PathVariable String id,@RequestPart("file") MultipartFile file,@RequestParam(value="role",defaultValue="UNKNOWN") String role,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); if(!p.state().equals("CREATED")) throw ApiException.bad("Add materials before analysis begins."); Asset a=storage.upload(id,file,role); return assetView(a);
    }
    @PostMapping(value="/api/projects/{id}/site-assets",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String,Object> siteAsset(@PathVariable String id,@RequestPart("file") MultipartFile file,@RequestParam(value="role",defaultValue="PHOTO") String role,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft);
        if(!Set.of("READY_FOR_REVIEW","PUBLISHED").contains(p.state())) throw ApiException.bad("Finish scanning before adding site images.");
        if(!Set.of("PHOTO","LOGO").contains(role)) throw ApiException.bad("Choose a photo or logo.");
        Asset asset=storage.upload(id,file,role);
        return Map.of("asset",assetView(asset),"project",view(store.project(id)));
    }
    @PatchMapping("/api/projects/{id}/assets/{assetId}")
    Map<String,Object> role(@PathVariable String id,@PathVariable String assetId,@RequestBody RoleRequest request,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); if(!p.state().equals("CREATED")) throw ApiException.bad("Choose image roles before analysis begins."); String role=request.role()==null?"":request.role().toUpperCase(Locale.ROOT);
        if(!Set.of("UNKNOWN","DOCUMENT","PHOTO","LOGO").contains(role)) throw ApiException.bad("Choose a valid image type.");
        store.role(id,assetId,role); return view(store.project(id));
    }
    @DeleteMapping("/api/projects/{id}/assets/{assetId}")
    Map<String,String> deleteAsset(@PathVariable String id,@PathVariable String assetId,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); if(!p.state().equals("CREATED")) throw ApiException.bad("Materials can be removed before analysis begins.");
        Asset asset=store.asset(id,assetId); storage.delete(asset); store.deleteAsset(id,assetId); return Map.of("status","removed");
    }
    @GetMapping(value="/api/projects/{id}/assets/{assetId}/content",produces=MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> privateAsset(@PathVariable String id,@PathVariable String assetId,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        authorized(id,authorization,draft); return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(storage.clean(store.asset(id,assetId)));
    }
    @PostMapping("/api/projects/{id}/analyze")
    Map<String,Object> analyze(@PathVariable String id,@RequestBody(required=false) NotesRequest request,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); editable(p);
        if(Set.of("QUEUED","ANALYZING_INPUTS","BUILDING_BUSINESS_PROFILE").contains(p.state())) throw ApiException.bad("Analysis is already running.");
        if(request!=null) store.notes(id,notes(request.notes()));
        if(store.assets(id).isEmpty() && store.project(id).notes().isBlank()) throw ApiException.bad("Add a photo, document, or some notes to get started.");
        store.state(id,"QUEUED"); return view(store.project(id));
    }
    @PostMapping("/api/projects/{id}/confirm")
    @Transactional
    Map<String,Object> confirm(@PathVariable String id,@RequestBody Profile input,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft);
        if(!Set.of("READY_FOR_CONFIRMATION","READY_FOR_REVIEW","PUBLISHED").contains(p.state())) throw ApiException.bad("Wait for analysis to finish.");
        long started=System.nanoTime(); Profile profile=builder.confirm(input,p.profile()); store.profile(id,profile);
        store.run(id,"BRAND","deterministic","palette-v1","SUCCESS",elapsed(started),null);
        store.run(id,"STRATEGY","deterministic","vertical-rules-v1","SUCCESS",elapsed(started),null);
        Site site=p.state().equals("READY_FOR_CONFIRMATION")?builder.create(store.project(id)):builder.updateFromProfile(p,profile); store.run(id,"COPY","deterministic","safe-copy-v1","SUCCESS",elapsed(started),null);
        Qa qa=builder.qa(profile,site); store.site(id,site,qa); store.run(id,"QA","deterministic","site-qa-v1","SUCCESS",elapsed(started),null);
        if(!p.state().equals("PUBLISHED")) store.state(id,"READY_FOR_REVIEW"); return view(store.project(id));
    }
    @PutMapping("/api/projects/{id}/site")
    Map<String,Object> updateSite(@PathVariable String id,@RequestBody Site input,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); if(!Set.of("READY_FOR_REVIEW","PUBLISHED").contains(p.state())) throw ApiException.bad("Build your site first.");
        Site site=builder.validate(input,p); store.site(id,site,builder.qa(p.profile(),site)); return view(store.project(id));
    }
    @GetMapping(value="/api/projects/{id}/preview",produces=MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> preview(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft); return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(renderer.render(p,true));
    }
    @PostMapping(value="/api/projects/{id}/preview",produces=MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> previewDraft(@PathVariable String id,@RequestBody Site input,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        Project p=authorized(id,authorization,draft);
        if(!Set.of("READY_FOR_REVIEW","PUBLISHED").contains(p.state())) throw ApiException.bad("Build your site first.");
        Site site=builder.validate(input,p);
        Project preview=new Project(p.id(),p.draftTokenHash(),p.ownerId(),p.state(),p.notes(),p.profile(),site,builder.qa(p.profile(),site),p.warnings(),p.slug());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(renderer.render(preview,true));
    }
    @PostMapping("/api/auth/signup")
    Map<String,String> signup(@RequestBody Credentials input,HttpServletRequest request) { limit("auth:"+request.getRemoteAddr(),15,60_000); return Map.of("token",auth.signup(input.email(),input.password())); }
    @PostMapping("/api/auth/login")
    Map<String,String> login(@RequestBody Credentials input,HttpServletRequest request) { limit("auth:"+request.getRemoteAddr(),15,60_000); return Map.of("token",auth.login(input.email(),input.password())); }
    @PostMapping("/api/auth/logout")
    Map<String,String> logout(@RequestHeader(value="Authorization",required=false) String authorization) { auth.logout(authorization); return Map.of("status","signed_out"); }
    @PostMapping("/api/projects/{id}/claim")
    @Transactional
    Map<String,Object> claim(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String authorization,@RequestHeader(value="X-Project-Token",required=false) String draft) {
        String user=auth.requireUser(authorization); Project p=store.project(id);
        if(p.ownerId()!=null) { if(!p.ownerId().equals(user)) throw ApiException.notFound(); }
        else { auth.authorize(p,null,draft); if(store.db.update("UPDATE projects SET owner_id=?,updated_at=? WHERE id=? AND owner_id IS NULL",user,store.now(),id)!=1) throw ApiException.notFound(); }
        return view(store.project(id));
    }
    @PostMapping("/api/projects/{id}/publish")
    @Transactional
    Map<String,Object> publish(@PathVariable String id,@RequestBody(required=false) PublishRequest request,@RequestHeader(value="Authorization",required=false) String authorization) {
        String user=auth.requireUser(authorization); Project p=store.project(id);
        if(!user.equals(p.ownerId())) throw ApiException.notFound();
        if(!Set.of("READY_FOR_REVIEW","PUBLISHED").contains(p.state()) || !p.qa().passed()) throw ApiException.bad("Finish reviewing your site first.");
        String slug=request==null?"":builder.clean(request.slug(),80).toLowerCase(Locale.ROOT);
        if(slug.isBlank()) slug=p.slug()!=null?p.slug():p.profile().name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("(^-+|-+$)","");
        if(!slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*") || slug.length()<3 || slug.length()>80) throw ApiException.bad("Use 3–80 letters, numbers, or hyphens for your site address.");
        try { store.db.update("UPDATE projects SET slug=?,state='PUBLISHED',published_profile_json=profile_json,published_site_json=site_json,updated_at=? WHERE id=?",slug,store.now(),id); }
        catch(org.springframework.dao.DuplicateKeyException e) { throw ApiException.bad("That site address is taken. Try another."); }
        return view(store.project(id));
    }
    @PostMapping("/api/projects/{id}/unpublish")
    Map<String,Object> unpublish(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String authorization) {
        String user=auth.requireUser(authorization); Project p=store.project(id); if(!user.equals(p.ownerId())) throw ApiException.notFound();
        if(!p.state().equals("PUBLISHED")) throw ApiException.bad("This site is not published."); store.state(id,"READY_FOR_REVIEW"); return view(store.project(id));
    }
    @GetMapping("/api/projects/{id}/leads")
    List<Lead> leads(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String authorization) {
        String user=auth.requireUser(authorization); if(!user.equals(store.project(id).ownerId())) throw ApiException.notFound(); return store.leads(id);
    }
    @PatchMapping("/api/projects/{id}/leads/{leadId}")
    List<Lead> leadStatus(@PathVariable String id,@PathVariable String leadId,@RequestBody StatusRequest body,@RequestHeader(value="Authorization",required=false) String authorization) {
        String user=auth.requireUser(authorization); if(!user.equals(store.project(id).ownerId())) throw ApiException.notFound();
        if(!Set.of("NEW","CONTACTED","CLOSED").contains(body.status())) throw ApiException.bad("Choose a valid status.");
        if(store.db.update("UPDATE leads SET status=? WHERE project_id=? AND id=?",body.status(),id,leadId)!=1) throw ApiException.notFound(); return store.leads(id);
    }
    @GetMapping(value="/s/{slug}",produces=MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> publicSite(@PathVariable String slug) { return ResponseEntity.ok().header("X-Content-Type-Options","nosniff").body(renderer.render(store.bySlug(slug),false)); }
    @GetMapping(value="/api/public/site.js",produces="application/javascript")
    ClassPathResource publicScript() { return new ClassPathResource("static/site.js"); }
    @GetMapping(value="/api/public/{slug}/assets/{assetId}",produces=MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> publicAsset(@PathVariable String slug,@PathVariable String assetId) {
        Project p=store.bySlug(slug); Asset a=store.asset(p.id(),assetId);
        boolean photo=p.site().imageIds().contains(assetId) && a.classification().equals("PHOTO");
        boolean logo=assetId.equals(p.site().logoId()) && a.classification().equals("LOGO");
        if(!photo && !logo) throw ApiException.notFound();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(storage.clean(a));
    }
    @PostMapping("/api/public/{slug}/leads")
    Map<String,String> lead(@PathVariable String slug,@RequestBody LeadRequest input,HttpServletRequest request) {
        limit("lead:"+request.getRemoteAddr(),8,60_000); Project p=store.bySlug(slug);
        if(input.website()!=null && !input.website().isBlank()) return Map.of("status","received");
        String name=builder.clean(input.name(),150), phone=builder.clean(input.phone(),50), email=builder.clean(input.email(),254), message=builder.clean(input.message(),3000);
        if(name.isBlank() || (phone.isBlank() && email.isBlank())) throw ApiException.bad("Add your name and an email or phone number.");
        if(!email.isBlank() && !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw ApiException.bad("Enter a valid email address.");
        if(!phone.isBlank() && (!phone.matches("[+0-9(). -]+") || phone.replaceAll("\\D","").length()<7)) throw ApiException.bad("Enter a valid phone number.");
        store.db.update("INSERT INTO leads (id,project_id,name,phone,email,message,status,created_at) VALUES (?,?,?,?,?,?,?,?)",store.id(),p.id(),name,phone,email,message,"NEW",store.now()); return Map.of("status","received");
    }
    private Project authorized(String id,String authorization,String draft) { Project p=store.project(id); auth.authorize(p,authorization,draft); return p; }
    private void editable(Project p) { if(p.state().equals("PUBLISHED")) throw ApiException.bad("Unpublish this site before re-analyzing its materials."); }
    private String notes(String text) { return builder.clean(text,20000); }
    private Map<String,Object> view(Project p) {
        Map<String,Object> result=new LinkedHashMap<>(); result.put("id",p.id()); result.put("state",p.state()); result.put("notes",p.notes()); result.put("profile",p.profile()); result.put("site",p.site()); result.put("qa",p.qa()); result.put("warnings",p.warnings()); result.put("slug",p.slug()); result.put("owned",p.ownerId()!=null); result.put("hasUnpublishedChanges",store.hasUnpublishedChanges(p.id())); result.put("assets",store.assets(p.id()).stream().map(this::assetView).toList()); result.put("runs",store.runs(p.id())); return result;
    }
    private Map<String,Object> assetView(Asset a) { return Map.of("id",a.id(),"name",a.originalName(),"role",a.classification(),"size",a.sizeBytes(),"ocrText",a.ocrText()); }
    private long elapsed(long start) { return (System.nanoTime()-start)/1_000_000; }
    private void limit(String key,int max,long duration) {
        if(limits.size()>10_000) limits.clear(); ArrayDeque<Long> times=limits.computeIfAbsent(key,ignored->new ArrayDeque<>());
        synchronized(times) { long now=System.currentTimeMillis(); while(!times.isEmpty() && times.peekFirst()<now-duration) times.removeFirst(); if(times.size()>=max) throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"Please wait a moment and try again."); times.addLast(now); }
    }
}
