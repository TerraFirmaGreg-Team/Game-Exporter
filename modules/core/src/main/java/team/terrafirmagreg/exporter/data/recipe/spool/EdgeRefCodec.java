package team.terrafirmagreg.exporter.data.recipe.spool;

import team.terrafirmagreg.exporter.contract.id.EntryKind;
import team.terrafirmagreg.exporter.contract.ref.ReferenceKind;
import team.terrafirmagreg.exporter.contract.ref.TaggedReference;

public final class EdgeRefCodec {
    private EdgeRefCodec() {}

    public static String encode(TaggedReference ref) {
        char code =
                switch (ref.kind()) {
                    case ITEM -> 'i';
                    case BLOCK -> 'b';
                    case FLUID -> 'f';
                    case ENTITY -> 'e';
                    case ITEM_TAG -> 'I';
                    case BLOCK_TAG -> 'B';
                    case FLUID_TAG -> 'F';
                    case ENTITY_TAG -> 'E';
                    default -> '?';
                };
        return code + ":" + ref.id().id();
    }

    public static ReferenceKind kindOf(String encoded) {
        if (encoded == null || encoded.length() < 2 || encoded.charAt(1) != ':') {
            return null;
        }
        return switch (encoded.charAt(0)) {
            case 'i' -> ReferenceKind.ITEM;
            case 'b' -> ReferenceKind.BLOCK;
            case 'f' -> ReferenceKind.FLUID;
            case 'e' -> ReferenceKind.ENTITY;
            case 'I' -> ReferenceKind.ITEM_TAG;
            case 'B' -> ReferenceKind.BLOCK_TAG;
            case 'F' -> ReferenceKind.FLUID_TAG;
            case 'E' -> ReferenceKind.ENTITY_TAG;
            default -> null;
        };
    }

    public static String idOf(String encoded) {
        if (encoded == null || encoded.length() < 2 || encoded.charAt(1) != ':') {
            return null;
        }
        return encoded.substring(2);
    }

    public static EntryKind entryKind(ReferenceKind kind) {
        return kind == null ? EntryKind.ITEM : kind.entryKind();
    }
}
