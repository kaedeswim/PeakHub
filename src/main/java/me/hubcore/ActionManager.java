package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.*;

/**
 * Sistema de acciones unico para hotbar, selector, NPCs y cosmeticos.
 * Formato: "[TAG] valor". Tags: MESSAGE, BROADCAST, COMMAND, CONSOLE, SERVER, OPEN, CLOSE, SOUND, TELEPORT, TOGGLE, COSMETIC
 */
public class ActionManager {
    private final HubCore pl;
    private final Set<UUID> hiding = new HashSet<UUID>();

    public ActionManager(HubCore pl) { this.pl = pl; }

    public boolean isHiding(Player p) { return hiding.contains(p.getUniqueId()); }
    public void forget(Player p) { hiding.remove(p.getUniqueId()); }

    public void run(Player p, List<String> list) {
        if (list == null) return;
        for (String a : list) run(p, a);
    }

    public void run(final Player p, String raw) {
        String a = raw.trim();
        String tag = "MESSAGE", val = a;
        if (a.startsWith("[") && a.indexOf(']') > 0) {
            int e = a.indexOf(']');
            tag = a.substring(1, e).trim().toUpperCase();
            val = a.substring(e + 1).trim();
        }
        String v = val.replace("%player%", p.getName());
        if (tag.equals("MESSAGE")) p.sendMessage(Hooks.apply(p, v));
        else if (tag.equals("BROADCAST")) Bukkit.broadcastMessage(Hooks.apply(p, v));
        else if (tag.equals("COMMAND")) p.performCommand(v.startsWith("/") ? v.substring(1) : v);
        else if (tag.equals("CONSOLE")) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), v.startsWith("/") ? v.substring(1) : v);
        else if (tag.equals("SERVER")) connect(p, v);
        else if (tag.equals("CLOSE")) p.closeInventory();
        else if (tag.equals("OPEN")) {
            if (v.equalsIgnoreCase("selector")) pl.gui.openSelector(p);
            else if (v.equalsIgnoreCase("cosmetics")) pl.gui.openCosmetics(p);
        } else if (tag.equals("SOUND")) {
            String[] s = v.split(":");
            float vol = 1f, pit = 1f;
            try { if (s.length > 1) vol = Float.parseFloat(s[1]); if (s.length > 2) pit = Float.parseFloat(s[2]); } catch (Exception ignored) {}
            Util.sound(p, s[0], vol, pit);
        } else if (tag.equals("TELEPORT")) pl.spawns.teleport(p, v.isEmpty() ? null : v);
        else if (tag.equals("TOGGLE") && v.equalsIgnoreCase("visibility")) toggleVisibility(p);
        else if (tag.equals("TITLE")) {
            String[] t = Hooks.apply(p, v).split(";", 2);
            Titles.title(p, t[0], t.length > 1 ? t[1] : "", 10, 50, 10);
        } else if (tag.equals("ACTIONBAR")) Titles.actionBar(p, Hooks.apply(p, v));
        else if (tag.equals("COSMETIC")) {
            if (v.equalsIgnoreCase("none")) pl.cosmetics.clear(p);
            else { CosmeticManager.Cosmetic c = pl.cosmetics.get(v); if (c != null) pl.cosmetics.equip(p, c); }
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof HubGui) pl.gui.openCosmetics(p);
        }
    }

    public void connect(Player p, String server) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(b);
            o.writeUTF("Connect");
            o.writeUTF(server);
            p.sendPluginMessage(pl, "BungeeCord", b.toByteArray());
        } catch (Exception e) { pl.getLogger().warning("No se pudo conectar a " + server); }
    }

    public void toggleVisibility(Player p) {
        boolean hide = !hiding.contains(p.getUniqueId());
        if (hide) hiding.add(p.getUniqueId()); else hiding.remove(p.getUniqueId());
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p)) Util.setHidden(pl, p, o, hide);
        pl.send(p, hide ? "players-hidden" : "players-shown");
    }
}
