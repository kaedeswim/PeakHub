package me.hubcore;

import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {
    private static final Pattern HEX = Pattern.compile("&#([A-Fa-f0-9]{6})");
    public static final int MINOR = parseMinor();
    private static final boolean MODERN_PARTICLES = classExists("org.bukkit.Particle");

    private static int parseMinor() {
        try { return Integer.parseInt(Bukkit.getBukkitVersion().split("-")[0].split("\\.")[1]); }
        catch (Exception e) { return 8; }
    }
    private static boolean classExists(String n) { try { Class.forName(n); return true; } catch (Throwable t) { return false; } }

    public static String color(String s) {
        if (s == null) return "";
        if (MINOR >= 16) {
            Matcher m = HEX.matcher(s);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                StringBuilder r = new StringBuilder("\u00a7x");
                for (char c : m.group(1).toCharArray()) r.append('\u00a7').append(c);
                m.appendReplacement(sb, Matcher.quoteReplacement(r.toString()));
            }
            m.appendTail(sb);
            s = sb.toString();
        }
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public static String cut(String s, int n) {
        if (s == null) return "";
        if (s.length() <= n) return s;
        String r = s.substring(0, n);
        if (r.endsWith("\u00a7")) r = r.substring(0, n - 1);
        return r;
    }

    /** Divide una linea en prefix/suffix respetando colores (para scoreboard). */
    public static String[] split(String text, int limit) {
        if (text.length() <= limit) return new String[]{text, ""};
        int cut = limit;
        if (text.charAt(cut - 1) == '\u00a7') cut--;
        String prefix = text.substring(0, cut);
        String rest = ChatColor.getLastColors(prefix) + text.substring(cut);
        return new String[]{prefix, cut(rest, limit)};
    }

    /** Acepta varios nombres separados por | (ej: BLACK_STAINED_GLASS_PANE|STAINED_GLASS_PANE) */
    public static Material material(String names) {
        if (names == null) return null;
        for (String n : names.split("\\|")) {
            Material m = Material.matchMaterial(n.trim().toUpperCase());
            if (m != null) return m;
        }
        return null;
    }

    public static ItemStack item(ConfigurationSection s, Player p) {
        Material m = material(s.getString("material", "STONE"));
        if (m == null) m = Material.STONE;
        ItemStack it = new ItemStack(m, Math.max(1, s.getInt("amount", 1)), (short) s.getInt("data", 0));
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return it;
        if (s.contains("name")) meta.setDisplayName(Hooks.apply(p, s.getString("name")));
        if (s.contains("lore")) {
            List<String> l = new ArrayList<String>();
            for (String x : s.getStringList("lore")) l.add(Hooks.apply(p, x));
            meta.setLore(l);
        }
        if (s.getBoolean("glow")) {
            Enchantment e = Enchantment.getByName("DURABILITY");
            if (e == null) e = Enchantment.getByName("UNBREAKING");
            if (e != null) meta.addEnchant(e, 1, true);
        }
        if (meta instanceof LeatherArmorMeta && s.contains("color")) {
            org.bukkit.Color c = parseColor(s.getString("color"));
            if (c != null) ((LeatherArmorMeta) meta).setColor(c);
        }
        try { meta.addItemFlags(ItemFlag.values()); } catch (Throwable ignored) {}
        it.setItemMeta(meta);
        return it;
    }

    public static org.bukkit.Color parseColor(String s) {
        try {
            String[] a = s.split(",");
            return org.bukkit.Color.fromRGB(Integer.parseInt(a[0].trim()), Integer.parseInt(a[1].trim()), Integer.parseInt(a[2].trim()));
        } catch (Exception e) { return null; }
    }

    public static void sound(Player p, String names, float vol, float pitch) {
        if (names == null || names.isEmpty()) return;
        for (String n : names.split("\\|")) {
            try { p.playSound(p.getLocation(), Sound.valueOf(n.trim().toUpperCase()), vol, pitch); return; }
            catch (Throwable ignored) {}
        }
    }

    /** Particulas multiversion: prueba cada nombre contra Particle (1.9+) o Effect (1.8). */
    public static void particle(Location l, String names, int count, double offset, double speed) {
        if (names == null || l.getWorld() == null) return;
        for (String n : names.split("\\|")) {
            n = n.trim().toUpperCase();
            try {
                if (MODERN_PARTICLES) {
                    Class<?> pc = Class.forName("org.bukkit.Particle");
                    Object part = pc.getMethod("valueOf", String.class).invoke(null, n);
                    Method m = World.class.getMethod("spawnParticle", pc, Location.class, int.class,
                            double.class, double.class, double.class, double.class);
                    m.invoke(l.getWorld(), part, l, count, offset, offset, offset, speed);
                } else {
                    l.getWorld().playEffect(l, Effect.valueOf(n), 0);
                }
                return;
            } catch (Throwable ignored) {}
        }
    }

    public static void setHidden(Plugin pl, Player viewer, Player target, boolean hide) {
        String name = hide ? "hidePlayer" : "showPlayer";
        try { Player.class.getMethod(name, Plugin.class, Player.class).invoke(viewer, pl, target); return; } catch (Throwable ignored) {}
        try { Player.class.getMethod(name, Player.class).invoke(viewer, target); } catch (Throwable ignored) {}
    }

    public static void call(Class<?> c, Object o, String method, Class<?> type, Object arg) {
        try { c.getMethod(method, type).invoke(o, arg); } catch (Throwable ignored) {}
    }
    public static boolean hasMethod(Class<?> c, String name, Class<?> type) {
        try { c.getMethod(name, type); return true; } catch (Throwable t) { return false; }
    }
}
