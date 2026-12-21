package team.terrafirmagreg.exporter.contract.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RenderedTemplate {

    private static final int MIN_LITERAL_CHARS = 6;
    private static final int INTEGER_TYPES = 1;
    private static final int LONG_TYPES = 2;
    private static final int DOUBLE_TYPES = 4;
    private static final int ANY_TYPES = INTEGER_TYPES | LONG_TYPES | DOUBLE_TYPES;
    private static final Pattern PARAMETER_START =
            Pattern.compile("%(?:\\d+\\$)?[-#+ 0,(<]*\\d*(?:\\.\\d+)?[a-mo-zA-MO-Z]");

    private final String key;
    private final Pattern pattern;
    private final List<Integer> argumentIndexes;
    private final int maxArgumentIndex;
    private final int literalChars;
    private final List<LiteralSegment> literalSegments;

    private RenderedTemplate(
            String key,
            Pattern pattern,
            List<Integer> argumentIndexes,
            int maxArgumentIndex,
            int literalChars,
            List<LiteralSegment> literalSegments) {
        this.key = key;
        this.pattern = pattern;
        this.argumentIndexes = argumentIndexes;
        this.maxArgumentIndex = maxArgumentIndex;
        this.literalChars = literalChars;
        this.literalSegments = literalSegments;
    }

    record Result(String key, List<String> arguments, int literalChars, int capturedChars) {}

    record LiteralSegment(String text, boolean startOpen, boolean endOpen) {}

    static boolean looksParametric(String template) {
        return template != null && PARAMETER_START.matcher(template).find();
    }

    static RenderedTemplate compile(String key, String template) {
        if (key == null || key.isEmpty() || template == null || template.isEmpty()) {
            return null;
        }
        ParseResult parsed = parse(template);
        if (parsed.captures().isEmpty() || parsed.literalChars() < MIN_LITERAL_CHARS) {
            return null;
        }
        List<Integer> argumentIndexes = new ArrayList<>(parsed.captures().size());
        for (FormatToken capture : parsed.captures()) {
            argumentIndexes.add(capture.argumentIndex());
        }
        Set<Integer> uniqueIndexes = new HashSet<>(argumentIndexes);
        int maxIndex = -1;
        for (int index : argumentIndexes) {
            maxIndex = Math.max(maxIndex, index);
        }
        if (maxIndex < 0 || uniqueIndexes.size() != (long) maxIndex + 1L) {
            return null;
        }
        if (!validFormat(template, parsed, maxIndex) || !invertibleAdjacentCaptures(parsed.captures())) {
            return null;
        }
        BuiltPattern built = buildPattern(parsed.parts());
        return new RenderedTemplate(
                key,
                Pattern.compile(built.regex(), Pattern.DOTALL),
                List.copyOf(argumentIndexes),
                maxIndex,
                parsed.literalChars(),
                List.copyOf(built.literalSegments()));
    }

    Result match(String input) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.matches()) {
            return null;
        }
        String[] arguments = new String[maxArgumentIndex + 1];
        int capturedChars = 0;
        for (int group = 0; group < argumentIndexes.size(); group++) {
            String captured = matcher.group(group + 1);
            if (captured == null || captured.isEmpty()) {
                return null;
            }
            capturedChars += captured.length();
            int index = argumentIndexes.get(group);
            String previous = arguments[index];
            if (previous != null && !previous.equals(captured)) {
                return null;
            }
            arguments[index] = captured;
        }
        List<String> ordered = new ArrayList<>(arguments.length);
        for (String argument : arguments) {
            if (argument == null) {
                return null;
            }
            ordered.add(argument);
        }
        return new Result(key, List.copyOf(ordered), literalChars, capturedChars);
    }

    List<LiteralSegment> literalSegments() {
        return literalSegments;
    }

    private static ParseResult parse(String template) {
        List<Part> parts = new ArrayList<>();
        List<FormatToken> captures = new ArrayList<>();
        List<FormatToken> specifiers = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int literalChars = 0;
        int nextImplicit = 0;
        int lastIndex = -1;
        boolean overflowingInteger = false;
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (c != '%') {
                literal.append(c);
                literalChars++;
                i++;
                continue;
            }
            FormatToken token = formatToken(template, i, nextImplicit, lastIndex);
            if (token == null) {
                literal.append('%');
                literalChars++;
                i++;
                continue;
            }
            specifiers.add(token);
            overflowingInteger |= token.overflowingInteger();
            if (!token.captures()) {
                literal.append(token.literal());
                literalChars++;
                i = token.end();
                continue;
            }
            flushPart(parts, literal);
            parts.add(Part.capture(token));
            captures.add(token);
            lastIndex = token.argumentIndex();
            if (token.consumesImplicit()) {
                nextImplicit++;
            }
            i = token.end();
        }
        flushPart(parts, literal);
        return new ParseResult(
                List.copyOf(parts), List.copyOf(captures), List.copyOf(specifiers), literalChars, overflowingInteger);
    }

    private static void flushPart(List<Part> parts, StringBuilder literal) {
        if (!literal.isEmpty()) {
            parts.add(Part.literal(literal.toString()));
            literal.setLength(0);
        }
    }

    private static boolean validFormat(String template, ParseResult parsed, int maxArgumentIndex) {
        if (parsed.overflowingInteger()) {
            return false;
        }
        int[] constraints = new int[maxArgumentIndex + 1];
        Arrays.fill(constraints, ANY_TYPES);
        for (FormatToken capture : parsed.captures()) {
            constraints[capture.argumentIndex()] &= conversionTypes(capture.conversion());
            if (constraints[capture.argumentIndex()] == 0) {
                return false;
            }
        }
        Object[] arguments = new Object[maxArgumentIndex + 1];
        for (int i = 0; i < arguments.length; i++) {
            arguments[i] = probeArgument(constraints[i]);
        }
        try {
            String.format(Locale.ROOT, probeTemplate(template, parsed.specifiers()), arguments);
            return true;
        } catch (IllegalFormatException e) {
            return false;
        }
    }

    private static Object probeArgument(int types) {
        if ((types & INTEGER_TYPES) != 0) {
            return 65;
        }
        if ((types & LONG_TYPES) != 0) {
            return 1L;
        }
        return 1.25d;
    }

    private static int conversionTypes(char conversion) {
        return switch (Character.toLowerCase(conversion)) {
            case 'd', 'o', 'x' -> INTEGER_TYPES | LONG_TYPES;
            case 'c' -> INTEGER_TYPES;
            case 'a', 'e', 'f', 'g' -> DOUBLE_TYPES;
            case 't' -> LONG_TYPES;
            default -> ANY_TYPES;
        };
    }

    private static String probeTemplate(String template, List<FormatToken> specifiers) {
        StringBuilder out = new StringBuilder(template.length());
        int cursor = 0;
        for (FormatToken token : specifiers) {
            out.append(template, cursor, token.start());
            appendProbeToken(out, template, token);
            cursor = token.end();
        }
        out.append(template, cursor, template.length());
        return out.toString();
    }

    private static void appendProbeToken(StringBuilder out, String template, FormatToken token) {
        int position = token.start();
        if (token.widthStart() >= 0) {
            out.append(template, position, token.widthStart()).append('2');
            position = token.widthEnd();
        }
        if (token.precisionStart() >= 0) {
            out.append(template, position, token.precisionStart()).append('2');
            position = token.precisionEnd();
        }
        out.append(template, position, token.end());
    }

    private static boolean invertibleAdjacentCaptures(List<FormatToken> captures) {
        for (int i = 0; i + 1 < captures.size(); i++) {
            FormatToken left = captures.get(i);
            FormatToken right = captures.get(i + 1);
            if (left.end() != right.start()) {
                continue;
            }
            CaptureShape leftShape = captureShape(left.conversion());
            CaptureShape rightShape = captureShape(right.conversion());
            if (leftShape != CaptureShape.FIXED && rightShape != CaptureShape.FIXED) {
                return false;
            }
        }
        return true;
    }

    private static BuiltPattern buildPattern(List<Part> parts) {
        StringBuilder regex = new StringBuilder("\\A");
        List<LiteralSegment> literalSegments = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            if (part.capture() != null) {
                regex.append(capturePattern(part.capture().conversion()));
                continue;
            }
            boolean startOpen = i > 0 && parts.get(i - 1).capture() != null;
            boolean endOpen = i + 1 < parts.size() && parts.get(i + 1).capture() != null;
            regex.append(Pattern.quote(part.literal()));
            literalSegments.add(new LiteralSegment(part.literal(), startOpen, endOpen));
        }
        return new BuiltPattern(regex.append("\\z").toString(), List.copyOf(literalSegments));
    }

    private static CaptureShape captureShape(char conversion) {
        char lower = Character.toLowerCase(conversion);
        if (lower == 'c') {
            return CaptureShape.FIXED;
        }
        if ("abdefghox".indexOf(lower) >= 0) {
            return CaptureShape.TYPED;
        }
        return CaptureShape.UNBOUNDED;
    }

    private static String capturePattern(char conversion) {
        return "(" + captureBody(conversion) + ")";
    }

    private static String captureBody(char conversion) {
        char lower = Character.toLowerCase(conversion);
        if (lower == 'b') {
            return conversion == 'B' ? "(?:TRUE|FALSE)" : "(?:true|false)";
        }
        if (lower == 'h') {
            return conversion == 'H' ? "[0-9A-F]+" : "[0-9a-f]+";
        }
        if (lower == 'x') {
            return conversion == 'X' ? "[+-]?[0-9A-F]+" : "[+-]?[0-9a-f]+";
        }
        return switch (lower) {
            case 'd' -> "[+-]?(?:[0-9]{1,3}(?:[, ][0-9]{3})+|[0-9]+)";
            case 'o' -> "[+-]?[0-7]+";
            case 'e', 'g', 'a' ->
                "[+-]?(?:NaN|Infinity|(?:[0-9]{1,3}(?:[, ][0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?(?:[eEpP][+-]?[0-9]+)?)";
            case 'f' -> "[+-]?(?:NaN|Infinity|(?:[0-9]{1,3}(?:[, ][0-9]{3})+|[0-9]+)(?:\\.[0-9]+)?)";
            case 'c' -> ".";
            default -> ".+?";
        };
    }

    private static FormatToken formatToken(String template, int percent, int nextImplicit, int lastIndex) {
        int i = percent + 1;
        if (i >= template.length()) {
            return null;
        }
        char first = template.charAt(i);
        if (first == '%') {
            return FormatToken.literal(percent, i + 1, '%');
        }
        if (first == 'n') {
            return FormatToken.literal(percent, i + 1, '\n');
        }
        int digitsStart = i;
        while (i < template.length() && Character.isDigit(template.charAt(i))) {
            i++;
        }
        int explicitIndex = -1;
        if (i > digitsStart && i < template.length() && template.charAt(i) == '$') {
            try {
                explicitIndex = Integer.parseInt(template.substring(digitsStart, i)) - 1;
            } catch (NumberFormatException e) {
                return null;
            }
            if (explicitIndex < 0) {
                return null;
            }
            i++;
        } else {
            i = digitsStart;
        }
        boolean reuseLast = false;
        while (i < template.length() && isFlag(template.charAt(i))) {
            reuseLast |= template.charAt(i) == '<';
            i++;
        }
        int widthStart = -1;
        int widthEnd = -1;
        if (i < template.length() && Character.isDigit(template.charAt(i))) {
            widthStart = i;
            while (i < template.length() && Character.isDigit(template.charAt(i))) {
                i++;
            }
            widthEnd = i;
        }
        int precisionStart = -1;
        int precisionEnd = -1;
        if (i < template.length() && template.charAt(i) == '.') {
            i++;
            precisionStart = i;
            while (i < template.length() && Character.isDigit(template.charAt(i))) {
                i++;
            }
            precisionEnd = i;
            if (i == precisionStart) {
                return null;
            }
        }
        if (i >= template.length() || !Character.isLetter(template.charAt(i))) {
            return null;
        }
        char conversion = template.charAt(i++);
        if (conversion == 'n' || conversion == 'N' || conversion == '%') {
            return null;
        }
        if ((conversion == 't' || conversion == 'T')
                && (i >= template.length() || !Character.isLetter(template.charAt(i)))) {
            return null;
        }
        if (conversion == 't' || conversion == 'T') {
            i++;
        }
        int argumentIndex;
        boolean consumesImplicit = false;
        if (reuseLast) {
            if (lastIndex < 0) {
                return null;
            }
            argumentIndex = lastIndex;
        } else if (explicitIndex >= 0) {
            argumentIndex = explicitIndex;
        } else {
            argumentIndex = nextImplicit;
            consumesImplicit = true;
        }
        boolean overflowingInteger = overflowsInteger(template, widthStart, widthEnd)
                || overflowsInteger(template, precisionStart, precisionEnd);
        return new FormatToken(
                percent,
                i,
                true,
                conversion,
                argumentIndex,
                consumesImplicit,
                '\0',
                widthStart,
                widthEnd,
                precisionStart,
                precisionEnd,
                overflowingInteger);
    }

    private static boolean overflowsInteger(String template, int start, int end) {
        if (start < 0) {
            return false;
        }
        int digits = end - start;
        if (digits > 10) {
            return true;
        }
        return digits == 10 && Long.parseLong(template.substring(start, end)) > Integer.MAX_VALUE;
    }

    private static boolean isFlag(char c) {
        return c == '-' || c == '#' || c == '+' || c == ' ' || c == '0' || c == ',' || c == '(' || c == '<';
    }

    private enum CaptureShape {
        UNBOUNDED,
        TYPED,
        FIXED
    }

    private record Part(String literal, FormatToken capture) {
        static Part literal(String literal) {
            return new Part(literal, null);
        }

        static Part capture(FormatToken capture) {
            return new Part(null, capture);
        }
    }

    private record ParseResult(
            List<Part> parts,
            List<FormatToken> captures,
            List<FormatToken> specifiers,
            int literalChars,
            boolean overflowingInteger) {}

    private record BuiltPattern(String regex, List<LiteralSegment> literalSegments) {}

    private record FormatToken(
            int start,
            int end,
            boolean captures,
            char conversion,
            int argumentIndex,
            boolean consumesImplicit,
            char literal,
            int widthStart,
            int widthEnd,
            int precisionStart,
            int precisionEnd,
            boolean overflowingInteger) {
        static FormatToken literal(int start, int end, char literal) {
            return new FormatToken(start, end, false, '\0', -1, false, literal, -1, -1, -1, -1, false);
        }
    }
}
