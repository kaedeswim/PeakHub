package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Tab estilo HCF: 80 slots (4 columnas x 20 filas) con jugadores falsos por paquetes (NMS por reflexion).
 * Solo se activa en servidores <= max-minor-version (por defecto 1.8.x). En versiones superiores,
 * o si algo falla, NO se activa y se usa la tab normal (ScoreboardManager).
 */
public class HcfTab {
    private static final int SLOTS = 80, ROWS = 20;

    private final HubCore pl;
    private final Map<UUID, String[]> sent = new HashMap<UUID, String[]>();
    private final UUID[] ids = new UUID[SLOTS];
    private boolean ready, failed;

    private Class<?> cInfo, cPacket;
    private Method serA;
    private Object ADD, UPD, REM, NOT_SET;
    private Constructor<?> dataCtor, profileCtor, infoCtor;
    private Field fAction, fList;
    private List<String> playersCache = new ArrayList<String>();
    private long cacheTime;

    public HcfTab(HubCore pl) {
        this.pl = pl;
        for (int i = 0; i < SLOTS; i++) ids[i] = UUID.nameUUIDFromBytes(("hubcore-hcf-tab-" + i).getBytes());
    }

    /** true si la tab HCF esta habilitada, la version lo permite y los paquetes funcionan. */
    public boolean active() {
        if (failed) return false;
        FileConfiguration t = pl.cfg("tab");
        if (!t.getBoolean("hcf-tab.enabled", true)) return false;
        if (Util.MINOR > t.getInt("hcf-tab.max-minor-version", 8)) return false;
        if (!ready) {
            try { init(); ready = true; pl.getLogger().info("Tab HCF (80 slots) ACTIVADA."); }
            catch (Throwable e) {
                failed = true;
                pl.getLogger().warning("Tab HCF no disponible en esta version (" + e + "). Se usa la tab normal.");
                return false;
            }
        }
        return true;
    }

    private static Object en(Class<?> c, String n) {
        for (Object o : c.getEnumConstants()) if (((Enum<?>) o).name().equals(n)) return o;
        return null;
    }

    private void init() throws Exception {
        String v = Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3];
        String n = "net.minecraft.server." + v + ".";
        cInfo = Class.forName(n + "PacketPlayOutPlayerInfo");
        Class<?> cAction = Class.forName(n + "PacketPlayOutPlayerInfo$EnumPlayerInfoAction");
        Class<?> cData = Class.forName(n + "PacketPlayOutPlayerInfo$PlayerInfoData");
        Class<?> cGm = Class.forName(n + "WorldSettings$EnumGamemode");
        serA = Class.forName(n + "IChatBaseComponent$ChatSerializer").getMethod("a", String.class);
        cPacket = Class.forName(n + "Packet");
        Class<?> cProfile = Class.forName("com.mojang.authlib.GameProfile");
        profileCtor = cProfile.getConstructor(UUID.class, String.class);
        ADD = en(cAction, "ADD_PLAYER");
        UPD = en(cAction, "UPDATE_DISPLAY_NAME");
        REM = en(cAction, "REMOVE_PLAYER");
        NOT_SET = en(cGm, "NOT_SET");
        infoCtor = cInfo.getConstructor();
        for (Constructor<?> k : cData.getDeclaredConstructors()) if (k.getParameterTypes().length == 5) dataCtor = k;
        if (dataCtor == null || ADD == null || UPD == null || REM == null) throw new IllegalStateException("estructura NMS inesperada");
        dataCtor.setAccessible(true);
        fAction = cInfo.getDeclaredField("a"); fAction.setAccessible(true);
        fList = cInfo.getDeclaredField("b"); fList.setAccessible(true);
    }

    private static String json(String s) {
        return "{\"text\":\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void send(Player p, Object action, List<Integer> slots, String[] texts) throws Exception {
        if (slots.isEmpty()) return;
        Object pk = infoCtor.newInstance();
        fAction.set(pk, action);
        List list = (List) fList.get(pk);
        int ping = pl.cfg("tab").getInt("hcf-tab.ping", 0);
        for (int slot : slots) {
            Object prof = profileCtor.newInstance(ids[slot], String.format("%03d", slot));
            Object comp = action == REM ? null : serA.invoke(null, json(texts[slot]));
            list.add(dataCtor.newInstance(pk, prof, ping, NOT_SET, comp));
        }
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Object conn = handle.getClass().getField("playerConnection").get(handle);
        conn.getClass().getMethod("sendPacket", cPacket).invoke(conn, pk);
    }

    public void update(Player p) {
        try {
            String[] cur = build(p);
            String[] old = sent.get(p.getUniqueId());
            List<Integer> all = new ArrayList<Integer>();
            if (old == null) {
                for (int i = 0; i < SLOTS; i++) all.add(i);
                send(p, ADD, all, cur);
            } else {
                for (int i = 0; i < SLOTS; i++) if (!cur[i].equals(old[i])) all.add(i);
                send(p, UPD, all, cur);
            }
            sent.put(p.getUniqueId(), cur);
        } catch (Throwable e) {
            failed = true;
            pl.getLogger().warning("Error en tab HCF, se desactiva y se usa la tab normal: " + e);
        }
    }

    /** Quita los slots falsos si la tab HCF se desactivo (reload / fallo). */
    public void cleanup(Player p) {
        if (!ready || sent.remove(p.getUniqueId()) == null) return;
        try {
            List<Integer> all = new ArrayList<Integer>();
            for (int i = 0; i < SLOTS; i++) all.add(i);
            send(p, REM, all, null);
        } catch (Throwable ignored) {}
    }

    public void forget(Player p) { sent.remove(p.getUniqueId()); }

    private List<String> players() {
        long now = System.currentTimeMillis();
        if (now - cacheTime < 500) return playersCache;
        FileConfiguration t = pl.cfg("tab");
        final List<String> order = new ArrayList<String>();
        for (String s : t.getStringList("sort-groups")) order.add(s.toLowerCase());
        List<Player> online = new ArrayList<Player>(Bukkit.getOnlinePlayers());
        Collections.sort(online, new Comparator<Player>() {
            public int compare(Player a, Player b) {
                int ia = order.indexOf(Hooks.group(a).toLowerCase()), ib = order.indexOf(Hooks.group(b).toLowerCase());
                if (ia < 0) ia = order.size();
                if (ib < 0) ib = order.size();
                return ia != ib ? ia - ib : a.getName().compareToIgnoreCase(b.getName());
            }
        });
        List<String> res = new ArrayList<String>();
        for (Player o : online)
            res.add(Hooks.apply(o, t.getString("prefix-format", "%prefix%")) + o.getName() + Hooks.apply(o, t.getString("suffix-format", "")));
        playersCache = res;
        cacheTime = now;
        return res;
    }

    private String[] build(Player p) {
        FileConfiguration t = pl.cfg("tab");
        String[] out = new String[SLOTS];
        Arrays.fill(out, "");
        for (int col = 0; col < 4; col++) {
            List<String> raw = t.getStringList("hcf-tab.column-" + (col + 1));
            List<String> lines = new ArrayList<String>();
            for (int i = 0; i < raw.size(); i++) {
                String line = raw.get(i);
                if (line.trim().equals("%players%")) {
                    int room = ROWS - lines.size() - (raw.size() - i - 1);
                    List<String> pls = players();
                    for (int k = 0; k < room && k < pls.size(); k++) lines.add(pls.get(k));
                } else lines.add(Hooks.apply(p, line));
            }
            for (int r = 0; r < ROWS && r < lines.size(); r++) out[col * ROWS + r] = lines.get(r);
        }
        return out;
    }
}
