package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class SpawnManager {
    private final HubCore pl;
    private final File file;
    private final Map<String, Location> spawns = new LinkedHashMap<String, Location>();
    private final Random rnd = new Random();

    public SpawnManager(HubCore pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "spawns.yml");
        load();
    }

    public void load() {
        spawns.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            World w = Bukkit.getWorld(y.getString(k + ".world", ""));
            if (w == null) continue;
            spawns.put(k.toLowerCase(), new Location(w, y.getDouble(k + ".x"), y.getDouble(k + ".y"), y.getDouble(k + ".z"),
                    (float) y.getDouble(k + ".yaw"), (float) y.getDouble(k + ".pitch")));
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Location> e : spawns.entrySet()) {
            Location l = e.getValue();
            String k = e.getKey();
            y.set(k + ".world", l.getWorld().getName());
            y.set(k + ".x", l.getX()); y.set(k + ".y", l.getY()); y.set(k + ".z", l.getZ());
            y.set(k + ".yaw", l.getYaw()); y.set(k + ".pitch", l.getPitch());
        }
        try { y.save(file); } catch (IOException e) { pl.getLogger().warning("No se pudo guardar spawns.yml"); }
    }

    public void set(String name, Location l) { spawns.put(name.toLowerCase(), l.clone()); save(); }
    public boolean remove(String name) { boolean r = spawns.remove(name.toLowerCase()) != null; if (r) save(); return r; }
    public Set<String> names() { return spawns.keySet(); }

    public Location pick(String name) {
        if (spawns.isEmpty()) return null;
        if (name != null) { Location l = spawns.get(name.toLowerCase()); return l == null ? null : l.clone(); }
        List<Location> list = new ArrayList<Location>(spawns.values());
        String mode = pl.cfg("config").getString("spawn.mode", "RANDOM");
        return (mode.equalsIgnoreCase("FIRST") ? list.get(0) : list.get(rnd.nextInt(list.size()))).clone();
    }

    public boolean teleport(Player p, String name) {
        Location l = pick(name);
        if (l == null) { pl.send(p, name == null ? "no-spawns" : "spawn-not-found", "%name%", String.valueOf(name)); return false; }
        p.teleport(l);
        return true;
    }
}
