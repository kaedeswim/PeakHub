package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class HubCore extends JavaPlugin implements PluginMessageListener {
    private static HubCore inst;
    private static final String[] FILES = {"config", "scoreboard", "tab", "selector", "hotbar", "cosmetics", "modes"};
    private final Map<String, FileConfiguration> cfgs = new HashMap<String, FileConfiguration>();
    public final Map<String, Integer> counts = new ConcurrentHashMap<String, Integer>();
    public final Set<UUID> flyMode = new HashSet<UUID>();

    public SpawnManager spawns;
    public NpcManager npcs;
    public CosmeticManager cosmetics;
    public ScoreboardManager board;
    public HcfTab hcf;
    public GuiManager gui;
    public ActionManager actions;
    public ModeManager modes;
    public WebPanel web;
    private org.bukkit.scheduler.BukkitTask announcer;

    public static HubCore get() { return inst; }

    @Override
    public void onEnable() {
        inst = this;
        loadAll();
        Hooks.init(this);
        spawns = new SpawnManager(this);
        actions = new ActionManager(this);
        gui = new GuiManager(this);
        cosmetics = new CosmeticManager(this);
        npcs = new NpcManager(this);
        modes = new ModeManager(this);
        hcf = new HcfTab(this);
        web = new WebPanel(this);
        board = new ScoreboardManager(this);

        getServer().getPluginManager().registerEvents(new MainListener(this), this);
        CommandHandler ch = new CommandHandler(this);
        for (String c : new String[]{"hubcore", "spawn", "setspawn", "delspawn", "spawns", "npc", "cosmetics", "selector",
                "gm", "gmc", "gms", "gma", "gmsp", "fly", "heal", "feed"}) {
            getCommand(c).setExecutor(ch);
            getCommand(c).setTabCompleter(ch);
        }
        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getMessenger().registerIncomingPluginChannel(this, "BungeeCord", this);

        cosmetics.load();
        npcs.load();
        modes.load();
        board.start();
        startAnnouncer();
        web.sync();
        Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            public void run() {
                Iterator<? extends Player> it = Bukkit.getOnlinePlayers().iterator();
                if (!it.hasNext()) return;
                Player any = it.next();
                for (String s : cfg("selector").getStringList("count-servers")) {
                    try {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        DataOutputStream o = new DataOutputStream(b);
                        o.writeUTF("PlayerCount");
                        o.writeUTF(s);
                        any.sendPluginMessage(HubCore.this, "BungeeCord", b.toByteArray());
                    } catch (IOException ignored) {}
                }
            }
        }, 40L, 100L);
        banner(true);
    }

    @Override
    public void onDisable() {
        if (npcs != null) npcs.despawnAll();
        if (cosmetics != null) cosmetics.save();
        if (web != null) web.stop();
        banner(false);
    }

    // ---------- Banner de consola ----------
    private void out(String s) { Bukkit.getConsoleSender().sendMessage(Util.color(s)); }

    private static String pad(String s, int n) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < n) sb.append(' ');
        return sb.toString();
    }

    private void banner(boolean on) {
        String[] art = {"        /\\", "       /  \\", "      / /\\ \\", "     /_/  \\_\\"};
        if (!on) {
            out("");
            out("   &b" + pad(art[0], 12) + "&f&lPeak Hub &8- &7apagado");
            out("   &b" + pad(art[1], 12) + "&8\"&7At the peak, there is no competition.&8\"");
            out("");
            return;
        }
        String[] txt = {
                "&f&lP E A K   H U B",
                "&7Create by: &bKaede",
                "&8\"&7At the peak, there is no competition.&8\"",
                ""};
        String line = "   &8----------------------------------------------";
        out("");
        for (int i = 0; i < art.length; i++) out("   &b" + pad(art[i], 17) + txt[i]);
        out("");
        out(line);
        out("   &b» &7Version       &f" + Bukkit.getBukkitVersion());
        out("   &b» &7Permisos      &f" + (Hooks.hasVault() ? "Vault enlazado" : "Vault no encontrado"));
        out("   &b» &7Tab           &f" + (hcf.active() ? "HCF 80 slots" : "Normal"));
        out("   &b» &7Spawns        &f" + spawns.names().size() + "   &7NPCs  &f" + npcs.all().size());
        out("   &b» &7Cosmeticos    &f" + cosmetics.all().size() + "   &7Modos &f" + modes.count());
        out("   &b» &7Panel web     &f" + (web.running() ? "puerto " + web.port() : "desactivado"));
        out(line);
        out("");
    }

    public void loadAll() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        for (String n : FILES) {
            File f = new File(getDataFolder(), n + ".yml");
            if (!f.exists()) saveResource(n + ".yml", false);
            try {
                cfgs.put(n, YamlConfiguration.loadConfiguration(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)));
            } catch (IOException e) { getLogger().severe("Error cargando " + n + ".yml: " + e.getMessage()); }
        }
    }

    public void reload() {
        loadAll();
        Hooks.init(this);
        spawns.load();
        cosmetics.load();
        npcs.load();
        modes.load();
        board.start();
        startAnnouncer();
        web.sync();
    }

    public void startAnnouncer() {
        if (announcer != null) { announcer.cancel(); announcer = null; }
        FileConfiguration c = cfg("config");
        if (!c.getBoolean("announcer.enabled", true)) return;
        long per = Math.max(10L, c.getLong("announcer.interval-seconds", 120L)) * 20L;
        announcer = Bukkit.getScheduler().runTaskTimer(this, new Runnable() {
            int i = 0;
            public void run() {
                List<String> m = cfg("config").getStringList("announcer.messages");
                if (m.isEmpty()) return;
                String msg = m.get(i++ % m.size());
                for (Player p : Bukkit.getOnlinePlayers())
                    for (String line : msg.split("\n")) p.sendMessage(Hooks.apply(p, line));
            }
        }, per, per);
    }

    public FileConfiguration cfg(String n) { return cfgs.get(n); }

    public String msg(String key, String... kv) {
        FileConfiguration c = cfg("config");
        String s = c.getString("messages." + key, "&cMensaje faltante: " + key);
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return Util.color(c.getString("messages.prefix", "") + s);
    }
    public void send(CommandSender to, String key, String... kv) { to.sendMessage(msg(key, kv)); }

    @Override
    public void onPluginMessageReceived(String ch, Player p, byte[] msg) {
        if (!"BungeeCord".equals(ch)) return;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(msg));
            if ("PlayerCount".equals(in.readUTF())) {
                String srv = in.readUTF();
                counts.put(srv.toLowerCase(), in.readInt());
            }
        } catch (IOException ignored) {}
    }
}
