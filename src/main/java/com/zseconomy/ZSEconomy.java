package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class ZSEconomy extends JavaPlugin {

    private static ZSEconomy instance;

    private Messages messages;
    private AntiDupe antiDupe;
    private CoinManager coins;
    private EconomyConfig economyConfig;
    private EconomyManager manager;
    private AdminGui adminGui;

    public static ZSEconomy getInstance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        saveDefaultFile("economies.yml");
        saveDefaultFile("messages.yml");
        new File(getDataFolder(), "data").mkdirs();

        messages = new Messages(this);
        antiDupe = new AntiDupe(this);
        coins = new CoinManager(this);
        economyConfig = new EconomyConfig(this);
        manager = new EconomyManager(this);
        adminGui = new AdminGui(this);
        manager.load();
        antiDupe.checkJournal();

        Bukkit.getPluginManager().registerEvents(new EconomyListener(this), this);
        Bukkit.getPluginManager().registerEvents(new AdminListener(this), this);

        PluginCommand main = getCommand("zseconomy");
        if (main != null) {
            MainCommand cmd = new MainCommand(this);
            main.setExecutor(cmd);
            main.setTabCompleter(cmd);
        }

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new PapiExpansion(this).register();
            getLogger().info("PlaceholderAPI detectado: placeholders registrados.");
        }

        getLogger().info("zSEconomy activado con " + manager.all().size() + " economías.");
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.shutdown();
        }
    }

    private void saveDefaultFile(String name) {
        if (!new File(getDataFolder(), name).exists()) {
            saveResource(name, false);
        }
    }

    public void reloadAll() {
        reloadConfig();
        messages.reload();
        manager.reload();
    }

    public Messages messages() {
        return messages;
    }

    public AntiDupe antiDupe() {
        return antiDupe;
    }

    public CoinManager coins() {
        return coins;
    }

    public EconomyConfig economyConfig() {
        return economyConfig;
    }

    public EconomyManager manager() {
        return manager;
    }

    public AdminGui adminGui() {
        return adminGui;
    }
}
