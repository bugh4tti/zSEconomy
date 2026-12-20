package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.Material;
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
        // El último slot queda reservado para el botón de administración
        int size = Math.max(9, Math.min(54, ((n + 9) / 9) * 9));
        this.inventory = Bukkit.createInventory(this, size, plugin.messages().get("gui-title"));
        fill(p);
    }

    /** Slot del botón "Panel de administración" (solo se muestra a quien tiene zseconomy.admin). */
    public int adminSlot() {
        return inventory.getSize() - 1;
    }

    public void fill(Player p) {
        EconomyManager mgr = plugin.manager();
        int limit = adminSlot();
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, null);
        }
        int slot = 0;
        for (Economy e : mgr.all()) {
            if (slot >= limit) {
                break;
            }
            inventory.setItem(slot++, icon(e, mgr.balance(p.getUniqueId(), e)));
        }
        if (p.hasPermission("zseconomy.admin")) {
            inventory.setItem(limit, adminIcon());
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

    private ItemStack adminIcon() {
        ItemStack item = new ItemStack(Material.COMMAND_BLOCK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(plugin.messages().get("gui-admin-name"));
        meta.setLore(plugin.messages().list("gui-admin-lore"));
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
