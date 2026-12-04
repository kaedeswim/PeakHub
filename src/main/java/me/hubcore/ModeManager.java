package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.*;

/** Comandos para ir a modalidades sin NPC (ej: /hcf, /kitmap). Se definen en modes.yml. */
public class ModeManager {
    static class ModeCommand extends Command {
        private final HubCore pl;
        boolean enabled = true;
        List<String> actions = new ArrayList<String>();

        ModeCommand(HubCore pl, String name) { super(name); this.pl = pl; }

        @Override
        public boolean execute(CommandSender s, String label, String[] args) {
            if (!enabled) { s.sendMessage("Unknown command. Type \"/help\" for help."); return true; }
            if (!(s instanceof Player)) { s.sendMessage("Solo jugadores."); return true; }
            String perm = getPermission();
            if (perm != null && !perm.isEmpty() && !s.hasPermission(perm)) { pl.send(s, "no-permission"); return true; }
            pl.actions.run((Player) s, actions);
            return true;
        }
    }

    private final HubCore pl;
    private final Map<String, ModeCommand> cmds = new HashMap<String, ModeCommand>();

    public ModeManager(HubCore pl) { this.pl = pl; }

    public int count() { int n = 0; for (ModeCommand m : cmds.values()) if (m.enabled) n++; return n; }

    private CommandMap map() {
        try {
            Object srv = Bukkit.getServer();
            try { return (CommandMap) srv.getClass().getMethod("getCommandMap").invoke(srv); } catch (NoSuchMethodException ignored) {}
            Field f = srv.getClass().getDeclaredField("commandMap");
            f.setAccessible(true);
            return (CommandMap) f.get(srv);
        } catch (Throwable t) { return null; }
    }

    public void load() {
        for (ModeCommand m : cmds.values()) m.enabled = false;
        ConfigurationSection sec = pl.cfg("modes").getConfigurationSection("modes");
        if (sec == null) return;
        CommandMap map = map();
        if (map == null) { pl.getLogger().warning("No se pudo acceder al CommandMap: comandos de modalidades desactivados."); return; }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            String name = s.getString("command", key).toLowerCase();
            ModeCommand mc = cmds.get(name);
            boolean fresh = mc == null;
            if (fresh) mc = new ModeCommand(pl, name);
            mc.enabled = true;
            mc.actions = new ArrayList<String>(s.getStringList("actions"));
            if (mc.actions.isEmpty() && s.contains("server")) mc.actions.add("[SERVER] " + s.getString("server"));
            mc.setPermission(s.getString("permission", ""));
            mc.setDescription("Ir a " + key);
            if (fresh) {
                mc.setAliases(s.getStringList("aliases"));
                if (!map.register("peakhub", mc)) pl.getLogger().warning("El comando /" + name + " ya lo usa otro plugin; usa /peakhub:" + name);
                cmds.put(name, mc);
            }
        }
    }
}
