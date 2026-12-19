package com.zseconomy;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Messages {

    private static final Pattern HEX = Pattern.compile("&?#([A-Fa-f0-9]{6})");

    private final ZSEconomy plugin;
    private YamlConfiguration cfg;

    public Messages(ZSEconomy plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        cfg = YamlConfiguration.loadConfiguration(file);
        InputStream in = plugin.getResource("messages.yml");
        if (in != null) {
            cfg.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
        }
    }

    public String get(String key, Object... kv) {
        String raw = cfg.getString(key);
        if (raw == null) {
            raw = "&cMensaje faltante: " + key;
        }
        return apply(raw, kv);
    }

    public List<String> list(String key, Object... kv) {
        List<String> out = new ArrayList<>();
        for (String line : cfg.getStringList(key)) {
            out.add(apply(line, kv));
        }
        return out;
    }

    public void send(CommandSender to, String key, Object... kv) {
        to.sendMessage(get(key, kv));
    }

    private String apply(String s, Object[] kv) {
        s = s.replace("{prefix}", cfg.getString("prefix", ""));
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        }
        return color(s);
    }

    public static String color(String s) {
        if (s == null) {
            return "";
        }
        Matcher m = HEX.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String hex = net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString();
            m.appendReplacement(sb, Matcher.quoteReplacement(hex));
        }
        m.appendTail(sb);
        return ChatColor.translateAlternateColorCodes('&', sb.toString());
    }

    public static String num(long n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }
}
