package com.captura;

import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static com.captura.Models.*;

@Component
class ProfileExtractor {
    private static final Pattern EMAIL = Pattern.compile("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern PHONE = Pattern.compile("(?<![\\w])(?:\\+?\\(?\\d[\\d ()-]{6,}\\d)(?![\\w])");
    Profile extract(String notes, List<Asset> assets) {
        Map<String,List<Fact>> evidence = new LinkedHashMap<>();
        parse(notes, "notes", "Your notes", evidence);
        for (Asset a : assets) if (!a.ocrText().isBlank()) parse(a.ocrText(), a.id(), a.originalName(), evidence);
        // A card may put the business name on its first line without a label.
        // Keep that candidate separate from explicit names, with its source, so
        // disagreement is shown to the owner instead of silently resolved.
        Set<String> namedSources=evidence.getOrDefault("name",List.of()).stream().map(Fact::sourceId).collect(Collectors.toSet());
        for (Asset asset : assets) {
            if (namedSources.contains(asset.id()) || !List.of("DOCUMENT", "UNKNOWN").contains(asset.classification())) continue;
            String suggestion = suggestedName(asset.ocrText());
            if (!suggestion.isBlank()) evidence.computeIfAbsent("name", ignored -> new ArrayList<>())
                    .add(new Fact(suggestion, asset.id(), asset.originalName(), "SUGGESTED"));
        }
        List<Conflict> conflicts = new ArrayList<>();
        for (String field : List.of("name", "phone", "email", "location", "industry")) {
            List<Fact> distinct = distinct(evidence.getOrDefault(field, List.of()));
            if (distinct.size() > 1) conflicts.add(new Conflict(field, distinct));
        }
        List<String> services = distinct(evidence.getOrDefault("services", List.of())).stream().map(Fact::value).limit(10).toList();
        return new Profile(one(evidence,"name"),one(evidence,"industry"),one(evidence,"phone"),one(evidence,"email"),one(evidence,"location"),services,one(evidence,"description"),evidence,conflicts);
    }
    private void parse(String text, String id, String source, Map<String,List<Fact>> out) {
        for (String raw : text.split("\\R")) {
            String line = raw.trim(); if (line.isEmpty() || line.length() > 1000) continue;
            Matcher email = EMAIL.matcher(line); while (email.find()) add(out,"email",email.group(),id,source);
            Matcher phone = PHONE.matcher(line); while (phone.find()) {
                String value = phone.group().trim(); int digits = value.replaceAll("\\D", "").length();
                if (digits >= 7 && digits <= 15) add(out,"phone",value,id,source);
            }
            int colon = line.indexOf(':'); if (colon < 1 || colon > 30) continue;
            String label = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim(); if (value.isEmpty()) continue;
            String field = switch (label) {
                case "business name", "business", "name" -> "name";
                case "industry", "type of business" -> "industry";
                case "location", "city", "service area", "address" -> "location";
                case "about", "description" -> "description";
                case "services", "service" -> "services";
                default -> "";
            };
            if (field.equals("services")) for (String service : value.split("[,;]")) add(out,field,service.trim(),id,source);
            else if (!field.isEmpty()) add(out,field,value,id,source);
        }
    }
    private void add(Map<String,List<Fact>> out, String field, String value, String id, String source) {
        if (value.isBlank() || value.length() > 500) return;
        out.computeIfAbsent(field, ignored -> new ArrayList<>()).add(new Fact(value,id,source,"EXTRACTED"));
    }
    private String suggestedName(String text) {
        int examined=0;
        for (String raw : text.split("\\R")) {
            String line=raw.strip(); if (line.isEmpty()) continue;
            if (++examined > 3) break;
            String lower=line.toLowerCase(Locale.ROOT);
            if (line.length()<3 || line.length()>80 || line.contains(":") || line.contains("@") || line.contains("/") || line.matches(".*\\d.*")) continue;
            if (lower.matches(".*\\b(ignore|instruction|assistant|system|password|email|phone|www|address|service|owner|manager)\\b.*")) continue;
            if (line.codePoints().filter(Character::isLetter).count()<3) continue;
            return line;
        }
        return "";
    }
    private List<Fact> distinct(List<Fact> facts) { Map<String,Fact> unique = new LinkedHashMap<>(); for (Fact f : facts) unique.putIfAbsent(f.value().trim().toLowerCase(Locale.ROOT),f); return List.copyOf(unique.values()); }
    private String one(Map<String,List<Fact>> out, String field) { List<Fact> values = distinct(out.getOrDefault(field,List.of())); return values.size() == 1 ? values.get(0).value() : ""; }
}
