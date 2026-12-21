package team.terrafirmagreg.exporter.data.recipe.capture;

import java.util.List;
import team.terrafirmagreg.exporter.contract.text.DumpText;

public record CardWidget(
        int x,
        int y,
        int w,
        int h,
        String role,
        Interaction interaction,
        String text,
        String texture,
        Integer u,
        Integer v,
        Integer regionW,
        Integer regionH,
        Integer time,
        Boolean horizontal,
        Boolean endToStart,
        Boolean fullToEmpty,
        Integer textureW,
        Integer textureH,
        DumpText component,
        Integer color,
        Boolean shadow,
        List<DumpText> tooltipComponents) {
    public CardWidget {
        tooltipComponents = tooltipComponents == null ? List.of() : List.copyOf(tooltipComponents);
    }

    public CardWidget(int x, int y, int w, int h, String role, Interaction interaction) {
        this(
                x,
                y,
                w,
                h,
                role,
                interaction,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    public static CardWidget tip(int x, int y, int w, int h, List<DumpText> components) {
        return new CardWidget(
                x,
                y,
                w,
                h,
                "widget",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                components);
    }

    public static CardWidget textAt(
            int x, int y, int w, int h, DumpText component, String plain, int color, boolean shadow) {
        return new CardWidget(
                x, y, w, h, "text", null, plain, null, null, null, null, null, null, null, null, null, null, null,
                component, color, shadow, null);
    }

    public static CardWidget paragraph(
            int x, int y, int w, int h, DumpText component, String plain, int color, boolean shadow) {
        return new CardWidget(
                x,
                y,
                w,
                h,
                "paragraph",
                null,
                plain,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                component,
                color,
                shadow,
                null);
    }

    public static CardWidget text(
            int x,
            int y,
            int w,
            int h,
            String plain,
            DumpText component,
            Integer color,
            Boolean shadow,
            List<DumpText> tooltipComponents) {
        return new CardWidget(
                x,
                y,
                w,
                h,
                "text",
                null,
                plain,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                component,
                color,
                shadow,
                tooltipComponents);
    }

    public static CardWidget texture(
            int x,
            int y,
            int w,
            int h,
            String texture,
            Integer u,
            Integer v,
            Integer regionW,
            Integer regionH,
            Integer time,
            Boolean horizontal,
            Boolean endToStart,
            Boolean fullToEmpty,
            Integer textureW,
            Integer textureH,
            List<DumpText> tooltipComponents) {
        return new CardWidget(
                x,
                y,
                w,
                h,
                time == null ? "texture" : "animated",
                null,
                null,
                texture,
                u,
                v,
                regionW,
                regionH,
                time,
                horizontal,
                endToStart,
                fullToEmpty,
                textureW,
                textureH,
                null,
                null,
                null,
                tooltipComponents);
    }

    public CardWidget withInteraction(Interaction interaction) {
        return new CardWidget(
                x,
                y,
                w,
                h,
                role,
                interaction,
                text,
                texture,
                u,
                v,
                regionW,
                regionH,
                time,
                horizontal,
                endToStart,
                fullToEmpty,
                textureW,
                textureH,
                component,
                color,
                shadow,
                tooltipComponents);
    }
}
