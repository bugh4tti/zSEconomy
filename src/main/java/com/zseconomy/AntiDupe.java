package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;

public final class AntiDupe {

    private final ZSEconomy plugin;
    private final File logFile;
    private final File journalFile;
    private final YamlConfiguration journal;
    private final Object logLock = new Object();

    public AntiDupe(ZSEconomy plugin) {
        this.plugin = plugin;
        this.logFile = new File(plugin.getDataFolder(), "anti-dupe.log");
        this.journalFile = new File(plugin.getDataFolder(), "data/journal.yml");
        this.journal = YamlConfiguration.loadConfiguration(journalFile);
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("anti-dupe.enabled", true);
    }

    public boolean removeInvalid() {
        return "REMOVE".equalsIgnoreCase(plugin.getConfig().getString("anti-dupe.invalid-item-action", "REMOVE"));
    }

    /** Registra en el log y avisa al staff según la configuración. */
    public void report(String type, String detail) {
        if (plugin.getConfig().getBoolean("anti-dupe.log-suspicious", true)) {
            log(type, detail);
        }
        if (plugin.getConfig().getBoolean("anti-dupe.notify-staff", true)) {
            String msg = plugin.messages().get("antidupe-alert", "type", type, "detail", detail);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("zseconomy.antidupe.notify")) {
                    p.sendMessage(msg);
                }
            }
            plugin.getLogger().warning("[AntiDupe] " + type + " - " + detail);
        }
    }

    public void logAdmin(String who, String action, Economy e, String target, long amount) {
        if (plugin.getConfig().getBoolean("anti-dupe.log-admin-commands", true)) {
            log("ADMIN_COMMAND", who + " ejecutó " + action + " " + amount + " " + e.getId() + " sobre " + target);
        }
    }

    public void log(String type, String detail) {
        String line = "[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "] ["
                + type + "] " + detail + System.lineSeparator();
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> append(line));
        } else {
            append(line);
        }
    }

    private void append(String line) {
        synchronized (logLock) {
            try {
                Files.write(logFile.toPath(), line.getBytes(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ex) {
                plugin.getLogger().warning("No se pudo escribir anti-dupe.log: " + ex.getMessage());
            }
        }
    }

    /** Revisa un inventario y elimina (o solo registra) las monedas falsificadas. */
    public int purge(Inventory inv, String where, String owner) {
        if (inv == null) {
            return 0;
        }
        int found = 0;
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (plugin.coins().state(contents[i]) == CoinManager.State.FORGED) {
                found += contents[i].getAmount();
                report("FORGED_COIN", owner + " @ " + where + " x" + contents[i].getAmount());
                if (removeInvalid()) {
                    inv.setItem(i, null);
                }
            }
        }
        return found;
    }

    // ---- Diario de transferencias (protección ante caídas del servidor) ----

    public String begin(String description) {
        String id = UUID.randomUUID().toString();
        journal.set("pending." + id, description);
        saveJournal();
        return id;
    }

    public void commit(String id) {
        journal.set("pending." + id, null);
        saveJournal();
    }

    public void checkJournal() {
        ConfigurationSection pending = journal.getConfigurationSection("pending");
        if (pending == null) {
            return;
        }
        for (String key : pending.getKeys(false)) {
            report("INTERRUPTED_TRANSACTION", String.valueOf(pending.getString(key)));
        }
        journal.set("pending", null);
        saveJournal();
    }

    private void saveJournal() {
        try {
            journalFile.getParentFile().mkdirs();
            journal.save(journalFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("No se pudo guardar journal.yml: " + ex.getMessage());
        }
    }
}
