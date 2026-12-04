package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.command.*;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.util.*;

public class CommandHandler implements CommandExecutor, TabCompleter {
    private final HubCore pl;
    public CommandHandler(HubCore pl) { this.pl = pl; }

    private boolean perm(CommandSender s, String p) {
        if (s.hasPermission(p) || s.hasPermission("hubcore.admin")) return true;
        pl.send(s, "no-permission");
        return false;
    }
    private static String join(String[] a, int from) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < a.length; i++) { if (i > from) sb.append(' '); sb.append(a[i]); }
        return sb.toString();
    }

    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String c = cmd.getName().toLowerCase();
        if (c.equals("hubcore")) {
            if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
                if (!perm(s, "hubcore.admin")) return true;
                pl.reload();
                pl.send(s, "reloaded");
            } else s.sendMessage(Util.color("&b&lPeak Hub &7v" + pl.getDescription().getVersion() + " &8| &7by &bKaede &8| &f/hubcore reload"));
            return true;
        }

        // ---------- Comandos utiles (funcionan tambien desde consola con jugador objetivo) ----------
        if (c.equals("gm")) {
            if (!perm(s, "hubcore.gamemode")) return true;
            if (a.length < 1 || parseMode(a[0]) == null) { pl.send(s, "gm-usage"); return true; }
            gm(s, parseMode(a[0]), a.length > 1 ? a[1] : null);
            return true;
        }
        if (c.equals("gms") || c.equals("gmc") || c.equals("gma") || c.equals("gmsp")) {
            if (!perm(s, "hubcore.gamemode")) return true;
            GameMode m = c.equals("gms") ? GameMode.SURVIVAL : c.equals("gmc") ? GameMode.CREATIVE : c.equals("gma") ? GameMode.ADVENTURE : GameMode.SPECTATOR;
            gm(s, m, a.length > 0 ? a[0] : null);
            return true;
        }
        if (c.equals("fly") || c.equals("heal") || c.equals("feed")) {
            String perm = c.equals("fly") ? "hubcore.fly" : "hubcore.heal";
            if (!perm(s, perm)) return true;
            Player t = target(s, a.length > 0 ? a[0] : null);
            if (t == null) return true;
            if (c.equals("fly")) {
                boolean on = !pl.flyMode.contains(t.getUniqueId());
                if (on) { pl.flyMode.add(t.getUniqueId()); t.setAllowFlight(true); t.setFlying(true); }
                else { pl.flyMode.remove(t.getUniqueId()); t.setFlying(false); t.setAllowFlight(pl.cfg("config").getBoolean("double-jump.enabled", true)); }
                pl.send(t, on ? "fly-on" : "fly-off");
            } else if (c.equals("heal")) {
                t.setHealth(t.getMaxHealth()); t.setFoodLevel(20); t.setFireTicks(0);
                pl.send(t, "healed");
            } else { t.setFoodLevel(20); t.setSaturation(20f); pl.send(t, "fed"); }
            return true;
        }

        if (!(s instanceof Player)) { s.sendMessage("Solo jugadores."); return true; }
        Player p = (Player) s;
        if (c.equals("spawn")) { pl.spawns.teleport(p, a.length > 0 ? a[0] : null); return true; }
        if (c.equals("cosmetics")) { pl.gui.openCosmetics(p); return true; }
        if (c.equals("selector")) { pl.gui.openSelector(p); return true; }
        if (c.equals("spawns")) {
            if (!perm(p, "hubcore.admin")) return true;
            pl.send(p, "spawn-list", "%list%", pl.spawns.names().toString());
            return true;
        }
        if (c.equals("setspawn")) {
            if (!perm(p, "hubcore.admin")) return true;
            String name = a.length > 0 ? a[0] : "spawn" + (pl.spawns.names().size() + 1);
            pl.spawns.set(name, p.getLocation());
            pl.send(p, "spawn-set", "%name%", name);
            return true;
        }
        if (c.equals("delspawn")) {
            if (!perm(p, "hubcore.admin")) return true;
            if (a.length < 1) { p.sendMessage(Util.color("&cUso: /delspawn <nombre>")); return true; }
            pl.send(p, pl.spawns.remove(a[0]) ? "spawn-deleted" : "spawn-not-found", "%name%", a[0]);
            return true;
        }
        if (c.equals("npc")) { npc(p, a); return true; }
        return true;
    }

    private GameMode parseMode(String s) {
        s = s.toLowerCase();
        if (s.equals("0") || s.equals("s") || s.equals("survival")) return GameMode.SURVIVAL;
        if (s.equals("1") || s.equals("c") || s.equals("creative")) return GameMode.CREATIVE;
        if (s.equals("2") || s.equals("a") || s.equals("adventure")) return GameMode.ADVENTURE;
        if (s.equals("3") || s.equals("sp") || s.equals("spectator")) return GameMode.SPECTATOR;
        return null;
    }

    private Player target(CommandSender s, String name) {
        if (name != null) {
            Player t = Bukkit.getPlayerExact(name);
            if (t == null) pl.send(s, "player-not-found", "%player%", name);
            return t;
        }
        if (s instanceof Player) return (Player) s;
        pl.send(s, "player-not-found", "%player%", "?");
        return null;
    }

    private void gm(CommandSender s, GameMode m, String name) {
        Player t = target(s, name);
        if (t == null) return;
        t.setGameMode(m);
        pl.send(t, "gamemode-set", "%mode%", m.name().toLowerCase());
        if (t != s) pl.send(s, "gamemode-set-other", "%mode%", m.name().toLowerCase(), "%player%", t.getName());
    }

    private void npc(Player p, String[] a) {
        if (!perm(p, "hubcore.admin")) return;
        if (a.length == 0) { for (String l : pl.cfg("config").getStringList("messages.npc-help")) p.sendMessage(Util.color(l)); return; }
        String sub = a[0].toLowerCase();
        if (sub.equals("list")) { pl.send(p, "npc-list", "%list%", pl.npcs.all().keySet().toString()); return; }
        if (a.length < 2) { p.sendMessage(Util.color("&cFalta el id del NPC.")); return; }
        if (sub.equals("create")) {
            if (pl.npcs.get(a[1]) != null) { pl.send(p, "npc-exists"); return; }
            EntityType t = EntityType.VILLAGER;
            if (a.length > 2) try { t = EntityType.valueOf(a[2].toUpperCase()); } catch (Exception e) { pl.send(p, "npc-bad-type"); return; }
            Location l = p.getLocation();
            pl.npcs.create(a[1], l, t);
            pl.send(p, "npc-created", "%id%", a[1]);
            return;
        }
        NpcManager.Npc n = pl.npcs.get(a[1]);
        if (n == null) { pl.send(p, "npc-not-found", "%id%", a[1]); return; }
        if (sub.equals("remove")) { pl.npcs.remove(n); pl.send(p, "npc-removed"); return; }
        if (sub.equals("movehere")) { n.loc = p.getLocation().clone(); pl.npcs.respawn(n); pl.send(p, "npc-updated"); return; }
        if (sub.equals("respawn")) { pl.npcs.respawn(n); pl.send(p, "npc-updated"); return; }
        if (a.length < 3 && !sub.equals("clearholo") && !sub.equals("clearactions")) { p.sendMessage(Util.color("&cFaltan argumentos.")); return; }
        if (sub.equals("name")) n.name = join(a, 2);
        else if (sub.equals("type")) { try { n.type = EntityType.valueOf(a[2].toUpperCase()); } catch (Exception e) { pl.send(p, "npc-bad-type"); return; } }
        else if (sub.equals("action")) { n.actions.clear(); n.actions.add(join(a, 2)); }
        else if (sub.equals("addaction")) n.actions.add(join(a, 2));
        else if (sub.equals("clearactions")) n.actions.clear();
        else if (sub.equals("addholo")) n.holos.add(join(a, 2));
        else if (sub.equals("clearholo")) n.holos.clear();
        else { p.sendMessage(Util.color("&cSubcomando desconocido. Usa /npc")); return; }
        pl.npcs.respawn(n);
        pl.send(p, "npc-updated");
    }

    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<String>();
        String c = cmd.getName().toLowerCase();
        if (c.equals("gm")) {
            if (a.length == 1) out.addAll(Arrays.asList("survival", "creative", "adventure", "spectator", "0", "1", "2", "3"));
            else return null; // nombres de jugadores
        } else if (c.equals("gms") || c.equals("gmc") || c.equals("gma") || c.equals("gmsp") || c.equals("fly") || c.equals("heal") || c.equals("feed")) {
            return null;
        } else if (c.equals("npc")) {
            if (a.length == 1) out.addAll(Arrays.asList("create", "remove", "list", "name", "type", "action", "addaction", "clearactions", "addholo", "clearholo", "movehere", "respawn"));
            else if (a.length == 2 && !a[0].equalsIgnoreCase("create")) out.addAll(pl.npcs.all().keySet());
            else if (a.length == 3 && (a[0].equalsIgnoreCase("create") || a[0].equalsIgnoreCase("type")))
                out.addAll(Arrays.asList("VILLAGER", "ZOMBIE", "SKELETON", "CREEPER", "PIG", "COW", "ARMOR_STAND", "IRON_GOLEM", "BLAZE"));
        } else if ((c.equals("spawn") || c.equals("delspawn")) && a.length == 1) out.addAll(pl.spawns.names());
        else if (c.equals("hubcore") && a.length == 1) out.add("reload");
        List<String> res = new ArrayList<String>();
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase();
        for (String o : out) if (o.toLowerCase().startsWith(last)) res.add(o);
        return res;
    }
}
