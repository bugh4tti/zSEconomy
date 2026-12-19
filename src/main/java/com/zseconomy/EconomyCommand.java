package com.zseconomy;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Comando dinámico: una instancia por cada economía de economies.yml. */
public final class EconomyCommand extends Command {

    private final ZSEconomy plugin;
    private final EconomyManager mgr;
    private final String id;

    public EconomyCommand(ZSEconomy plugin, Economy e) {
        super(e.getId(), "Comandos de la economía " + e.getId(),
                "/" + e.getId() + " [balance|pay|top]", e.getAliases());
        this.plugin = plugin;
        this.mgr = plugin.manager();
        this.id = e.getId();
    }

    @Override
    public boolean execute(CommandSender s, String label, String[] a) {
        Messages m = plugin.messages();
        Economy e = mgr.get(id);
        if (e == null) {
            m.send(s, "unknown-economy");
            return true;
        }
        if (!s.hasPermission("zseconomy.use")) {
            m.send(s, "no-permission");
            return true;
        }
        String sub = a.length == 0 ? "balance" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "balance":
            case "bal":
                balance(s, e, label, a);
                break;
            case "pay":
                pay(s, e, label, a);
                break;
            case "give":
            case "take":
            case "set":
                admin(s, e, label, sub, a);
                break;
            case "top":
                top(s, e);
                break;
            default:
                m.send(s, "usage", "label", label);
        }
        return true;
    }

    private void balance(CommandSender s, Economy e, String label, String[] a) {
        Messages m = plugin.messages();
        if (a.length < 2) {
            if (!(s instanceof Player)) {
                m.send(s, "usage", "label", label);
                return;
            }
            Player p = (Player) s;
            mgr.refresh(p);
            tell(s, "balance-self", e, "amount", Messages.num(mgr.balance(p.getUniqueId(), e)));
            return;
        }
        if (!s.hasPermission("zseconomy.balance.others")) {
            m.send(s, "no-permission");
            return;
        }
        UUID uuid = mgr.findUuid(a[1]);
        if (uuid == null) {
            m.send(s, "player-not-found");
            return;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            mgr.refresh(online);
        }
        tell(s, "balance-other", e, "player", mgr.nameOf(uuid),
                "amount", Messages.num(mgr.balance(uuid, e)));
    }

    private void pay(CommandSender s, Economy e, String label, String[] a) {
        Messages m = plugin.messages();
        if (!(s instanceof Player)) {
            m.send(s, "only-players");
            return;
        }
        Player from = (Player) s;
        if (!from.hasPermission("zseconomy.pay")) {
            m.send(s, "no-permission");
            return;
        }
        if (a.length < 3) {
            m.send(s, "usage", "label", label);
            return;
        }
        Player to = Bukkit.getPlayerExact(a[1]);
        if (to == null) {
            m.send(s, "player-offline");
            return;
        }
        if (to.getUniqueId().equals(from.getUniqueId())) {
            m.send(s, "cannot-pay-self");
            return;
        }
        long amount = parse(a[2]);
        if (amount <= 0) {
            m.send(s, "invalid-amount");
            return;
        }
        EconomyManager.Result r = mgr.transfer(from, to, e, amount);
        switch (r) {
            case OK:
                tell(from, "pay-sent", e, "player", to.getName(), "amount", Messages.num(amount));
                tell(to, "pay-received", e, "player", from.getName(), "amount", Messages.num(amount));
                break;
            case NO_FUNDS:
                tell(from, "not-enough", e);
                break;
            case NO_SPACE:
                tell(from, "target-no-space", e, "player", to.getName());
                break;
            default:
                m.send(from, "invalid-amount");
        }
    }

    private void admin(CommandSender s, Economy e, String label, String sub, String[] a) {
        Messages m = plugin.messages();
        if (!(s.hasPermission("zseconomy.admin") || s.hasPermission("zseconomy.admin." + id))) {
            m.send(s, "no-permission");
            return;
        }
        if (a.length < 3) {
            m.send(s, "usage-admin", "label", label);
            return;
        }
        Player target = Bukkit.getPlayerExact(a[1]);
        if (target == null) {
            m.send(s, "player-offline");
            return;
        }
        long amount = parse(a[2]);
        if (amount < 0 || (amount == 0 && !sub.equals("set"))) {
            m.send(s, "invalid-amount");
            return;
        }
        EconomyManager.Result r;
        if (sub.equals("give")) {
            r = mgr.give(target, e, amount);
        } else if (sub.equals("take")) {
            r = mgr.take(target, e, amount);
        } else {
            r = mgr.set(target, e, amount);
        }
        if (r != EconomyManager.Result.OK) {
            String key = r == EconomyManager.Result.NO_SPACE ? "target-no-space"
                    : r == EconomyManager.Result.NO_FUNDS ? "target-not-enough" : "invalid-amount";
            tell(s, key, e, "player", target.getName());
            return;
        }
        plugin.antiDupe().logAdmin(s.getName(), sub, e, target.getName(), amount);
        tell(s, sub + "-done", e, "player", target.getName(), "amount", Messages.num(amount));
        tell(target, sub + "-notify", e, "amount", Messages.num(amount));
    }

    private void top(CommandSender s, Economy e) {
        List<EconomyManager.TopEntry> list = mgr.top(id);
        tell(s, "top-header", e);
        if (list.isEmpty()) {
            tell(s, "top-empty", e);
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            EconomyManager.TopEntry t = list.get(i);
            tell(s, "top-line", e, "pos", i + 1, "player", t.name, "amount", Messages.num(t.balance));
        }
    }

    private void tell(CommandSender s, String key, Economy e, Object... kv) {
        Object[] all = new Object[kv.length + 4];
        all[0] = "economy";
        all[1] = e.getDisplayName();
        all[2] = "symbol";
        all[3] = e.getSymbol();
        System.arraycopy(kv, 0, all, 4, kv.length);
        plugin.messages().send(s, key, all);
    }

    private long parse(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    @Override
    public List<String> tabComplete(CommandSender s, String alias, String[] a) throws IllegalArgumentException {
        List<String> out = new ArrayList<>();
        boolean admin = s.hasPermission("zseconomy.admin") || s.hasPermission("zseconomy.admin." + id);
        if (a.length == 1) {
            out.add("balance");
            out.add("top");
            if (s.hasPermission("zseconomy.pay")) {
                out.add("pay");
            }
            if (admin) {
                out.add("give");
                out.add("take");
                out.add("set");
            }
            return filter(out, a[0]);
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (a.length == 2 && Arrays.asList("balance", "bal", "pay", "give", "take", "set").contains(sub)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                out.add(p.getName());
            }
            return filter(out, a[1]);
        }
        if (a.length == 3 && Arrays.asList("pay", "give", "take", "set").contains(sub)) {
            out.addAll(Arrays.asList("1", "10", "64", "100"));
            return filter(out, a[2]);
        }
        return out;
    }

    private static List<String> filter(List<String> in, String prefix) {
        List<String> r = new ArrayList<>();
        String p = prefix.toLowerCase(Locale.ROOT);
        for (String s : in) {
            if (s.toLowerCase(Locale.ROOT).startsWith(p)) {
                r.add(s);
            }
        }
        return r;
    }
}
