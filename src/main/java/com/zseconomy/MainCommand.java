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
            if (s.hasPermission("zseconomy.reload")) {
                subs.add("reload");
            }
            for (String x : subs) {
                if (x.startsWith(p)) {
                    out.add(x);
                }
            }
        }
        return out;
    }
}
