package com.zseconomy;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainCommand implements CommandExecutor, TabCompleter {

    private final ZSEconomy plugin;

    public MainCommand(ZSEconomy plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        Messages m = plugin.messages();
        String sub = a.length == 0 ? "help" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui":
                if (!(s instanceof Player)) {
                    m.send(s, "only-players");
                    return true;
                }
                if (!s.hasPermission("zseconomy.gui")) {
                    m.send(s, "no-permission");
                    return true;
                }
                plugin.manager().openGui((Player) s);
                return true;
            case "admin":
                if (!(s instanceof Player)) {
                    m.send(s, "only-players");
                    return true;
                }
                if (!s.hasPermission("zseconomy.admin")) {
                    m.send(s, "no-permission");
                    return true;
                }
                plugin.adminGui().openList((Player) s, 0);
                return true;
            case "on":
            case "off":
                toggle(s, label, sub.equals("on"), a);
                return true;
            case "reload":
                if (!s.hasPermission("zseconomy.reload")) {
                    m.send(s, "no-permission");
                    return true;
                }
                plugin.reloadAll();
                m.send(s, "reload-done");
                return true;
            default:
                for (String line : m.list("help")) {
                    s.sendMessage(line);
                }
                List<String> ids = new ArrayList<>();
                for (Economy e : plugin.manager().all()) {
                    ids.add(e.getId());
                }
                m.send(s, "help-economies", "list", String.join(", ", ids));
                return true;
        }
    }

    private void toggle(CommandSender s, String label, boolean on, String[] a) {
        Messages m = plugin.messages();
        if (a.length < 2) {
            m.send(s, "usage-toggle", "label", label);
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        EconomyConfig cfg = plugin.economyConfig();
        if (!cfg.exists(id)) {
            m.send(s, "unknown-economy");
            return;
        }
        if (!(s.hasPermission("zseconomy.admin") || s.hasPermission("zseconomy.admin." + id))) {
            m.send(s, "no-permission");
            return;
        }
        String state = on ? "&aactivada" : "&cdesactivada";
        if (cfg.isEnabled(id) == on) {
            m.send(s, "economy-already", "id", id, "state", state);
            return;
        }
        if (!cfg.update(id, sec -> sec.set("enabled", on))) {
            m.send(s, "save-error");
            return;
        }
        plugin.manager().reload();
        plugin.antiDupe().log("ADMIN_COMMAND", s.getName() + " " + (on ? "activó" : "desactivó") + " la economía " + id);
        m.send(s, "economy-toggled", "id", id, "state", state);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            String p = a[0].toLowerCase(Locale.ROOT);
            List<String> subs = new ArrayList<>();
            subs.add("help");
            if (s.hasPermission("zseconomy.gui")) {
                subs.add("gui");
            }
            if (s.hasPermission("zseconomy.admin")) {
                subs.add("admin");
                subs.add("on");
                subs.add("off");
            }
            if (s.hasPermission("zseconomy.reload")) {
                subs.add("reload");
            }
            for (String x : subs) {
                if (x.startsWith(p)) {
                    out.add(x);
                }
            }
        } else if (a.length == 2) {
            String sub = a[0].toLowerCase(Locale.ROOT);
            if (sub.equals("on") || sub.equals("off")) {
                String p = a[1].toLowerCase(Locale.ROOT);
                // "on" sugiere las desactivadas y "off" las activadas
                for (String id : plugin.economyConfig().idsByState(sub.equals("off"))) {
                    if (id.startsWith(p)) {
                        out.add(id);
                    }
                }
            }
        }
        return out;
    }
}
