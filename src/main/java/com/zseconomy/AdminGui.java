package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Panel de administración: listar, crear y editar economías desde el juego.
 * Todo cambio se guarda en economies.yml y recarga las economías al instante.
 */
public final class AdminGui {

    public enum Type { LIST, EDIT }

    public static final class Menu implements InventoryHolder {
        private final Type type;
        private final String id;
        private final int page;
        private Inventory inventory;

        private Menu(Type type, String id, int page) {
            this.type = type;
            this.id = id;
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Prompt {
        private final Consumer<String> handler;
        private final Runnable onCancel;

        private Prompt(Consumer<String> handler, Runnable onCancel) {
            this.handler = handler;
            this.onCancel = onCancel;
        }
    }

    private static final class HandItem {
        private final Material material;
        private final int cmd;

        private HandItem(Material material, int cmd) {
            this.material = material;
            this.cmd = cmd;
        }
    }

    private final ZSEconomy plugin;
    private final Map<UUID, Menu> open = new HashMap<>();
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();

    public AdminGui(ZSEconomy plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    private EconomyConfig cfg() {
        return plugin.economyConfig();
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private static String c(String s) {
        return Messages.color(s);
    }

    private ItemStack button(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.setDisplayName(c(name));
        List<String> l = new ArrayList<>();
        for (String s : lore) {
            l.add(c(s));
        }
        meta.setLore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack pane() {
        return button(Material.GRAY_STAINED_GLASS_PANE, " ");
    }

    private void show(Player p, Menu menu) {
        p.openInventory(menu.inventory);
        open.put(p.getUniqueId(), menu);
    }

    private Material materialOf(ConfigurationSection s) {
        Material mat = Material.matchMaterial(s.getString("material", ""));
        if (mat == null || mat == Material.AIR || !mat.isItem()) {
            return Material.BARRIER;
        }
        return mat;
    }

    private List<String> loreOf(ConfigurationSection s) {
        if (s != null && s.isList("lore")) {
            return new ArrayList<>(s.getStringList("lore"));
        }
        return new ArrayList<>(cfg().defaultLore());
    }

    // ------------------------------------------------------------------
    // Menús
    // ------------------------------------------------------------------

    public void openListLater(Player p) {
        later(() -> openList(p, 0));
    }

    public void openList(Player p, int page) {
        List<String> ids = cfg().ids();
        int pages = Math.max(1, (ids.size() + 44) / 45);
        int pg = Math.max(0, Math.min(page, pages - 1));

        Menu menu = new Menu(Type.LIST, null, pg);
        Inventory inv = Bukkit.createInventory(menu, 54, c("&8Admin » Economías (" + (pg + 1) + "/" + pages + ")"));
        menu.inventory = inv;

        int from = pg * 45;
        for (int i = 0; i < 45 && from + i < ids.size(); i++) {
            inv.setItem(i, economyIcon(ids.get(from + i), false));
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane());
        }
        if (pg > 0) {
            inv.setItem(45, button(Material.ARROW, "&ePágina anterior"));
        }
        if (pg < pages - 1) {
            inv.setItem(53, button(Material.ARROW, "&ePágina siguiente"));
        }
        inv.setItem(47, button(Material.BARRIER, "&cVolver", "&7Regresa al menú de economías"));
        inv.setItem(49, button(Material.EMERALD_BLOCK, "&a&lCrear economía",
                "&7Sostén en la mano el ítem de", "&7la nueva economía y haz clic."));
        show(p, menu);
    }

    private ItemStack economyIcon(String id, boolean detailed) {
        ConfigurationSection s = cfg().read(id);
        if (s == null) {
            return button(Material.BARRIER, "&c" + id, "&7No se pudo leer esta economía");
        }
        Material mat = materialOf(s);
        boolean enabled = s.getBoolean("enabled", true);
        List<String> lore = new ArrayList<>();
        lore.add("&8ID: &f" + id);
        lore.add("&7Estado: " + (enabled ? "&aActivada" : "&cDesactivada"));
        lore.add("&7Símbolo: &f" + s.getString("symbol", ""));
        if (detailed) {
            int cmd = s.getInt("custom-model-data", 0);
            lore.add("&7Material: &f" + mat.name() + (cmd > 0 ? " &8(CMD " + cmd + ")" : ""));
            List<String> al = s.getStringList("aliases");
            lore.add("&7Aliases: &f" + (al.isEmpty() ? "ninguno" : String.join(", ", al)));
            lore.add("&7Lore: &f" + (s.isList("lore") ? s.getStringList("lore").size() + " línea(s) propias" : "por defecto"));
        } else {
            lore.add("");
            lore.add("&eClic para editar");
        }
        return button(mat, s.getString("display-name", id), lore.toArray(new String[0]));
    }

    public void openEditor(Player p, String id) {
        ConfigurationSection s = cfg().read(id);
        if (s == null) {
            openList(p, 0);
            return;
        }
        Menu menu = new Menu(Type.EDIT, id, 0);
        Inventory inv = Bukkit.createInventory(menu, 27, c("&8⚙ " + id));
        menu.inventory = inv;

        for (int i = 0; i < 27; i++) {
            inv.setItem(i, pane());
        }
        boolean enabled = s.getBoolean("enabled", true);
        Material mat = materialOf(s);

        inv.setItem(4, economyIcon(id, true));
        inv.setItem(10, enabled
                ? button(Material.LIME_DYE, "&aActivada", "&7Clic para &cdesactivar", "&8Las monedas y saldos se conservan")
                : button(Material.GRAY_DYE, "&cDesactivada", "&7Clic para &aactivar"));
        inv.setItem(11, button(Material.NAME_TAG, "&eCambiar nombre",
                "&7Actual: &f" + s.getString("display-name", id), "", "&7Clic para editar"));
        inv.setItem(12, button(Material.OAK_SIGN, "&eCambiar símbolo",
                "&7Actual: &f" + s.getString("symbol", ""), "", "&7Clic para editar"));
        inv.setItem(13, button(mat, "&eAsignar ítem físico",
                "&7Actual: &f" + mat.name(), "",
                "&7Sostén en la mano el ítem nuevo", "&7y haz clic aquí.",
                "&8Las monedas que ya existen se", "&8actualizan solas al nuevo ítem."));
        inv.setItem(14, button(Material.WRITABLE_BOOK, "&eEditar lore",
                "&7Clic izq: &fagregar línea", "&7Clic der: &fquitar última línea", "&7Shift + clic: &frestablecer"));
        inv.setItem(15, button(Material.PAPER, "&eAliases del comando",
                "&7Clic izq: &fagregar alias", "&7Clic der: &fquitar el último"));
        inv.setItem(16, button(Material.COMPARATOR, "&eCustomModelData",
                "&7Actual: &f" + s.getInt("custom-model-data", 0), "",
                "&7Clic izq: &fcambiar", "&7Clic der: &fquitar"));
        inv.setItem(22, button(Material.ARROW, "&eVolver a la lista"));
        show(p, menu);
    }

    // ------------------------------------------------------------------
    // Eventos
    // ------------------------------------------------------------------

    public boolean isMenu(Player p, Inventory inv) {
        Menu m = open.get(p.getUniqueId());
        return m != null && m.inventory.equals(inv);
    }

    public void closed(UUID id, Inventory inv) {
        Menu m = open.get(id);
        if (m != null && m.inventory.equals(inv)) {
            open.remove(id);
        }
    }

    public void forget(UUID id) {
        open.remove(id);
        prompts.remove(id);
    }

    public void handleClick(Player p, InventoryClickEvent e) {
        Menu menu = open.get(p.getUniqueId());
        if (menu == null || !menu.inventory.equals(e.getInventory())) {
            return;
        }
        e.setCancelled(true);
        if (!p.hasPermission("zseconomy.admin")) {
            later(p::closeInventory);
            return;
        }
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= menu.inventory.getSize()) {
            return;
        }
        if (menu.type == Type.LIST) {
            clickList(p, menu, slot);
        } else {
            clickEdit(p, menu, slot, e.getClick());
        }
    }

    private void clickList(Player p, Menu menu, int slot) {
        if (slot < 45) {
            List<String> ids = cfg().ids();
            int index = menu.page * 45 + slot;
            if (index < ids.size()) {
                String id = ids.get(index);
                later(() -> openEditor(p, id));
            }
        } else if (slot == 45 && menu.page > 0) {
            later(() -> openList(p, menu.page - 1));
        } else if (slot == 53) {
            later(() -> openList(p, menu.page + 1));
        } else if (slot == 47) {
            later(() -> plugin.manager().openGui(p));
        } else if (slot == 49) {
            later(() -> startCreate(p));
        }
    }

    private void clickEdit(Player p, Menu menu, int slot, ClickType click) {
        final String id = menu.id;
        switch (slot) {
            case 10:
                later(() -> toggle(p, id));
                break;
            case 11:
                later(() -> promptName(p, id));
                break;
            case 12:
                later(() -> promptSymbol(p, id));
                break;
            case 13:
                later(() -> assignItem(p, id));
                break;
            case 14:
                loreClick(p, id, click);
                break;
            case 15:
                aliasClick(p, id, click);
                break;
            case 16:
                cmdClick(p, id, click);
                break;
            case 22:
                later(() -> openList(p, 0));
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------
    // Acciones
    // ------------------------------------------------------------------

    private void apply(Player p, String id, Consumer<ConfigurationSection> change, String msgKey, Object... kv) {
        if (!cfg().update(id, change)) {
            plugin.messages().send(p, "save-error");
            openEditor(p, id);
            return;
        }
        plugin.manager().reload();
        if (msgKey != null) {
            plugin.messages().send(p, msgKey, kv);
        }
        openEditor(p, id);
    }

    private void toggle(Player p, String id) {
        boolean now = cfg().isEnabled(id);
        apply(p, id, sec -> sec.set("enabled", !now), "economy-toggled",
                "id", id, "state", !now ? "&aactivada" : "&cdesactivada");
    }

    private void promptName(Player p, String id) {
        prompt(p, "admin-prompt-name", input -> {
            if (input.length() > 48) {
                plugin.messages().send(p, "admin-too-long");
                openEditor(p, id);
                return;
            }
            apply(p, id, sec -> sec.set("display-name", input), "admin-updated", "what", "Nombre");
        }, () -> openEditor(p, id));
    }

    private void promptSymbol(Player p, String id) {
        prompt(p, "admin-prompt-symbol", input -> {
            if (input.length() > 8) {
                plugin.messages().send(p, "admin-too-long");
                openEditor(p, id);
                return;
            }
            apply(p, id, sec -> sec.set("symbol", input), "admin-updated", "what", "Símbolo");
        }, () -> openEditor(p, id));
    }

    /** Valida el ítem que el admin tiene en la mano. Si no sirve, avisa y devuelve null. */
    private HandItem checkHand(Player p, String exceptId) {
        Messages m = plugin.messages();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR) {
            m.send(p, "admin-hand-empty");
            return null;
        }
        if (plugin.coins().state(hand) != CoinManager.State.NONE) {
            m.send(p, "admin-hand-coin");
            return null;
        }
        if (hand.getMaxStackSize() < 2) {
            m.send(p, "admin-hand-unstackable");
            return null;
        }
        int cmd = 0;
        ItemMeta meta = hand.getItemMeta();
        if (meta != null && meta.hasCustomModelData()) {
            cmd = meta.getCustomModelData();
        }
        String dup = cfg().duplicateOf(hand.getType(), cmd, exceptId);
        if (dup != null) {
            m.send(p, "admin-hand-duplicate", "id", dup);
            return null;
        }
        return new HandItem(hand.getType(), cmd);
    }

    private void assignItem(Player p, String id) {
        HandItem h = checkHand(p, id);
        if (h == null) {
            return;
        }
        apply(p, id, sec -> {
            sec.set("material", h.material.name());
            sec.set("custom-model-data", h.cmd > 0 ? h.cmd : null);
        }, "admin-item-set", "item", h.material.name());
    }

    private void startCreate(Player p) {
        if (checkHand(p, null) == null) {
            return;
        }
        prompt(p, "admin-prompt-create", input -> createFromInput(p, input), () -> openList(p, 0));
    }

    private void createFromInput(Player p, String input) {
        Messages m = plugin.messages();
        String id = input.trim().toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_]{1,24}") || EconomyConfig.reserved(id)) {
            m.send(p, "admin-invalid-id");
            openList(p, 0);
            return;
        }
        if (cfg().exists(id) || cfg().labelTaken(id, null)) {
            m.send(p, "admin-id-exists");
            openList(p, 0);
            return;
        }
        HandItem h = checkHand(p, null);
        if (h == null) {
            openList(p, 0);
            return;
        }
        if (!cfg().create(id, h.material, h.cmd)) {
            m.send(p, "save-error");
            openList(p, 0);
            return;
        }
        plugin.manager().reload();
        m.send(p, "admin-created", "id", id, "item", h.material.name());
        openEditor(p, id);
    }

    private void loreClick(Player p, String id, ClickType click) {
        if (click.isShiftClick()) {
            later(() -> apply(p, id, sec -> sec.set("lore", null), "admin-updated", "what", "Lore (restablecido)"));
        } else if (click.isLeftClick()) {
            later(() -> prompt(p, "admin-prompt-lore", input -> {
                if (input.length() > 120) {
                    plugin.messages().send(p, "admin-too-long");
                    openEditor(p, id);
                    return;
                }
                apply(p, id, sec -> {
                    List<String> l = loreOf(sec);
                    l.add(input);
                    sec.set("lore", l);
                }, "admin-updated", "what", "Lore");
            }, () -> openEditor(p, id)));
        } else if (click.isRightClick()) {
            later(() -> {
                if (loreOf(cfg().read(id)).isEmpty()) {
                    plugin.messages().send(p, "admin-nothing-to-remove");
                    return;
                }
                apply(p, id, sec -> {
                    List<String> l = loreOf(sec);
                    if (!l.isEmpty()) {
                        l.remove(l.size() - 1);
                    }
                    sec.set("lore", l);
                }, "admin-updated", "what", "Lore");
            });
        }
    }

    private void aliasClick(Player p, String id, ClickType click) {
        if (click.isRightClick()) {
            later(() -> {
                ConfigurationSection s = cfg().read(id);
                if (s == null || s.getStringList("aliases").isEmpty()) {
                    plugin.messages().send(p, "admin-nothing-to-remove");
                    return;
                }
                apply(p, id, sec -> {
                    List<String> l = new ArrayList<>(sec.getStringList("aliases"));
                    if (!l.isEmpty()) {
                        l.remove(l.size() - 1);
                    }
                    sec.set("aliases", l);
                }, "admin-updated", "what", "Aliases");
            });
            return;
        }
        later(() -> prompt(p, "admin-prompt-alias", input -> {
            String label = input.toLowerCase(Locale.ROOT);
            if (!label.matches("[a-z0-9_]{1,24}") || EconomyConfig.reserved(label)) {
                plugin.messages().send(p, "admin-invalid-alias");
                openEditor(p, id);
                return;
            }
            if (label.equals(id) || cfg().labelTaken(label, id)) {
                plugin.messages().send(p, "admin-alias-taken");
                openEditor(p, id);
                return;
            }
            apply(p, id, sec -> {
                List<String> l = new ArrayList<>(sec.getStringList("aliases"));
                if (!l.contains(label)) {
                    l.add(label);
                }
                sec.set("aliases", l);
            }, "admin-updated", "what", "Aliases");
        }, () -> openEditor(p, id)));
    }

    private void cmdClick(Player p, String id, ClickType click) {
        if (click.isRightClick()) {
            later(() -> {
                ConfigurationSection s = cfg().read(id);
                Material mat = s == null ? null : Material.matchMaterial(s.getString("material", ""));
                String dup = mat == null ? null : cfg().duplicateOf(mat, 0, id);
                if (dup != null) {
                    plugin.messages().send(p, "admin-hand-duplicate", "id", dup);
                    return;
                }
                apply(p, id, sec -> sec.set("custom-model-data", null), "admin-updated", "what", "CustomModelData");
            });
            return;
        }
        later(() -> prompt(p, "admin-prompt-cmd", input -> {
            int n;
            try {
                n = Integer.parseInt(input);
            } catch (NumberFormatException ex) {
                n = -1;
            }
            if (n < 0 || n > 9999999) {
                plugin.messages().send(p, "admin-invalid-number");
                openEditor(p, id);
                return;
            }
            final int value = n;
            ConfigurationSection s = cfg().read(id);
            Material mat = s == null ? null : Material.matchMaterial(s.getString("material", ""));
            String dup = mat == null ? null : cfg().duplicateOf(mat, value, id);
            if (dup != null) {
                plugin.messages().send(p, "admin-hand-duplicate", "id", dup);
                openEditor(p, id);
                return;
            }
            apply(p, id, sec -> sec.set("custom-model-data", value == 0 ? null : value),
                    "admin-updated", "what", "CustomModelData");
        }, () -> openEditor(p, id)));
    }

    // ------------------------------------------------------------------
    // Entrada por chat
    // ------------------------------------------------------------------

    private void prompt(Player p, String key, Consumer<String> handler, Runnable onCancel) {
        p.closeInventory();
        final UUID uuid = p.getUniqueId();
        final Prompt pr = new Prompt(handler, onCancel);
        prompts.put(uuid, pr);
        plugin.messages().send(p, key);
        plugin.messages().send(p, "admin-prompt-cancel");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (prompts.remove(uuid, pr)) {
                plugin.messages().send(p, "admin-timeout");
            }
        }, 20L * 60);
    }

    public boolean hasPrompt(UUID id) {
        return prompts.containsKey(id);
    }

    /** Se llama desde el hilo del chat: pasa el mensaje al hilo principal. */
    public void handleChat(Player p, String message) {
        Prompt pr = prompts.remove(p.getUniqueId());
        if (pr == null) {
            return;
        }
        final String msg = message.trim();
        later(() -> {
            if (!p.isOnline() || !p.hasPermission("zseconomy.admin")) {
                return;
            }
            if (msg.equalsIgnoreCase("cancelar")) {
                plugin.messages().send(p, "admin-cancelled");
                pr.onCancel.run();
            } else {
                pr.handler.accept(msg);
            }
        });
    }
}
