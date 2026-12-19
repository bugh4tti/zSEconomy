package com.zseconomy;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * %zseconomy_<id>%, %zseconomy_<id>_formatted%,
 * %zseconomy_<id>_top_<n>_name%, %zseconomy_<id>_top_<n>_balance%
 * Funciona solo para cualquier economía definida en economies.yml.
 */
public final class PapiExpansion extends PlaceholderExpansion {

    private static final Pattern TOP = Pattern.compile("^(.+)_top_(\\d{1,3})_(name|balance)$");

    private final ZSEconomy plugin;

    public PapiExpansion(ZSEconomy plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "zseconomy";
    }

    @Override
    public String getAuthor() {
        return "Bughatti";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        EconomyManager mgr = plugin.manager();
        String p = params.toLowerCase(Locale.ROOT);

        Economy e = mgr.get(p);
        if (e != null) {
            return player == null ? "0" : String.valueOf(mgr.balance(player.getUniqueId(), e));
        }

        if (p.endsWith("_formatted")) {
            Economy f = mgr.get(p.substring(0, p.length() - "_formatted".length()));
            if (f != null) {
                return player == null ? "0" : Messages.num(mgr.balance(player.getUniqueId(), f));
            }
        }

        Matcher m = TOP.matcher(p);
        if (m.matches()) {
            Economy t = mgr.get(m.group(1));
            if (t == null) {
                return null;
            }
            int pos = Integer.parseInt(m.group(2));
            List<EconomyManager.TopEntry> top = mgr.top(t.getId());
            boolean name = m.group(3).equals("name");
            if (pos < 1 || pos > top.size()) {
                return name ? plugin.messages().get("placeholder-empty") : "0";
            }
            EconomyManager.TopEntry entry = top.get(pos - 1);
            return name ? entry.name : String.valueOf(entry.balance);
        }
        return null;
    }
}
