package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Tipos: TRAIL (estela), AURA (anillo de particulas), HAT (sombrero), SUIT (armadura de cuero, con rainbow). */
public class CosmeticManager {
    public static class Cosmetic {
        public final String id, type; public final ConfigurationSection sec;
        Cosmetic(String id, String type, ConfigurationSection sec) { this.id = id; this.type = type; this.sec = sec; }
    }

    private final HubCore pl;
    private final Map<String, Cosmetic> all = new LinkedHashMap<String, Cosmetic>();
    private final Map<UUID, Map<String, String>> active = new HashMap<UUID, Map<String, String>>();
    private final Map<UUID, Location> last = new HashMap<UUID, Location>();
    private final File dataFile;
    private YamlConfiguration data;
    private BukkitTask task;
    private int t = 0;

    public CosmeticManager(HubCore pl) { this.pl = pl; this.dataFile = new File(pl.getDataFolder(), "data.yml"); }

    public void load() {
        all.clear();
        ConfigurationSection s = pl.cfg("cosmetics").getConfigurationSection("cosmetics");
        if (s != null) for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c != null) all.put(id.toLowerCase(), new Cosmetic(id.toLowerCase(), c.getString("type", "TRAIL").toUpperCase(), c));
        }
        data = YamlConfiguration.loadConfiguration(dataFile);
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(pl, new Runnable() { public void run() { tick(); } }, 20L, 2L);
        for (Player p : Bukkit.getOnlinePlayers()) onJoin(p);
    }

    public Collection<Cosmetic> all() { return all.values(); }
    public Cosmetic get(String id) { return all.get(id.toLowerCase()); }

    public boolean has(Player p, Cosmetic c) {
        return p.hasPermission(c.sec.getString("permission", "hubcore.cosmetic." + c.id)) || p.hasPermission("hubcore.cosmetic.*");
    }
    public boolean isActive(Player p, Cosmetic c) {
        Map<String, String> m = active.get(p.getUniqueId());
        return m != null && c.id.equals(m.get(c.type));
    }

    public void equip(Player p, Cosmetic c) {
        if (!has(p, c)) { pl.send(p, "cosmetic-locked"); return; }
        if (isActive(p, c)) { unequip(p, c.type); pl.send(p, "cosmetic-removed"); return; }
        if (c.type.equals("HAT")) unequip(p, "SUIT");
        if (c.type.equals("SUIT")) unequip(p, "HAT");
        Map<String, String> m = active.get(p.getUniqueId());
        if (m == null) { m = new HashMap<String, String>(); active.put(p.getUniqueId(), m); }
        m.put(c.type, c.id);
        if (c.type.equals("HAT")) p.getInventory().setHelmet(Util.item(c.sec, p));
        if (c.type.equals("SUIT")) applySuit(p, c, Util.parseColor(c.sec.getString("color", "255,255,255")));
        pl.send(p, "cosmetic-equipped", "%name%", Hooks.apply(p, c.sec.getString("name", c.id)));
    }

    public void unequip(Player p, String type) {
        Map<String, String> m = active.get(p.getUniqueId());
        if (m != null) m.remove(type);
        if (type.equals("HAT")) p.getInventory().setHelmet(null);
        if (type.equals("SUIT")) p.getInventory().setArmorContents(new ItemStack[4]);
    }

    public void clear(Player p) {
        for (String ty : new String[]{"TRAIL", "AURA", "HAT", "SUIT"}) unequip(p, ty);
        active.remove(p.getUniqueId());
        pl.send(p, "cosmetics-cleared");
    }

    public void onJoin(Player p) {
        ConfigurationSection s = data == null ? null : data.getConfigurationSection("players." + p.getUniqueId());
        if (s == null) return;
        for (String type : s.getKeys(false)) {
            Cosmetic c = get(s.getString(type, ""));
            if (c != null && has(p, c)) {
                Map<String, String> m = active.get(p.getUniqueId());
                if (m == null) { m = new HashMap<String, String>(); active.put(p.getUniqueId(), m); }
                m.put(c.type, c.id);
                if (c.type.equals("HAT")) p.getInventory().setHelmet(Util.item(c.sec, p));
                if (c.type.equals("SUIT")) applySuit(p, c, Util.parseColor(c.sec.getString("color", "255,255,255")));
            }
        }
    }

    public void onQuit(Player p) {
        Map<String, String> m = active.remove(p.getUniqueId());
        last.remove(p.getUniqueId());
        data.set("players." + p.getUniqueId(), null);
        if (m != null) for (Map.Entry<String, String> e : m.entrySet()) data.set("players." + p.getUniqueId() + "." + e.getKey(), e.getValue());
        save();
    }

    public void save() {
        if (data == null) return;
        try { data.save(dataFile); } catch (IOException e) { pl.getLogger().warning("No se pudo guardar data.yml"); }
    }

    private void applySuit(Player p, Cosmetic c, org.bukkit.Color col) {
        if (col == null) col = org.bukkit.Color.WHITE;
        Material[] mats = {Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
        ItemStack[] arr = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            ItemStack it = new ItemStack(mats[i]);
            LeatherArmorMeta m = (LeatherArmorMeta) it.getItemMeta();
            m.setColor(col);
            it.setItemMeta(m);
            arr[3 - i] = it; // setArmorContents: botas, pantalon, peto, casco
        }
        p.getInventory().setArmorContents(arr);
    }

    private void tick() {
        t++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Map<String, String> m = active.get(p.getUniqueId());
            if (m == null || m.isEmpty()) continue;
            for (Map.Entry<String, String> e : m.entrySet()) {
                Cosmetic c = get(e.getValue());
                if (c == null) continue;
                String type = e.getKey();
                String part = c.sec.getString("particle", "FLAME");
                int count = c.sec.getInt("count", 2);
                if (type.equals("TRAIL")) {
                    Location prev = last.get(p.getUniqueId());
                    Location now = p.getLocation();
                    if (prev == null || prev.getWorld() != now.getWorld() || prev.distanceSquared(now) > 0.01) {
                        Util.particle(now.clone().add(0, 0.15, 0), part, count, 0.15, 0.01);
                    }
                    last.put(p.getUniqueId(), now);
                } else if (type.equals("AURA")) {
                    double r = c.sec.getDouble("radius", 0.8);
                    for (int k = 0; k < 3; k++) {
                        double a = t * 0.25 + k * (Math.PI * 2 / 3);
                        Location l = p.getLocation().add(Math.cos(a) * r, 0.6 + (Math.sin(t * 0.1) + 1) * 0.6, Math.sin(a) * r);
                        Util.particle(l, part, 1, 0, 0);
                    }
                } else if (type.equals("SUIT") && c.sec.getBoolean("rainbow") && t % 3 == 0) {
                    java.awt.Color j = java.awt.Color.getHSBColor((t % 100) / 100f, 1f, 1f);
                    applySuit(p, c, org.bukkit.Color.fromRGB(j.getRed(), j.getGreen(), j.getBlue()));
                }
            }
        }
    }
}
