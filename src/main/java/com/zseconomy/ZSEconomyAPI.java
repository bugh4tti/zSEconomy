package com.zseconomy;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * API para otros plugins. Las operaciones que tocan inventarios
 * (getBalance, give, take, set, has) deben llamarse desde el hilo principal.
 */
public final class ZSEconomyAPI {

    private ZSEconomyAPI() {
    }

    private static EconomyManager mgr() {
        return ZSEconomy.getInstance().manager();
    }

    public static boolean exists(String economyId) {
        return mgr().get(economyId) != null;
    }

    /** Monedas físicas reales del jugador (hilo principal). */
    public static long getBalance(Player p, String economyId) {
        Economy e = mgr().get(economyId);
        return e == null ? 0L : mgr().count(p, e);
    }

    /** Último valor sincronizado (seguro desde cualquier hilo, también para jugadores offline). */
    public static long getCachedBalance(UUID uuid, String economyId) {
        Economy e = mgr().get(economyId);
        return e == null ? 0L : mgr().balance(uuid, e);
    }

    public static boolean has(Player p, String economyId, long amount) {
        return getBalance(p, economyId) >= amount;
    }

    /** Entrega monedas. Devuelve false si no hay espacio o el monto es inválido. */
    public static boolean give(Player p, String economyId, long amount) {
        Economy e = mgr().get(economyId);
        return e != null && mgr().give(p, e, amount) == EconomyManager.Result.OK;
    }

    /** Retira monedas. Devuelve false si no tiene suficientes. */
    public static boolean take(Player p, String economyId, long amount) {
        Economy e = mgr().get(economyId);
        return e != null && mgr().take(p, e, amount) == EconomyManager.Result.OK;
    }

    public static boolean set(Player p, String economyId, long amount) {
        Economy e = mgr().get(economyId);
        return e != null && mgr().set(p, e, amount) == EconomyManager.Result.OK;
    }

    /** Crea un ítem de moneda auténtico (con firma). */
    public static ItemStack createCoin(String economyId, int amount) {
        Economy e = mgr().get(economyId);
        return e == null ? null : ZSEconomy.getInstance().coins().create(e, amount);
    }

    /** Id de la economía si el ítem es una moneda auténtica; si no, null. */
    public static String getCoinEconomy(ItemStack item) {
        return ZSEconomy.getInstance().coins().idOf(item);
    }
}
