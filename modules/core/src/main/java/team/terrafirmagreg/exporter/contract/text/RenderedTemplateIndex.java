package team.terrafirmagreg.exporter.contract.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RenderedTemplateIndex {

    private static final Pattern WORDS = Pattern.compile("[\\p{L}\\p{N}]+");

    private final Map<String, List<RenderedTemplate>> byToken;
    private final List<RenderedTemplate> fallback;

    private RenderedTemplateIndex(Map<String, List<RenderedTemplate>> byToken, List<RenderedTemplate> fallback) {
        this.byToken = byToken;
        this.fallback = fallback;
    }

    static RenderedTemplateIndex of(List<RenderedTemplate> templates) {
        if (templates == null || templates.isEmpty()) {
            return new RenderedTemplateIndex(Map.of(), List.of());
        }
        Map<String, Integer> frequencies = new HashMap<>();
        Map<RenderedTemplate, Set<String>> tokensByTemplate = new IdentityHashMap<>();
        for (RenderedTemplate template : templates) {
            LinkedHashSet<String> tokens = tokens(template.literalSegments());
            tokensByTemplate.put(template, tokens);
            for (String token : tokens) {
                frequencies.merge(token, 1, Integer::sum);
            }
        }
        Map<String, List<RenderedTemplate>> indexed = new HashMap<>();
        List<RenderedTemplate> unindexed = new ArrayList<>();
        for (RenderedTemplate template : templates) {
            String token = selectToken(tokensByTemplate.get(template), frequencies);
            if (token == null) {
                unindexed.add(template);
            } else {
                indexed.computeIfAbsent(token, ignored -> new ArrayList<>()).add(template);
            }
        }
        Map<String, List<RenderedTemplate>> immutable = new HashMap<>();
        for (Map.Entry<String, List<RenderedTemplate>> entry : indexed.entrySet()) {
            immutable.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return new RenderedTemplateIndex(Map.copyOf(immutable), List.copyOf(unindexed));
    }

    RenderedTemplate.Result match(String input) {
        if (input == null || input.isEmpty()) {
            return null;
        }
        RenderedTemplate.Result best = null;
        boolean ambiguous = false;
        for (RenderedTemplate template : candidates(input)) {
            RenderedTemplate.Result result = template.match(input);
            if (result == null) {
                continue;
            }
            if (best == null) {
                best = result;
                ambiguous = false;
                continue;
            }
            int comparison = specificityCompare(result, best);
            if (comparison > 0) {
                best = result;
                ambiguous = false;
            } else if (comparison == 0) {
                ambiguous = true;
            }
        }
        return ambiguous ? null : best;
    }

    private List<RenderedTemplate> candidates(String input) {
        List<RenderedTemplate> out = new ArrayList<>();
        Set<RenderedTemplate> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (String token : tokens(input)) {
            for (RenderedTemplate template : byToken.getOrDefault(token, List.of())) {
                if (seen.add(template)) {
                    out.add(template);
                }
            }
        }
        for (RenderedTemplate template : fallback) {
            if (seen.add(template)) {
                out.add(template);
            }
        }
        return out;
    }

    private static int specificityCompare(RenderedTemplate.Result left, RenderedTemplate.Result right) {
        int literals = Integer.compare(left.literalChars(), right.literalChars());
        if (literals != 0) {
            return literals;
        }
        return Integer.compare(right.capturedChars(), left.capturedChars());
    }

    private static String selectToken(Set<String> tokens, Map<String, Integer> frequencies) {
        String best = null;
        for (String token : tokens) {
            if (best == null) {
                best = token;
                continue;
            }
            int frequency = Integer.compare(frequencies.getOrDefault(token, 0), frequencies.getOrDefault(best, 0));
            if (frequency < 0
                    || frequency == 0 && token.length() > best.length()
                    || frequency == 0 && token.length() == best.length() && token.compareTo(best) < 0) {
                best = token;
            }
        }
        return best;
    }

    private static LinkedHashSet<String> tokens(List<RenderedTemplate.LiteralSegment> parts) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (RenderedTemplate.LiteralSegment part : parts) {
            Matcher matcher = WORDS.matcher(part.text());
            while (matcher.find()) {
                boolean openStart = matcher.start() == 0 && part.startOpen();
                boolean openEnd = matcher.end() == part.text().length() && part.endOpen();
                if (!openStart && !openEnd) {
                    out.add(matcher.group());
                }
            }
        }
        return out;
    }

    private static LinkedHashSet<String> tokens(String input) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher matcher = WORDS.matcher(input);
        while (matcher.find()) {
            out.add(matcher.group());
        }
        return out;
    }
}
