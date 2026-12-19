package com.zseconomy;

import org.bukkit.Material;

import java.util.List;

public final class Economy {

    private final String id;
    private final String displayName;
    private final Material material;
    private final String symbol;
    private final List<String> lore;
    private final int customModelData;
    private final List<String> aliases;

    public Economy(String id, String displayName, Material material, String symbol,
                   List<String> lore, int customModelData, List<String> aliases) {
        this.id = id;
        this.displayName = displayName;
        this.material = material;
        this.symbol = symbol;
        this.lore = lore;
        this.customModelData = customModelData;
        this.aliases = aliases;
    }

    public String getId() {
        return id;
    }

    /** Nombre ya con colores aplicados. */
    public String getDisplayName() {
        return displayName;
    }

    public Material getMaterial() {
        return material;
    }

    public String getSymbol() {
        return symbol;
    }

    public List<String> getLore() {
        return lore;
    }

    public int getCustomModelData() {
        return customModelData;
    }

    public List<String> getAliases() {
        return aliases;
    }
}
