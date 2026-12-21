package team.terrafirmagreg.exporter.contract.text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class RenderedKeys {

    private static final Pattern FORMAT_CODES = Pattern.compile("[§&]x(?:[§&][0-9a-fA-F]){6}|[§&][0-9a-fk-orA-FK-OR]");
    private static final int MIN_ARGUMENT_KEY_LENGTH = 4;

    private final Map<String, String> keys;
    private final Map<String, String> argumentKeys;
    private final RenderedTemplateIndex templates;

    private RenderedKeys(Map<String, String> keys, Map<String, String> argumentKeys, RenderedTemplateIndex templates) {
        this.keys = keys;
        this.argumentKeys = argumentKeys;
        this.templates = templates;
    }

    public static RenderedKeys of(Map<String, String> storage) {
        if (storage == null || storage.isEmpty()) {
            return new RenderedKeys(Map.of(), Map.of(), RenderedTemplateIndex.of(List.of()));
        }
        Map<String, String> out = new HashMap<>(storage.size());
        Set<String> ambiguous = new HashSet<>();
        Map<String, String> argumentOut = new HashMap<>(storage.size());
        Set<String> ambiguousArguments = new HashSet<>();
        List<RenderedTemplate> templates = new ArrayList<>();
        for (Map.Entry<String, String> entry : storage.entrySet()) {
            String key = entry.getKey();
            String normalized = normalize(entry.getValue());
            if (key == null || key.isEmpty() || normalized.isEmpty()) {
                continue;
            }
            putExact(out, ambiguous, normalized, key);
            if (RenderedTemplate.looksParametric(normalized)) {
                RenderedTemplate template = RenderedTemplate.compile(key, normalized);
                if (template != null) {
                    templates.add(template);
                }
            } else {
                putExact(argumentOut, ambiguousArguments, normalized, key);
            }
        }
        return new RenderedKeys(
                Map.copyOf(out), Map.copyOf(argumentOut), RenderedTemplateIndex.of(List.copyOf(templates)));
    }

    public String keyFor(String rendered) {
        String normalized = normalize(rendered);
        return normalized.isEmpty() ? null : keys.get(normalized);
    }

    RenderedMatch matchFor(String rendered) {
        String normalized = normalize(rendered);
        if (normalized.isEmpty()) {
            return null;
        }
        String exact = keys.get(normalized);
        if (exact != null) {
            return new RenderedMatch(exact, List.of());
        }
        RenderedTemplate.Result result = templates.match(normalized);
        if (result == null) {
            return null;
        }
        List<RenderedArgument> with = new ArrayList<>(result.arguments().size());
        for (String argument : result.arguments()) {
            String normalizedArgument = normalize(argument);
            with.add(new RenderedArgument(
                    argument,
                    normalizedArgument.length() >= MIN_ARGUMENT_KEY_LENGTH
                            ? argumentKeys.get(normalizedArgument)
                            : null));
        }
        return new RenderedMatch(result.key(), with);
    }

    public DumpText translationFor(String rendered) {
        RenderedMatch match = matchFor(rendered);
        if (match == null) {
            return null;
        }
        if (match.with().isEmpty()) {
            return DumpText.translate(match.key());
        }
        List<DumpText> with = new ArrayList<>(match.with().size());
        for (RenderedArgument argument : match.with()) {
            with.add(
                    argument.translate() != null
                            ? DumpText.translate(argument.translate())
                            : DumpText.text(argument.text()));
        }
        return DumpText.translate(match.key(), with);
    }

    private static void putExact(Map<String, String> out, Set<String> ambiguous, String normalized, String key) {
        if (ambiguous.contains(normalized)) {
            return;
        }
        String prev = out.put(normalized, key);
        if (prev != null && !prev.equals(key)) {
            out.remove(normalized);
            ambiguous.add(normalized);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : FORMAT_CODES.matcher(value).replaceAll("").trim();
    }
}
