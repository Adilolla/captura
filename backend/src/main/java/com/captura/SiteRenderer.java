package com.captura;

import org.springframework.stereotype.Service;
import java.util.Base64;
import static com.captura.Models.*;

@Service
class SiteRenderer {
    private final Store store; private final AssetStorage storage;
    SiteRenderer(Store store, AssetStorage storage) { this.store=store; this.storage=storage; }
    String render(Project project, boolean preview) {
        Profile b=project.profile(); Site s=project.site();
        if (!SiteBuilder.TEMPLATES.contains(s.templateId())) throw ApiException.bad("Build your site first.");
        String name=esc(b.name()), title=esc(s.headline()), sub=esc(s.subheadline()), color=s.primaryColor().matches("#[0-9a-fA-F]{6}")?s.primaryColor():"#254b3d";
        StringBuilder html=new StringBuilder();
        html.append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><meta name=\"description\" content=\"").append(esc(s.subheadline())).append("\"><meta property=\"og:title\" content=\"").append(name).append("\"><meta property=\"og:description\" content=\"").append(sub).append("\"><title>").append(name).append("</title><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'self'; connect-src 'self'; form-action 'self'; base-uri 'none'\"><style>").append(CSS).append("</style></head><body class=\"").append(s.templateId()).append("\" style=\"--brand:").append(color).append("\">");
        html.append("<header class=\"nav wrap\"><a class=\"wordmark").append(s.logoId()!=null?" has-logo":"").append("\" href=\"#top\">");
        if(s.logoId()!=null) html.append(logo(project,s.logoId(),preview));
        html.append("<span>").append(name).append("</span></a><nav aria-label=\"Main navigation\"><a href=\"#services\">Services</a><a href=\"#contact\">Contact</a></nav><a class=\"nav-cta\" href=\"#contact\">").append(esc(s.cta())).append("</a></header>");
        html.append("<main id=\"top\"><section class=\"hero wrap\"><div class=\"hero-copy\"><p class=\"eyebrow\">").append(name).append("</p><h1>").append(title).append("</h1><p class=\"intro\">").append(sub).append("</p><div class=\"actions\"><a class=\"button\" href=\"#contact\">").append(esc(s.cta())).append("</a>");
        if(!b.phone().isBlank()) html.append("<a class=\"text-link\" href=\"tel:").append(b.phone().replaceAll("[^+0-9]", "")).append("\">Call ").append(esc(b.phone())).append("</a>");
        html.append("</div></div>");
        if (!s.imageIds().isEmpty()) html.append("<div class=\"hero-image\">").append(image(project,s.imageIds().get(0),preview)).append("</div>");
        else html.append("<div class=\"hero-art\" aria-hidden=\"true\"><div class=\"hero-art-inner\"><span>✳</span><span>Made for<br>your next<br>chapter.</span></div></div>");
        html.append("</section>");
        if(!s.services().isEmpty()) {
            html.append("<section class=\"services section\" id=\"services\"><div class=\"wrap\"><div class=\"section-heading\"><div><p class=\"eyebrow\">WHAT WE DO</p><h2>Our services</h2></div><p>Explore how we can help.</p></div><div class=\"service-grid\">");
            for(String service:s.services()) html.append("<article class=\"service-card\"><span class=\"spark\" aria-hidden=\"true\">✳</span><h3>").append(esc(service)).append("</h3><a href=\"#contact\">Get in touch</a></article>");
            html.append("</div></div></section>");
        } else html.append("<span id=\"services\"></span>");
        if(!s.about().isBlank()) html.append("<section class=\"about section wrap\"><p class=\"eyebrow\">A LITTLE ABOUT US</p><div><h2>Get to know ").append(name).append(".</h2><p>").append(esc(s.about())).append("</p></div></section>");
        if(s.imageIds().size()>1) {
            html.append("<section class=\"gallery section wrap\"><div class=\"section-heading\"><div><p class=\"eyebrow\">A CLOSER LOOK</p><h2>Our photos</h2></div></div><div class=\"gallery-grid\">");
            for(String id:s.imageIds().subList(1,s.imageIds().size())) html.append(image(project,id,preview));
            html.append("</div></section>");
        }
        html.append("<section class=\"contact section\" id=\"contact\"><div class=\"wrap contact-grid\"><div><p class=\"eyebrow\">LET'S CONNECT</p><h2>Let's talk about what you need.</h2><p>Send a note and we'll get back to you.</p>");
        if(!b.phone().isBlank()) html.append("<p><a href=\"tel:").append(b.phone().replaceAll("[^+0-9]","")).append("\">").append(esc(b.phone())).append("</a></p>");
        if(!b.email().isBlank()) html.append("<p><a href=\"mailto:").append(esc(b.email())).append("\">").append(esc(b.email())).append("</a></p>");
        if(!b.location().isBlank()) html.append("<p>").append(esc(b.location())).append("</p>");
        html.append("</div><form id=\"lead-form\" data-slug=\"").append(preview?"":esc(project.slug())).append("\"><label>Name<input name=\"name\" required maxlength=\"150\" autocomplete=\"name\"></label><div class=\"form-row\"><label>Email<input name=\"email\" type=\"email\" maxlength=\"254\" autocomplete=\"email\"></label><label>Phone<input name=\"phone\" type=\"tel\" maxlength=\"50\" autocomplete=\"tel\"></label></div><label>How can we help?<textarea name=\"message\" maxlength=\"3000\" rows=\"4\"></textarea></label><label class=\"trap\" aria-hidden=\"true\">Website<input name=\"website\" tabindex=\"-1\" autocomplete=\"off\"></label><p class=\"hint\">Please include an email or phone number.</p><button class=\"button\" type=\"submit\"").append(preview?" disabled":"").append(">Send inquiry</button><p id=\"form-message\" role=\"status\"></p></form></div></section></main><footer><div class=\"wrap footer-inner\"><strong>").append(name).append("</strong><span>Made with Captura</span></div></footer>");
        if(!preview) html.append("<script src=\"/api/public/site.js\" defer></script>");
        return html.append("</body></html>").toString();
    }
    private String image(Project p,String id,boolean preview) {
        Asset a=store.asset(p.id(),id); if(!a.classification().equals("PHOTO")) return "";
        return "<img src=\""+assetSource(p,a,preview)+"\" alt=\"Photo provided by "+esc(p.profile().name())+"\" loading=\"lazy\">";
    }
    private String logo(Project p,String id,boolean preview) { Asset a=store.asset(p.id(),id); if(!a.classification().equals("LOGO")) return ""; return "<img class=\"brand-logo\" src=\""+assetSource(p,a,preview)+"\" alt=\"\">"; }
    private String assetSource(Project p,Asset a,boolean preview) { return preview?"data:image/png;base64,"+Base64.getEncoder().encodeToString(storage.clean(a)):"/api/public/"+p.slug()+"/assets/"+a.id(); }
    static String esc(String s) { return s==null?"":s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;"); }
    private static final String CSS = """
        * { box-sizing:border-box }
        body { margin:0; font:17px/1.6 system-ui,sans-serif; color:#20242a; overflow-wrap:anywhere }
        .wrap,footer { width:min(68rem,90%); margin:auto }
        .nav,nav,.wordmark,.actions { display:flex; align-items:center; gap:1rem; flex-wrap:wrap }
        .nav { padding:1.25rem 0; justify-content:space-between; border-bottom:2px solid var(--brand) }
        a { color:inherit; text-underline-offset:.25rem }
        .wordmark { font-weight:700; text-decoration:none }
        img { max-width:100%; max-height:26rem; object-fit:cover; border-radius:1rem }
        .brand-logo { max-height:3rem; max-width:5rem }
        .hero,.section { padding-block:clamp(2rem,6vw,5rem) }
        .hero,.contact-grid,.service-grid,.gallery-grid { display:grid; gap:2rem; grid-template-columns:repeat(auto-fit,minmax(min(100%,19rem),1fr)); align-items:center }
        h1,h2,h3 { line-height:1.1; margin:.5em 0 }
        h1 { font-size:clamp(2.2rem,5vw,4.6rem); letter-spacing:-.04em }
        h2 { font-size:2rem }
        .hero-art,.service-card { padding:2rem; background:color-mix(in srgb,var(--brand) 9%,white); border-radius:1rem }
        .hero-art { font-size:2rem; font-weight:600 }
        .services,.contact { background:#f4f6f8 }
        .eyebrow { font-size:.8rem; font-weight:bold; letter-spacing:.1em }
        input,textarea,button { display:block; font:inherit; width:100%; padding:.65rem; border:1px solid #889; border-radius:.4rem; margin-bottom:.75rem }
        button,.button,.nav-cta { background:var(--brand); color:white; padding:.75rem 1rem; border:0; cursor:pointer; text-decoration:none }
        .trap { display:none }
        footer { padding-block:2rem }
        .home-service-bold h1 { font-weight:900 }
        .home-service-premium h1,.beauty-editorial h1 { font-family:Georgia,serif }
        .beauty-editorial .hero { text-align:center; grid-template-columns:1fr }
        .beauty-clean .hero-art { border-radius:5rem 1rem }
        .professional-minimal .hero-art { display:none }
        .professional-modern .hero { border-left:.5rem solid var(--brand); padding-left:2rem }
    """;
}
