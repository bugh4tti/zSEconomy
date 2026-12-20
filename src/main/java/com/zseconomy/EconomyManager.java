package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class EconomyManager {

    public enum Result { OK, NO_FUNDS, NO_SPACE, INVALID }

    public static final class TopEntry {
        public final String name;
        public final long balance;

        TopEntry(String name, long balance) {
            this.name = name;
            this.balance = balance;
        }
    }

    private final ZSEconomy plugin;
    private final File balancesFile;
    private final Object fileLock = new Object();

    private volatile Map<String, Economy> economies = new LinkedHashMap<>();
    private volatile Map<String, ItemStack> protos = new HashMap<>();
    private volatile Map<String, List<TopEntry>> tops = new HashMap<>();

    private final Map<UUID, Map<String, Long>> balances = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private final Set<UUID> queued = new HashSet<>();
    private final Map<UUID, EconomyGui> openGuis = new HashMap<>();

    private final List<Command> registeredCommands = new ArrayList<>();
    private final List<Permission> registeredPerms = new ArrayList<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final AtomicBoolean dirty = new AtomicBoolean(false);

    public EconomyManager(ZSEconomy plugin) {
        this.plugin = plugin;
        this.balancesFile = new File(plugin.getDataFolder(), "data/balances.yml");
    }

    // ------------------------------------------------------------------
    // Carga / recarga
    // ------------------------------------------------------------------

    public void load() {
        loadBalances();
        apply(false);
    }

    public void reload() {
        apply(true);
    }

    private void apply(boolean sync) {
        for (BukkitTask t : tasks) {
            t.cancel();
        }
        tasks.clear();

        loadEconomies();
        registerPermissions();
        registerCommands();
        if (sync) {
            syncCommands();
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            refresh(p);
        }
        rebuildTops();
        startTasks();
    }

    private void loadEconomies() {
        File file = new File(plugin.getDataFolder(), "economies.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        List<String> defaultLore = y.getStringList("default-lore");
        Map<String, Economy> map = new LinkedHashMap<>();

        ConfigurationSection root = y.getConfigurationSection("economies");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s == null) {
                    continue;
                }
                String id = key.toLowerCase(Locale.ROOT);
                if (!id.matches("[a-z0-9_]{1,24}") || EconomyConfig.reserved(id)) {
                    plugin.getLogger().warning("Identificador de economía inválido: '" + key + "' (se ignora).");
                    continue;
                }
                if (map.containsKey(id)) {
                    plugin.getLogger().warning("Economía duplicada: '" + key + "' (se ignora).");
                    continue;
                }
                if (!s.getBoolean("enabled", true)) {
                    continue;
                }
                Material mat = Material.matchMaterial(s.getString("material", ""));
                if (mat == null || mat == Material.AIR || !mat.isItem()) {
                    plugin.getLogger().warning("Material inválido en la economía '" + key + "': "
                            + s.getString("material") + " (se ignora).");
                    continue;
                }
                if (!s.getBoolean("physical", true)) {
                    plugin.getLogger().warning("La economía '" + key + "' tiene physical: false, pero todas "
                            + "las economías son físicas.");
                }
                List<String> lore = s.isList("lore") ? s.getStringList("lore") : defaultLore;
                List<String> aliases = new ArrayList<>();
                for (String a : s.getStringList("aliases")) {
                    String al = a.toLowerCase(Locale.ROOT);
                    if (al.matches("[a-z0-9_]{1,24}") && !al.equals(id)) {
                        aliases.add(al);
                    }
                }
                map.put(id, new Economy(id, Messages.color(s.getString("display-name", id)), mat,
                        s.getString("symbol", ""), lore, s.getInt("custom-model-data", 0), aliases));
            }
        }

        // Moldes de cada moneda: sirven para actualizar el aspecto de las monedas ya existentes
        Map<String, ItemStack> protoMap = new HashMap<>();
        for (Economy e : map.values()) {
            protoMap.put(e.getId(), plugin.coins().create(e, 1));
        }
        protos = protoMap;
        economies = map;
    }

    private void registerPermissions() {
        PluginManager pm = Bukkit.getPluginManager();
        for (Permission p : registeredPerms) {
            pm.removePermission(p);
        }
        registeredPerms.clear();
        // Se registran para todas las economías definidas (también las desactivadas)
        for (String id : plugin.economyConfig().ids()) {
            String node = "zseconomy.admin." + id;
            if (pm.getPermission(node) != null) {
                continue;
            }
            Permission perm = new Permission(node, "Administrar la economía " + id, PermissionDefault.OP);
            pm.addPermission(perm);
            registeredPerms.add(perm);
        }
    }

    // ------------------------------------------------------------------
    // Comandos dinámicos
    // ------------------------------------------------------------------

    private SimpleCommandMap commandMap() {
        try {
            Object server = Bukkit.getServer();
            Method m = server.getClass().getMethod("getCommandMap");
            return (SimpleCommandMap) m.invoke(server);
        } catch (Exception ex) {
            plugin.getLogger().severe("No se pudo acceder al CommandMap: " + ex.getMessage());
            return null;
        }
    }

    /** Mapa interno de comandos. getKnownCommands() no está en la API de 1.16.5, por eso se usa reflexión. */
    @SuppressWarnings("unchecked")
    private Map<String, Command> knownCommands(SimpleCommandMap map) {
        try {
            Method m = SimpleCommandMap.class.getMethod("getKnownCommands");
            return (Map<String, Command>) m.invoke(map);
        } catch (Exception ignored) {
            // Se intenta con el campo directamente
        }
        try {
            Field f = SimpleCommandMap.class.getDeclaredField("knownCommands");
            f.setAccessible(true);
            return (Map<String, Command>) f.get(map);
        } catch (Exception ex) {
            plugin.getLogger().severe("No se pudo acceder a los comandos registrados: " + ex.getMessage());
            return new HashMap<>();
        }
    }

    private void registerCommands() {
        unregisterCommands();
        SimpleCommandMap map = commandMap();
        if (map == null) {
            return;
        }
        Map<String, Command> known = knownCommands(map);
        boolean override = plugin.getConfig().getBoolean("settings.override-conflicting-commands", true);

        for (Economy e : economies.values()) {
            List<String> labels = new ArrayList<>();
            labels.add(e.getId());
            labels.addAll(e.getAliases());
            if (override) {
                for (String label : labels) {
                    if (known.remove(label) != null) {
                        plugin.getLogger().warning("El comando /" + label
                                + " de otro plugin fue reemplazado por zSEconomy.");
                    }
                }
            }
            EconomyCommand cmd = new EconomyCommand(plugin, e);
            map.register("zseconomy", cmd);
            registeredCommands.add(cmd);
        }

        // /economy <on|off> <economía>: se reclama el alias aunque otro plugin (ej: Essentials) lo tenga
        if (override) {
            PluginCommand main = plugin.getCommand("zseconomy");
            if (main != null && known.get("economy") != main) {
                if (known.get("economy") != null) {
                    plugin.getLogger().warning("El comando /economy de otro plugin fue reemplazado por zSEconomy.");
                }
                known.put("economy", main);
            }
        }
    }

    private void unregisterCommands() {
        SimpleCommandMap map = commandMap();
        if (map != null && !registeredCommands.isEmpty()) {
            for (Command c : registeredCommands) {
                c.unregister(map);
            }
            final List<Command> mine = new ArrayList<>(registeredCommands);
            knownCommands(map).values().removeIf(mine::contains);
        }
        registeredCommands.clear();
    }

    private void syncCommands() {
        try {
            Object server = Bukkit.getServer();
            Method m = server.getClass().getDeclaredMethod("syncCommands");
            m.setAccessible(true);
            m.invoke(server);
        } catch (Throwable ignored) {
            // No todas las versiones lo tienen
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                Player.class.getMethod("updateCommands").invoke(p);
            } catch (Throwable ignored) {
                // No todas las versiones lo tienen
            }
        }
    }

    // ------------------------------------------------------------------
    // Tareas
    // ------------------------------------------------------------------

    private void startTasks() {
        int sync = plugin.getConfig().getInt("settings.sync-interval-ticks", 40);
        if (sync > 0) {
            tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    refresh(p);
                }
            }, sync, sync));
        }
        long topTicks = Math.max(5, plugin.getConfig().getInt("settings.top-refresh-seconds", 30)) * 20L;
        tasks.add(Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::rebuildTops, topTicks, topTicks));

        long saveTicks = Math.max(1, plugin.getConfig().getInt("settings.autosave-minutes", 5)) * 1200L;
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::saveAsync, saveTicks, saveTicks));
    }

    public void shutdown() {
        for (BukkitTask t : tasks) {
            t.cancel();
        }
        tasks.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            refresh(p);
        }
        writeFile(snapshot());
        unregisterCommands();
        PluginManager pm = Bukkit.getPluginManager();
        for (Permission p : registeredPerms) {
            pm.removePermission(p);
        }
        registeredPerms.clear();
    }

    // ------------------------------------------------------------------
    // Consultas
    // ------------------------------------------------------------------

    public Collection<Economy> all() {
        return economies.values();
    }

    public Economy get(String id) {
        return id == null ? null : economies.get(id.toLowerCase(Locale.ROOT));
    }

    /** Valor guardado (seguro para usar desde cualquier hilo). */
    public long balance(UUID uuid, Economy e) {
        Map<String, Long> m = balances.get(uuid);
        if (m == null) {
            return 0L;
        }
        Long v = m.get(e.getId());
        return v == null ? 0L : v;
    }

    /** Cuenta real de monedas físicas en el inventario del jugador. */
    public long count(Player p, Economy e) {
        long total = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (e.getId().equals(plugin.coins().idOf(it))) {
                total += it.getAmount();
            }
        }
        return total;
    }

    public UUID findUuid(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) {
            return p.getUniqueId();
        }
        for (Map.Entry<UUID, String> en : names.entrySet()) {
            if (en.getValue().equalsIgnoreCase(name)) {
                return en.getKey();
            }
        }
        return null;
    }

    public String nameOf(UUID uuid) {
        return names.getOrDefault(uuid, "?");
    }

    public List<TopEntry> top(String id) {
        List<TopEntry> list = tops.get(id);
        return list == null ? Collections.<TopEntry>emptyList() : list;
    }

    // ------------------------------------------------------------------
    // Sincronización contador <-> monedas físicas
    // ------------------------------------------------------------------

    public void refresh(Player p) {
        Map<String, Economy> eco = economies;
        Map<String, ItemStack> protoMap = protos;
        boolean upgrade = plugin.getConfig().getBoolean("settings.update-coin-appearance", true);
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();

        Map<String, Long> counts = new HashMap<>();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            String id = plugin.coins().idOf(it);
            if (id == null || !eco.containsKey(id)) {
                continue;
            }
            int amount = it.getAmount();
            if (upgrade) {
                ItemStack proto = protoMap.get(id);
                if (proto != null && !it.isSimilar(proto)) {
                    upgradeStack(p, inv, i, amount, proto);
                }
            }
            counts.merge(id, (long) amount, Long::sum);
        }

        UUID uuid = p.getUniqueId();
        Map<String, Long> store = balances.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        boolean changed = !p.getName().equals(names.put(uuid, p.getName()));
        for (String id : eco.keySet()) {
            long v = counts.getOrDefault(id, 0L);
            Long old = store.put(id, v);
            if (old == null || old != v) {
                changed = true;
            }
        }
        if (changed) {
            dirty.set(true);
            EconomyGui gui = openGuis.get(uuid);
            if (gui != null) {
                gui.fill(p);
            }
        }
    }

    /** Reemplaza una pila de monedas por el aspecto actual de la economía, conservando la cantidad exacta. */
    private void upgradeStack(Player p, PlayerInventory inv, int slot, int amount, ItemStack proto) {
        int max = proto.getMaxStackSize();
        int first = Math.min(amount, max);
        ItemStack fresh = proto.clone();
        fresh.setAmount(first);
        inv.setItem(slot, fresh);
        int left = amount - first;
        if (left > 0) {
            ItemStack rest = proto.clone();
            rest.setAmount(left);
            for (ItemStack o : inv.addItem(rest).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), o);
            }
        }
    }

    public void scheduleRefresh(Player p) {
        if (!plugin.isEnabled()) {
            return;
        }
        UUID id = p.getUniqueId();
        if (!queued.add(id)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            queued.remove(id);
            if (p.isOnline()) {
                refresh(p);
            }
        });
    }

    // ------------------------------------------------------------------
    // Operaciones (siempre en el hilo principal, atómicas)
    // ------------------------------------------------------------------

    private void requireMain() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("zSEconomy: las operaciones con monedas solo pueden ejecutarse en el hilo principal.");
        }
    }

    private long capacity(Player p, ItemStack proto) {
        int max = proto.getMaxStackSize();
        long free = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s == null || s.getType() == Material.AIR) {
                free += max;
            } else if (s.isSimilar(proto)) {
                free += Math.max(0, max - s.getAmount());
            }
        }
        return free;
    }

    private Result doGive(Player p, Economy e, long amount) {
        ItemStack proto = plugin.coins().create(e, 1);
        if (capacity(p, proto) < amount) {
            return Result.NO_SPACE;
        }
        int max = proto.getMaxStackSize();
        List<ItemStack> stacks = new ArrayList<>();
        long left = amount;
        while (left > 0) {
            int n = (int) Math.min(max, left);
            ItemStack s = proto.clone();
            s.setAmount(n);
            stacks.add(s);
            left -= n;
        }
        Map<Integer, ItemStack> over = p.getInventory().addItem(stacks.toArray(new ItemStack[0]));
        for (ItemStack o : over.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), o);
        }
        return Result.OK;
    }

    private Result doTake(Player p, Economy e, long amount) {
        if (count(p, e) < amount) {
            return Result.NO_FUNDS;
        }
        Inventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();
        long left = amount;
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack it = contents[i];
            if (!e.getId().equals(plugin.coins().idOf(it))) {
                continue;
            }
            int a = it.getAmount();
            if (a <= left) {
                inv.setItem(i, null);
                left -= a;
            } else {
                it.setAmount((int) (a - left));
                inv.setItem(i, it);
                left = 0;
            }
        }
        return Result.OK;
    }

    public synchronized Result give(Player p, Economy e, long amount) {
        requireMain();
        if (amount <= 0) {
            return Result.INVALID;
        }
        Result r = doGive(p, e, amount);
        if (r == Result.OK) {
            refresh(p);
        }
        return r;
    }

    public synchronized Result take(Player p, Economy e, long amount) {
        requireMain();
        if (amount <= 0) {
            return Result.INVALID;
        }
        Result r = doTake(p, e, amount);
        if (r == Result.OK) {
            refresh(p);
        }
        return r;
    }

    public synchronized Result set(Player p, Economy e, long amount) {
        requireMain();
        if (amount < 0) {
            return Result.INVALID;
        }
        long current = count(p, e);
        Result r = Result.OK;
        if (amount > current) {
            r = doGive(p, e, amount - current);
        } else if (amount < current) {
            r = doTake(p, e, current - amount);
        }
        if (r == Result.OK) {
            refresh(p);
        }
        return r;
    }

    public synchronized Result transfer(Player from, Player to, Economy e, long amount) {
        requireMain();
        if (amount <= 0 || from.getUniqueId().equals(to.getUniqueId())) {
            return Result.INVALID;
        }
        if (count(from, e) < amount) {
            return Result.NO_FUNDS;
        }
        if (capacity(to, plugin.coins().create(e, 1)) < amount) {
            return Result.NO_SPACE;
        }
        AntiDupe ad = plugin.antiDupe();
        String tx = ad.begin("PAY " + from.getName() + " -> " + to.getName() + " " + amount + " " + e.getId());

        Result t = doTake(from, e, amount);
        if (t != Result.OK) {
            ad.commit(tx);
            return t;
        }
        Result g = doGive(to, e, amount);
        if (g != Result.OK) {
            doGive(from, e, amount);
            ad.report("TRANSFER_ROLLBACK", from.getName() + " -> " + to.getName() + " " + amount + " " + e.getId());
            ad.commit(tx);
            refresh(from);
            return g;
        }
        ad.commit(tx);
        refresh(from);
        refresh(to);
        return Result.OK;
    }

    // ------------------------------------------------------------------
    // Top
    // ------------------------------------------------------------------

    public void rebuildTops() {
        int size = Math.max(1, Math.min(100, plugin.getConfig().getInt("settings.top-size", 10)));
        Map<String, List<TopEntry>> out = new HashMap<>();
        for (Economy e : economies.values()) {
            List<TopEntry> list = new ArrayList<>();
            for (Map.Entry<UUID, Map<String, Long>> en : balances.entrySet()) {
                Long v = en.getValue().get(e.getId());
                if (v != null && v > 0) {
                    list.add(new TopEntry(names.getOrDefault(en.getKey(), "?"), v));
                }
            }
            list.sort((a, b) -> Long.compare(b.balance, a.balance));
            out.put(e.getId(), list.size() > size ? new ArrayList<>(list.subList(0, size)) : list);
        }
        tops = out;
    }

    // ------------------------------------------------------------------
    // GUI
    // ------------------------------------------------------------------

    public void openGui(Player p) {
        refresh(p);
        EconomyGui gui = new EconomyGui(plugin, p);
        p.openInventory(gui.getInventory());
        openGuis.put(p.getUniqueId(), gui);
    }

    public EconomyGui gui(Player p) {
        return openGuis.get(p.getUniqueId());
    }

    public boolean isGui(Player p, Inventory inv) {
        EconomyGui g = openGuis.get(p.getUniqueId());
        return g != null && g.getInventory().equals(inv);
    }

    public void closeGui(UUID id, Inventory inv) {
        EconomyGui g = openGuis.get(id);
        if (g != null && g.getInventory().equals(inv)) {
            openGuis.remove(id);
        }
    }

    public void forgetGui(UUID id) {
        openGuis.remove(id);
    }

    // ------------------------------------------------------------------
    // Persistencia (data/balances.yml)
    // ------------------------------------------------------------------

    private void loadBalances() {
        if (!balancesFile.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(balancesFile);
        ConfigurationSection players = y.getConfigurationSection("players");
        if (players == null) {
            return;
        }
        for (String key : players.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection s = players.getConfigurationSection(key);
            if (s == null) {
                continue;
            }
            names.put(uuid, s.getString("name", "?"));
            Map<String, Long> m = new ConcurrentHashMap<>();
            ConfigurationSection b = s.getConfigurationSection("balances");
            if (b != null) {
                for (String id : b.getKeys(false)) {
                    m.put(id, b.getLong(id));
                }
            }
            balances.put(uuid, m);
        }
    }

    private String snapshot() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Long>> en : balances.entrySet()) {
            String base = "players." + en.getKey();
            y.set(base + ".name", names.get(en.getKey()));
            for (Map.Entry<String, Long> b : en.getValue().entrySet()) {
                y.set(base + ".balances." + b.getKey(), b.getValue());
            }
        }
        return y.saveToString();
    }

    private void saveAsync() {
        if (!dirty.getAndSet(false)) {
            return;
        }
        final String data = snapshot();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeFile(data));
    }

    private void writeFile(String data) {
        synchronized (fileLock) {
            try {
                balancesFile.getParentFile().mkdirs();
                Path tmp = new File(balancesFile.getParentFile(), "balances.yml.tmp").toPath();
                Files.write(tmp, data.getBytes(StandardCharsets.UTF_8));
                try {
                    Files.move(tmp, balancesFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, balancesFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ex) {
                plugin.getLogger().severe("No se pudo guardar balances.yml: " + ex.getMessage());
            }
        }
    }
}
