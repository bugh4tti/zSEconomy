package com.zseconomy;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class AdminListener implements Listener {

    private final ZSEconomy plugin;

    public AdminListener(ZSEconomy plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();

        // Botón "Panel de administración" dentro del menú normal de economías
        EconomyGui gui = plugin.manager().gui(p);
        if (gui != null && gui.getInventory().equals(e.getInventory())) {
            e.setCancelled(true);
            if (e.getRawSlot() == gui.adminSlot() && p.hasPermission("zseconomy.admin")) {
                plugin.adminGui().openListLater(p);
            }
            return;
        }

        plugin.adminGui().handleClick(p, e);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        if (plugin.adminGui().isMenu(p, e.getInventory())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player) {
            plugin.adminGui().closed(e.getPlayer().getUniqueId(), e.getInventory());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.adminGui().forget(e.getPlayer().getUniqueId());
    }

    /** Captura lo que el admin escribe cuando el panel le pide un texto. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (plugin.adminGui().hasPrompt(p.getUniqueId())) {
            e.setCancelled(true);
            plugin.adminGui().handleChat(p, e.getMessage());
        }
    }

    /**
     * Protección extra: una moneda no se puede "usar" como ítem (lanzar, tirar, etc.).
     * Interactuar con bloques y con aldeanos sigue funcionando.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getItem() == null) {
            return;
        }
        if (!plugin.antiDupe().enabled()
                || !plugin.getConfig().getBoolean("anti-dupe.protect-coins", true)) {
            return;
        }
        if (plugin.coins().state(e.getItem()) != CoinManager.State.NONE) {
            e.setUseItemInHand(Event.Result.DENY);
        }
    }
}
