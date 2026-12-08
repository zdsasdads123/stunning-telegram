package ru.lunarix.jackpack.item;

import java.util.Locale;
import org.bukkit.Material;

/**
 * An item reference from recipes.yml or /jetpack give:
 * a vanilla material ({@code IRON_BLOCK}), {@code component:<id>} or {@code jetpack:<tier>}.
 */
public record ItemRef(Kind kind, String id, Material material) {

    public enum Kind { VANILLA, JETPACK, COMPONENT }

    private static final String JETPACK_PREFIX = "jetpack:";
    private static final String COMPONENT_PREFIX = "component:";

    public static ItemRef jetpack(String tier) {
        return new ItemRef(Kind.JETPACK, tier, null);
    }

    public static ItemRef component(String id) {
        return new ItemRef(Kind.COMPONENT, id, null);
    }

    public static ItemRef parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("предмет не указан");
        }
        String value = raw.trim();
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith(JETPACK_PREFIX)) {
            return jetpack(lower.substring(JETPACK_PREFIX.length()));
        }
        if (lower.startsWith(COMPONENT_PREFIX)) {
            return component(lower.substring(COMPONENT_PREFIX.length()));
        }
        Material material = Material.matchMaterial(value);
        if (material == null || material.isAir() || !material.isItem()) {
            throw new IllegalArgumentException("неизвестный предмет '" + raw + "'");
        }
        return new ItemRef(Kind.VANILLA, material.getKey().getKey(), material);
    }

    public boolean isCustom() {
        return kind != Kind.VANILLA;
    }

    @Override
    public String toString() {
        return switch (kind) {
            case VANILLA -> material.name();
            case JETPACK -> JETPACK_PREFIX + id;
            case COMPONENT -> COMPONENT_PREFIX + id;
        };
    }
}
