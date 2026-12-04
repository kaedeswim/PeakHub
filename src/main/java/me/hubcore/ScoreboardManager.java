package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/** Scoreboard lateral editable + Tab ordenado por rango (Vault) + header/footer. */
public class ScoreboardManager {
    private final HubCore pl;
    private final Map<UUID, Scoreboard> boards = new HashMap<UUID, Scoreboard>();
    private final Map<UUID, String> lastHF = new HashMap<UUID, String>();
    private BukkitTask task;
    private int tick = 0;

    public ScoreboardManager(HubCore pl) { this.pl = pl; }

    public void start() {
        if (task != null) task.cancel();
        long per = Math.max(1, pl.cfg("scoreboard").getLong("update-ticks", 20));
        task = Bukkit.getScheduler().runTaskTimer(pl, new Runnable() {
            public void run() { tick++; for (Player p : Bukkit.getOnlinePlayers()) update(p); }
        }, 20L, per);
    }

    public void remove(Player p) { pl.hcf.forget(p); boards.remove(p.getUniqueId()); lastHF.remove(p.getUniqueId()); }

    public void update(Player p) {
        try {
            FileConfiguration c = pl.cfg("scoreboard");
            Scoreboard sb = boards.get(p.getUniqueId());
            if (sb == null) { sb = Bukkit.getScoreboardManager().getNewScoreboard(); boards.put(p.getUniqueId(), sb); }
            if (p.getScoreboard() != sb) p.setScoreboard(sb);

            boolean on = c.getBoolean("enabled", true) && !c.getStringList("disabled-worlds").contains(p.getWorld().getName());
            Objective obj = sb.getObjective("hubcore");
            if (!on) { if (obj != null) obj.unregister(); }
            else {
                if (obj == null) { obj = sb.registerNewObjective("hubcore", "dummy"); obj.setDisplaySlot(DisplaySlot.SIDEBAR); }
                List<String> titles = c.getStringList("titles");
                String title = titles.isEmpty() ? "&6HubCore" : titles.get(tick % titles.size());
                title = Hooks.apply(p, title);
                obj.setDisplayName(Util.MINOR < 13 ? Util.cut(title, 32) : title);
                List<String> lines = c.getStringList("lines");
                int size = Math.min(15, lines.size());
                int lim = Util.MINOR >= 13 ? 64 : 16;
                for (int i = 0; i < size; i++) {
                    String[] parts = Util.split(Hooks.apply(p, lines.get(i)), lim);
                    String entry = ChatColor.values()[i].toString() + ChatColor.RESET;
                    Team t = sb.getTeam("hc_l" + i);
                    if (t == null) { t = sb.registerNewTeam("hc_l" + i); t.addEntry(entry); }
                    if (!parts[0].equals(t.getPrefix())) t.setPrefix(parts[0]);
                    if (!parts[1].equals(t.getSuffix())) t.setSuffix(parts[1]);
                    obj.getScore(entry).setScore(size - i);
                }
                for (int j = size; j < 15; j++) {
                    Team t = sb.getTeam("hc_l" + j);
                    if (t != null) { t.unregister(); sb.resetScores(ChatColor.values()[j].toString() + ChatColor.RESET); }
                }
            }
            if (pl.cfg("tab").getBoolean("enabled", true)) {
                applyTab(p, sb);
                headerFooter(p);
                if (pl.hcf.active()) pl.hcf.update(p); else pl.hcf.cleanup(p);   // tab HCF solo en versiones compatibles
            }
        } catch (Throwable t) {
            pl.getLogger().warning("Error actualizando scoreboard de " + p.getName() + ": " + t);
        }
    }

    private void applyTab(Player viewer, Scoreboard sb) {
        FileConfiguration t = pl.cfg("tab");
        List<String> order = new ArrayList<String>();
        for (String s : t.getStringList("sort-groups")) order.add(s.toLowerCase());
        int lim = Util.MINOR >= 13 ? 64 : 16;
        Set<String> expected = new HashSet<String>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            int idx = order.indexOf(Hooks.group(o).toLowerCase());
            if (idx < 0) idx = order.size();
            String name = String.format("%02d_", Math.min(idx, 99)) + Util.cut(o.getName(), 13);
            expected.add(name);
            Team team = sb.getTeam(name);
            if (team == null) team = sb.registerNewTeam(name);
            if (!team.hasEntry(o.getName())) team.addEntry(o.getName());
            String pre = Util.cut(Hooks.apply(o, t.getString("prefix-format", "%prefix%")), lim);
            String suf = Util.cut(Hooks.apply(o, t.getString("suffix-format", "")), lim);
            if (!pre.equals(team.getPrefix())) team.setPrefix(pre);
            if (!suf.equals(team.getSuffix())) team.setSuffix(suf);
        }
        for (Team team : new ArrayList<Team>(sb.getTeams()))
            if (team.getName().matches("\\d\\d_.*") && !expected.contains(team.getName())) team.unregister();
    }

    // ---------- Header / Footer multiversion ----------
    private void headerFooter(Player p) {
        FileConfiguration t = pl.cfg("tab");
        String h = Hooks.apply(p, join(t.getStringList("header")));
        String f = Hooks.apply(p, join(t.getStringList("footer")));
        String key = h + "\u0000" + f;
        if (key.equals(lastHF.get(p.getUniqueId()))) return;
        lastHF.put(p.getUniqueId(), key);
        try {
            try { Player.class.getMethod("setPlayerListHeaderFooter", String.class, String.class).invoke(p, h, f); return; }
            catch (NoSuchMethodException e) {}
            try {
                Player.class.getMethod("setPlayerListHeader", String.class).invoke(p, h);
                Player.class.getMethod("setPlayerListFooter", String.class).invoke(p, f);
                return;
            } catch (NoSuchMethodException e) {}
            legacyHF(p, h, f); // 1.8 - 1.12 (NMS por reflexion)
        } catch (Throwable ex) { /* silencioso */ }
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append("\n"); sb.append(l.get(i)); }
        return sb.toString();
    }

    private static String json(String s) {
        return "{\"text\":\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"}";
    }

    private void legacyHF(Player p, String h, String f) throws Exception {
        String v = Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
        String nms = "net.minecraft.server." + v + ".";
        Class<?> comp = Class.forName(nms + "IChatBaseComponent");
        Method ser = Class.forName(nms + "IChatBaseComponent$ChatSerializer").getMethod("a", String.class);
        Object hc = ser.invoke(null, json(h)), fc = ser.invoke(null, json(f));
        Class<?> pk = Class.forName(nms + "PacketPlayOutPlayerListHeaderFooter");
        Object packet = pk.getConstructor(comp).newInstance(hc);
        Field ff = pk.getDeclaredField("b");
        ff.setAccessible(true);
        ff.set(packet, fc);
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Object conn = handle.getClass().getField("playerConnection").get(handle);
        conn.getClass().getMethod("sendPacket", Class.forName(nms + "Packet")).invoke(conn, packet);
    }
}
