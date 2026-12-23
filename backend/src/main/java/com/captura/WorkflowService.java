package com.captura;

import jakarta.annotation.PostConstruct;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;
import static com.captura.Models.*;

@Service
class WorkflowService {
    private final Store store; private final AssetStorage storage; private final ModelGateway gateway; private final QwenGateway vision; private final ProfileExtractor extractor;
    WorkflowService(Store store, AssetStorage storage, ModelGateway gateway, QwenGateway vision, ProfileExtractor extractor) { this.store=store; this.storage=storage; this.gateway=gateway; this.vision=vision; this.extractor=extractor; }
    @PostConstruct void recover() {
        // One local worker owns a job at a time. Production needs a leased, shared queue.
        store.db.update("UPDATE projects SET state='QUEUED' WHERE state IN ('ANALYZING_INPUTS','BUILDING_BUSINESS_PROFILE')");
    }
    @Scheduled(fixedDelay = 1500)
    void work() {
        List<String> queued = store.db.queryForList("SELECT id FROM projects WHERE state='QUEUED' ORDER BY updated_at", String.class);
        if (queued.isEmpty()) return;
        String id = queued.get(0);
        if (store.db.update("UPDATE projects SET state='ANALYZING_INPUTS',updated_at=? WHERE id=? AND state='QUEUED'", store.now(), id) != 1) return;
        List<String> warnings = new ArrayList<>();
        try {
            for (Asset asset : store.assets(id)) {
                long start = System.nanoTime();
                if (asset.classification().equals("PHOTO") || asset.classification().equals("LOGO")) {
                    store.run(id,"CLASSIFIER","rules","user-selected-role","SUCCESS",elapsed(start),null); continue;
                }
                try {
                    String text = gateway.extract(storage.clean(asset)); if(text.isBlank()) throw new IllegalStateException("OCR_EMPTY"); store.ocr(asset.id(),text);
                    store.run(id,"OCR","private-worker","PP-OCRv6-small","SUCCESS",elapsed(start),null);
                } catch (Exception e) {
                    String code = gateway.enabled() ? "OCR_UNAVAILABLE" : "OCR_DISABLED";
                    store.run(id,"OCR","private-worker","PP-OCRv6-small","FALLBACK",elapsed(start),code);
                    boolean recovered=false;
                    if(vision.enabled()) try {
                        long visionStart=System.nanoTime(); VisionResult result=vision.analyze(storage.clean(asset));
                        if(!result.text().isBlank()) { store.ocr(asset.id(),result.text()); recovered=true; store.run(id,"VISION","private-gateway",vision.model(),"SUCCESS",elapsed(visionStart),null); }
                        else store.run(id,"VISION","private-gateway",vision.model(),"FALLBACK",elapsed(visionStart),"VISION_EMPTY");
                    } catch(Exception visionError) { store.run(id,"VISION","private-gateway",vision.model(),"FALLBACK",elapsed(start),"VISION_UNAVAILABLE"); }
                    if (!recovered && !warnings.contains("We couldn't read every image automatically. You can add or correct the details below.")) warnings.add("We couldn't read every image automatically. You can add or correct the details below.");
                }
            }
            store.state(id,"BUILDING_BUSINESS_PROFILE");
            long start = System.nanoTime();
            store.profile(id, extractor.extract(store.project(id).notes(),store.assets(id)));
            store.run(id,"BUSINESS_PROFILE","deterministic","profile-merge-v1","SUCCESS",elapsed(start),null);
            store.warnings(id,warnings);
            store.state(id,"READY_FOR_CONFIRMATION");
        } catch (Exception e) {
            warnings.add("We couldn't finish analysis. Please retry or continue with your own details.");
            store.warnings(id,warnings); store.state(id,"READY_FOR_CONFIRMATION");
            store.run(id,"WORKFLOW","internal","workflow-v1","FAILED",0,"WORKFLOW_ERROR");
        }
    }
    private long elapsed(long start) { return (System.nanoTime()-start)/1_000_000; }
}
