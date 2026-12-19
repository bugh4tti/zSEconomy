package com.zseconomy;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crea y valida las monedas. Cada moneda lleva en su PersistentDataContainer el id de la
 * economía y una firma HMAC-SHA256 hecha con una clave secreta del servidor (data/secret.key).
 * Copiar nombre, lore o material no sirve: sin la firma correcta la moneda es falsa.
 */
public final class CoinManager {

    public enum State { NONE, VALID, FORGED }

    private final NamespacedKey idKey;
    private final NamespacedKey sigKey;
    private final File secretFile;
    private final Map<String, String> sigCache = new ConcurrentHashMap<>();
    private byte[] secret;

    public CoinManager(ZSEconomy plugin) {
        this.idKey = new NamespacedKey(plugin, "coin_id");
        this.sigKey = new NamespacedKey(plugin, "coin_sig");
        this.secretFile = new File(plugin.getDataFolder(), "data/secret.key");
        loadSecret();
    }

    private void loadSecret() {
        try {
            if (secretFile.exists()) {
                secret = Files.readAllBytes(secretFile.toPath());
            }
            if (secret == null || secret.length < 32) {
                secret = new byte[64];
                new SecureRandom().nextBytes(secret);
                secretFile.getParentFile().mkdirs();
                Files.write(secretFile.toPath(), secret);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo cargar data/secret.key", ex);
        }
    }

    private String sign(String id) {
        if (sigCache.size() > 512) {
            sigCache.clear();
        }
        return sigCache.computeIfAbsent(id, k -> {
            try {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(secret, "HmacSHA256"));
                byte[] h = mac.doFinal(k.getBytes(StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 16; i++) {
                    sb.append(String.format("%02x", h[i]));
                }
                return sb.toString();
            } catch (GeneralSecurityException ex) {
                throw new IllegalStateException(ex);
            }
        });
    }

    private boolean validSig(String id, String sig) {
        return MessageDigest.isEqual(
                sign(id).getBytes(StandardCharsets.UTF_8),
                sig.getBytes(StandardCharsets.UTF_8));
    }

    public State state(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return State.NONE;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(idKey, PersistentDataType.STRING);
        String sig = pdc.get(sigKey, PersistentDataType.STRING);
        if (id == null && sig == null) {
            return State.NONE;
        }
        if (id == null || sig == null) {
            return State.FORGED;
        }
        return validSig(id, sig) ? State.VALID : State.FORGED;
    }

    /** Devuelve el id de la economía si el ítem es una moneda auténtica; si no, null. */
    public String idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(idKey, PersistentDataType.STRING);
        String sig = pdc.get(sigKey, PersistentDataType.STRING);
        if (id == null || sig == null) {
            return null;
        }
        return validSig(id, sig) ? id : null;
    }

    public ItemStack create(Economy e, int amount) {
        ItemStack item = new ItemStack(e.getMaterial(), amount);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(e.getDisplayName());

        List<String> lore = new ArrayList<>();
        for (String line : e.getLore()) {
            lore.add(Messages.color(line
                    .replace("{economy}", e.getDisplayName())
                    .replace("{symbol}", e.getSymbol())));
        }
        meta.setLore(lore);

        if (e.getCustomModelData() > 0) {
            meta.setCustomModelData(e.getCustomModelData());
        }

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(idKey, PersistentDataType.STRING, e.getId());
        pdc.set(sigKey, PersistentDataType.STRING, sign(e.getId()));

        item.setItemMeta(meta);
        return item;
    }
}
