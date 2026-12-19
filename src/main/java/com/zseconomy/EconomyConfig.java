package com.zseconomy;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Lee y escribe economies.yml. Lo usan el panel de administración y los comandos on/off.
 * Cada cambio se guarda de forma segura (archivo temporal + reemplazo).
 */
public final class EconomyConfig {

    private static final String HEADER =
            "zSEconomy - economías. Este archivo también se edita desde el juego (/zseconomy admin).";

    private final ZSEconomy plugin;
    private final File file;

    public EconomyConfig(ZSEconomy plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "economies.yml");
    }

    public static boolean reserved(String id) {
        return id.equals("zseconomy") || id.equals("economy");
    }

    public YamlConfiguration load() {
        return YamlConfiguration.loadConfiguration(file);
    }

    /** Todos los identificadores definidos (activados y desactivados), en minúsculas. */
    public List<String> ids() {
        List<String> out = new ArrayList<>();
        ConfigurationSection root = load().getConfigurationSection("economies");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                out.add(key.toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    /** Identificadores cuyo estado es el pedido (true = activadas, false = desactivadas). */
    public List<String> idsByState(boolean enabled) {
        List<String> out = new ArrayList<>();
        ConfigurationSection root = load().getConfigurationSection("economies");
        if (root != null) {
            for (String key : root.getKeys(false)) {
                ConfigurationSection s = root.getConfigurationSection(key);
                if (s != null && s.getBoolean("enabled", true) == enabled) {
                    out.add(key.toLowerCase(Locale.ROOT));
                }
            }
        }
        return out;
    }

    public boolean exists(String id) {
        return ids().contains(id.toLowerCase(Locale.ROOT));
    }

    public ConfigurationSection read(String id) {
        ConfigurationSection root = load().getConfigurationSection("economies");
        return root == null ? null : findSection(root, id);
    }

    public boolean isEnabled(String id) {
        ConfigurationSection s = read(id);
        return s != null && s.getBoolean("enabled", true);
    }

    public List<String> defaultLore() {
        return load().getStringList("default-lore");
    }

    /** Modifica una economía y guarda el archivo. */
    public boolean update(String id, Consumer<ConfigurationSection> change) {
        YamlConfiguration y = load();
        ConfigurationSection root = y.getConfigurationSection("economies");
        ConfigurationSection s = root == null ? null : findSection(root, id);
        if (s == null) {
            return false;
        }
        change.accept(s);
        return save(y);
    }

    public boolean create(String id, Material material, int customModelData) {
        YamlConfiguration y = load();
        ConfigurationSection root = y.getConfigurationSection("economies");
        if (root == null) {
            root = y.createSection("economies");
        }
        if (findSection(root, id) != null) {
            return false;
        }
        ConfigurationSection s = root.createSection(id);
        s.set("enabled", true);
        s.set("display-name", "&f" + Character.toUpperCase(id.charAt(0)) + id.substring(1));
        s.set("material", material.name());
        s.set("symbol", "★");
        s.set("physical", true);
        if (customModelData > 0) {
            s.set("custom-model-data", customModelData);
        }
        return save(y);
    }

    /** true si la etiqueta ya la usa otra economía como identificador o alias. */
    public boolean labelTaken(String label, String exceptId) {
        ConfigurationSection root = load().getConfigurationSection("economies");
        if (root == null) {
            return false;
        }
        for (String key : root.getKeys(false)) {
            String id = key.toLowerCase(Locale.ROOT);
            if (id.equals(exceptId)) {
                continue;
            }
            if (id.equals(label)) {
                return true;
            }
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s != null) {
                for (String a : s.getStringList("aliases")) {
                    if (a.equalsIgnoreCase(label)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Devuelve el id de otra economía que ya usa ese mismo ítem (material + CustomModelData), o null. */
    public String duplicateOf(Material material, int customModelData, String exceptId) {
        ConfigurationSection root = load().getConfigurationSection("economies");
        if (root == null) {
            return null;
        }
        for (String key : root.getKeys(false)) {
            String id = key.toLowerCase(Locale.ROOT);
            if (id.equals(exceptId)) {
                continue;
            }
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) {
                continue;
            }
            Material m = Material.matchMaterial(s.getString("material", ""));
            if (m == material && s.getInt("custom-model-data", 0) == customModelData) {
                return id;
            }
        }
        return null;
    }

    private ConfigurationSection findSection(ConfigurationSection root, String id) {
        for (String key : root.getKeys(false)) {
            if (key.equalsIgnoreCase(id)) {
                return root.getConfigurationSection(key);
            }
        }
        return null;
    }

    private boolean save(YamlConfiguration y) {
        try {
            y.options().header(HEADER);
            file.getParentFile().mkdirs();
            Path tmp = new File(file.getParentFile(), "economies.yml.tmp").toPath();
            Files.write(tmp, y.saveToString().getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException ex) {
            plugin.getLogger().severe("No se pudo guardar economies.yml: " + ex.getMessage());
            return false;
        }
    }
}
