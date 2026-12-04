package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Hooks {
    private static VaultHook vault;
    private static Method papi;
    private static final Pattern COUNT = Pattern.compile("%count_([^%]+)%");

    public static void init(HubCore pl) {
        vault = null;
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            try { vault = new VaultHook(); pl.getLogger().info("Vault encontrado: permisos/prefijos activos."); }
            catch (Throwable t) { pl.getLogger().warning("No se pudo enlazar Vault: " + t.getMessage()); }
        } else pl.getLogger().warning("Vault no encontrado: se usaran los prefijos de tab.yml (group-prefixes).");
    }

    public static boolean hasVault() { return vault != null; }

    public static String group(Player p) {
        String g = vault == null ? null : vault.group(p);
        return (g == null || g.isEmpty()) ? "default" : g;
    }
    public static String rawPrefix(Player p) {
        String s = vault == null ? null : vault.prefix(p);
        if (s == null || s.isEmpty()) {
            org.bukkit.configuration.file.FileConfiguration t = HubCore.get().cfg("tab");
            s = t.getString("group-prefixes." + group(p).toLowerCase(), t.getString("group-prefixes.default", "&7"));
        }
        return s;
    }
    public static String rawSuffix(Player p) {
        String s = vault == null ? null : vault.suffix(p);
        if (s == null || s.isEmpty()) s = HubCore.get().cfg("tab").getString("group-suffixes." + group(p).toLowerCase(), "");
        return s;
    }

    public static int ping(Player p) {
        try { return (Integer) Player.class.getMethod("getPing").invoke(p); } catch (Throwable ignored) {}
        try { Object h = p.getClass().getMethod("getHandle").invoke(p); return h.getClass().getField("ping").getInt(h); }
        catch (Throwable t) { return 0; }
    }

    public static String apply(Player p, String text) {
        if (text == null) return "";
        HubCore pl = HubCore.get();
        String s = text
                .replace("%server%", pl.cfg("config").getString("server-name", "Server"))
                .replace("%online%", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("%max%", String.valueOf(Bukkit.getMaxPlayers()))
                .replace("%time%", new SimpleDateFormat("HH:mm").format(new Date()));
        Matcher m = COUNT.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            Integer c = pl.counts.get(m.group(1).toLowerCase());
            m.appendReplacement(sb, String.valueOf(c == null ? 0 : c));
        }
        m.appendTail(sb);
        s = sb.toString();
        if (p != null) {
            String g = group(p);
            s = s.replace("%player%", p.getName())
                    .replace("%displayname%", p.getDisplayName())
                    .replace("%world%", p.getWorld().getName())
                    .replace("%group%", g)
                    .replace("%rank%", g.substring(0, 1).toUpperCase() + g.substring(1))
                    .replace("%prefix%", rawPrefix(p))
                    .replace("%suffix%", rawSuffix(p))
                    .replace("%ping%", String.valueOf(ping(p)));
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                try {
                    if (papi == null) papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI").getMethod("setPlaceholders", Player.class, String.class);
                    s = (String) papi.invoke(null, p, s);
                } catch (Throwable ignored) {}
            }
        }
        return Util.color(s);
    }
}
