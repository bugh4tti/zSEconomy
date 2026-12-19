package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class EconomyGui implements InventoryHolder {

    private final ZSEconomy plugin;
    private final Inventory inventory;

    public EconomyGui(ZSEconomy plugin, Player p) {
        this.plugin = plugin;
        int n = plugin.manager().all().size();
        int size = Math.max(9, Math.min(54, ((n + 8) / 9) * 9));
        this.inventory = Bukkit.createInventory(this, size, plugin.messages().get("gui-title"));
        fill(p);
    }

    public void fill(Player p) {
        EconomyManager mgr = plugin.manager();
        int slot = 0;
        for (Economy e : mgr.all()) {
            if (slot >= inventory.getSize()) {
                break;
            }
            inventory.setItem(slot++, icon(e, mgr.balance(p.getUniqueId(), e)));
        }
    }

    private ItemStack icon(Economy e, long amount) {
        ItemStack item = new ItemStack(e.getMaterial());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(e.getDisplayName());
        meta.setLore(plugin.messages().list("gui-item-lore",
                "economy", e.getDisplayName(),
                "symbol", e.getSymbol(),
                "amount", Messages.num(amount)));
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
