package com.zseconomy;

import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;

public final class EconomyListener implements Listener {

    private final ZSEconomy plugin;
    private final EconomyManager mgr;
    private final CoinManager coins;
    private final AntiDupe anti;

    public EconomyListener(ZSEconomy plugin) {
        this.plugin = plugin;
        this.mgr = plugin.manager();
        this.coins = plugin.coins();
        this.anti = plugin.antiDupe();
    }

    private boolean protect() {
        return anti.enabled() && plugin.getConfig().getBoolean("anti-dupe.protect-coins", true);
    }

    // ---------------- Sincronización de contadores ----------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (anti.enabled()) {
            anti.purge(p.getInventory(), "JOIN", p.getName());
        }
        mgr.refresh(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        mgr.refresh(p);
        mgr.forgetGui(p.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        Item drop = e.getItemDrop();
        if (anti.enabled() && coins.state(drop.getItemStack()) == CoinManager.State.FORGED) {
            anti.report("FORGED_COIN_DROP", p.getName() + " x" + drop.getItemStack().getAmount());
            if (anti.removeInvalid()) {
                drop.remove();
            }
        }
        mgr.scheduleRefresh(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getEntity();
        Item item = e.getItem();
        if (anti.enabled() && coins.state(item.getItemStack()) == CoinManager.State.FORGED) {
            e.setCancelled(true);
            anti.report("FORGED_COIN_PICKUP", p.getName() + " x" + item.getItemStack().getAmount());
            if (anti.removeInvalid()) {
                item.remove();
            }
            return;
        }
        mgr.scheduleRefresh(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        if (mgr.isGui(p, e.getInventory())) {
            e.setCancelled(true);
            return;
        }
        if (anti.enabled()) {
            boolean f1 = coins.state(e.getCurrentItem()) == CoinManager.State.FORGED;
            boolean f2 = coins.state(e.getCursor()) == CoinManager.State.FORGED;
            if (f1 || f2) {
                e.setCancelled(true);
                anti.report("FORGED_COIN_CLICK", p.getName() + " intentó mover una moneda falsa");
                if (anti.removeInvalid()) {
                    if (f1) {
                        e.setCurrentItem(null);
                    }
                    if (f2) {
                        p.setItemOnCursor(null);
                    }
                }
            }
        }
        mgr.scheduleRefresh(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        if (mgr.isGui(p, e.getInventory())) {
            e.setCancelled(true);
            return;
        }
        mgr.scheduleRefresh(p);
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        if (!anti.enabled() || !(e.getPlayer() instanceof Player)) {
            return;
        }
        anti.purge(e.getInventory(), "CONTENEDOR", e.getPlayer().getName());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getPlayer();
        mgr.closeGui(p.getUniqueId(), e.getInventory());
        mgr.scheduleRefresh(p);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        mgr.scheduleRefresh(e.getPlayer());
    }

    // ---------------- AntiDupe ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onCreative(InventoryCreativeEvent e) {
        if (!anti.enabled() || !plugin.getConfig().getBoolean("anti-dupe.block-creative", true)) {
            return;
        }
        if (!(e.getWhoClicked() instanceof Player)) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        if (p.hasPermission("zseconomy.antidupe.bypass")) {
            return;
        }
        if (coins.state(e.getCursor()) != CoinManager.State.NONE
                || coins.state(e.getCurrentItem()) != CoinManager.State.NONE) {
            e.setCancelled(true);
            anti.report("CREATIVE_COIN", p.getName() + " intentó clonar o mover monedas en creativo");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (anti.enabled() && e.getKeepInventory() && !e.getDrops().isEmpty()) {
            for (Economy eco : mgr.all()) {
                long dropped = 0;
                for (ItemStack d : e.getDrops()) {
                    if (eco.getId().equals(coins.idOf(d))) {
                        dropped += d.getAmount();
                    }
                }
                if (dropped == 0) {
                    continue;
                }
                long excess = mgr.count(p, eco) + dropped - mgr.balance(p.getUniqueId(), eco);
                if (excess <= 0) {
                    continue;
                }
                long toRemove = Math.min(excess, dropped);
                Iterator<ItemStack> it = e.getDrops().iterator();
                while (it.hasNext() && toRemove > 0) {
                    ItemStack d = it.next();
                    if (!eco.getId().equals(coins.idOf(d))) {
                        continue;
                    }
                    if (d.getAmount() <= toRemove) {
                        toRemove -= d.getAmount();
                        it.remove();
                    } else {
                        d.setAmount((int) (d.getAmount() - toRemove));
                        toRemove = 0;
                    }
                }
                anti.report("DEATH_DUPLICATION", p.getName() + " " + eco.getId() + " x" + Math.min(excess, dropped));
            }
        }
        mgr.scheduleRefresh(p);
    }

    // ---------------- Protección de las monedas ----------------

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        if (!protect()) {
            return;
        }
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (coins.state(it) != CoinManager.State.NONE) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (protect() && coins.state(e.getItemInHand()) != CoinManager.State.NONE) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        if (protect() && coins.state(e.getItem()) != CoinManager.State.NONE) {
            e.setCancelled(true);
        }
    }
}
