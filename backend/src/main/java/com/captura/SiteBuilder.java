package com.captura;

import org.springframework.stereotype.Service;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import static com.captura.Models.*;

@Service
class SiteBuilder {
    static final Set<String> TEMPLATES = Set.of("home-service-bold", "home-service-premium", "beauty-editorial", "beauty-clean", "professional-modern", "professional-minimal");
    private final Store store; private final AssetStorage storage;
    SiteBuilder(Store store, AssetStorage storage) { this.store=store; this.storage=storage; }
    Profile confirm(Profile input, Profile extracted) {
        if (input == null) throw ApiException.bad("Add your business details.");
        String name = clean(input.name(),120); if (name.isBlank()) throw ApiException.bad("Add your business name.");
        String industry=clean(input.industry(),80), phone=clean(input.phone(),40), email=clean(input.email(),254), location=clean(input.location(),180), description=clean(input.description(),1000);
        if (!email.isBlank() && !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw ApiException.bad("Enter a valid contact email.");
        if (!phone.isBlank() && (!phone.matches("[+0-9(). -]+") || phone.replaceAll("\\D","").length()<7)) throw ApiException.bad("Enter a valid phone number.");
        List<String> services = cleanList(input.services(),10,100);
        Map<String,List<Fact>> evidence = new LinkedHashMap<>(extracted.evidence());
        Map<String,String> confirmed = Map.of("name",name,"industry",industry,"phone",phone,"email",email,"location",location,"description",description);
        confirmed.forEach((key,value) -> { if (!value.isBlank()) { List<Fact> facts=new ArrayList<>(evidence.getOrDefault(key,List.of())); facts.add(new Fact(value,"owner","Owner confirmation","USER_CONFIRMED")); evidence.put(key,List.copyOf(facts)); } });
        if (!services.isEmpty()) { List<Fact> facts=new ArrayList<>(evidence.getOrDefault("services",List.of())); services.forEach(value -> facts.add(new Fact(value,"owner","Owner confirmation","USER_CONFIRMED"))); evidence.put("services",List.copyOf(facts)); }
        return new Profile(name,industry,phone,email,location,services,description,evidence,List.of());
    }
    Site create(Project p) {
        Profile b = p.profile();
        String family = family(b.industry(), b.services());
        String template = switch (family) { case "beauty" -> "beauty-editorial"; case "professional" -> "professional-modern"; default -> "home-service-bold"; };
        List<String> photos = store.assets(p.id()).stream().filter(a -> a.classification().equals("PHOTO")).map(Asset::id).limit(6).toList();
        String logo = store.assets(p.id()).stream().filter(a -> a.classification().equals("LOGO")).map(Asset::id).findFirst().orElse(null);
        String color = palette(store.assets(p.id()));
        String headline = b.services().isEmpty() ? "Welcome to " + b.name() : b.services().get(0) + ", from " + b.name();
        if(headline.length()>180) headline="Welcome to " + b.name();
        String sub = b.description().isBlank() ? "Learn more about our services and get in touch." : b.description();
        return new Site(template,color,headline,sub,b.description(),"Get in touch",b.services(),photos,logo);
    }
    Site updateFromProfile(Project old, Profile profile) {
        Site current=old.site(); Profile previous=old.profile();
        if (!TEMPLATES.contains(current.templateId())) return create(store.project(old.id()));
        String headline=previous.name().isBlank()?current.headline():current.headline().replace(previous.name(),profile.name());
        String sub=current.subheadline().equals(previous.description()) ? (profile.description().isBlank()?"Learn more about our services and get in touch.":profile.description()) : current.subheadline();
        String about=current.about().equals(previous.description()) ? profile.description() : current.about();
        return new Site(current.templateId(),current.primaryColor(),headline,sub,about,current.cta(),profile.services(),current.imageIds(),current.logoId());
    }
    Site validate(Site input, Project p) {
        if (input == null || !TEMPLATES.contains(input.templateId())) throw ApiException.bad("Choose a valid layout.");
        String color = clean(input.primaryColor(),7);
        if (!color.matches("#[0-9a-fA-F]{6}") || contrast(color)<4.5) throw ApiException.bad("Choose a darker color for readable text.");
        String headline=clean(input.headline(),180); if (headline.isBlank()) throw ApiException.bad("Add a headline.");
        List<String> images = input.imageIds() == null ? List.of() : input.imageIds().stream().distinct().toList();
        if(images.size()>6 || images.stream().anyMatch(id -> id==null || id.isBlank())) throw ApiException.bad("Choose up to 6 valid photos.");
        Set<String> allowed = Set.copyOf(store.assets(p.id()).stream().filter(a -> a.classification().equals("PHOTO")).map(Asset::id).toList());
        if (!allowed.containsAll(images)) throw ApiException.bad("Choose only photos you've marked for your site.");
        String logo=input.logoId();
        if(logo!=null && !logo.isBlank() && store.assets(p.id()).stream().noneMatch(a -> a.id().equals(logo) && a.classification().equals("LOGO"))) throw ApiException.bad("Choose a logo from this project.");
        return new Site(input.templateId(),color,headline,clean(input.subheadline(),1000),clean(input.about(),1500),clean(input.cta(),50).isBlank()?"Get in touch":clean(input.cta(),50),cleanList(input.services(),10,100),images,logo==null || logo.isBlank()?null:logo);
    }
    Qa qa(Profile profile, Site site) {
        List<Issue> issues=new ArrayList<>();
        if (profile.name().isBlank()) issues.add(new Issue("HIGH","business.name","Add a business name."));
        if (site.headline().isBlank()) issues.add(new Issue("HIGH","hero.headline","Add a headline."));
        if (site.cta().isBlank()) issues.add(new Issue("HIGH","contact.cta","Add a contact action."));
        if (site.services().isEmpty()) issues.add(new Issue("LOW","services","Adding services will help visitors understand what you offer."));
        if (site.imageIds().isEmpty()) issues.add(new Issue("LOW","gallery","Add a real work photo when you have one."));
        return new Qa(issues.stream().noneMatch(i -> i.severity().equals("HIGH")),issues);
    }
    String clean(String value, int max) { String s=value==null?"":value.strip(); if (s.length()>max) throw ApiException.bad("One of your fields is too long."); return s.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", ""); }
    List<String> cleanList(List<String> values, int maxCount, int maxLength) {
        if (values == null) return List.of(); if (values.size()>maxCount) throw ApiException.bad("You can add up to " + maxCount + " services.");
        return values.stream().map(v -> clean(v,maxLength)).filter(v -> !v.isBlank()).distinct().toList();
    }
    private String family(String industry, List<String> services) {
        String text=(industry + " " + String.join(" ", services)).toLowerCase(Locale.ROOT);
        if (text.matches(".*(beauty|barber|salon|hair|nail|esthetic|makeup).*")) return "beauty";
        if (text.matches(".*(professional|consult|account|tutor|coach|agency|legal).*")) return "professional";
        return "home-service";
    }
    private String palette(List<Asset> assets) {
        try {
            Asset logo=assets.stream().filter(a -> a.classification().equals("LOGO")).findFirst().orElse(null);
            if (logo==null) return "#254b3d";
            var image=ImageIO.read(new ByteArrayInputStream(storage.clean(logo))); int[] bins=new int[512];
            int step=Math.max(1,Math.max(image.getWidth(),image.getHeight())/150);
            for(int y=0;y<image.getHeight();y+=step) for(int x=0;x<image.getWidth();x+=step) {
                int argb=image.getRGB(x,y); if ((argb>>>24)<100) continue;
                int r=(argb>>16)&255,g=(argb>>8)&255,b=argb&255; float[] h=Color.RGBtoHSB(r,g,b,null);
                if(h[1]<0.18 || h[2]<0.18 || h[2]>0.96) continue;
                bins[(r/32)*64+(g/32)*8+b/32]++;
            }
            int best=0; for(int i=1;i<bins.length;i++) if(bins[i]>bins[best]) best=i;
            if(bins[best]==0) return "#254b3d";
            int r=(best/64)*32+16,g=((best/8)%8)*32+16,b=(best%8)*32+16;
            String color=String.format("#%02x%02x%02x",r,g,b);
            while(contrast(color)<4.5) { r=(int)(r*.9); g=(int)(g*.9); b=(int)(b*.9); color=String.format("#%02x%02x%02x",r,g,b); }
            return color;
        } catch(Exception ex) { return "#254b3d"; }
    }
    private double contrast(String color) {
        int rgb=Integer.parseInt(color.substring(1),16); double[] c={(rgb>>16&255)/255.0,(rgb>>8&255)/255.0,(rgb&255)/255.0};
        for(int i=0;i<3;i++) c[i]=c[i]<=0.04045?c[i]/12.92:Math.pow((c[i]+0.055)/1.055,2.4);
        return 1.05/(0.2126*c[0]+0.7152*c[1]+0.0722*c[2]+0.05);
    }
}
