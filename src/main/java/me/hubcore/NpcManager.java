package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** NPCs (mobs sin IA + hologramas) que ejecutan acciones: llevar a modalidades, comandos, etc. */
public class NpcManager {
    public static class Npc {
        public String id, name = "&e&lNPC";
        public EntityType type = EntityType.VILLAGER;
        public Location loc;
        public List<String> holos = new ArrayList<String>();
        public List<String> actions = new ArrayList<String>();
        public Entity entity;
        public List<Entity> stands = new ArrayList<Entity>();
        public List<String> stored = new ArrayList<String>();
    }

    private final HubCore pl;
    private final File file;
    private final Map<String, Npc> npcs = new LinkedHashMap<String, Npc>();
    private final Map<UUID, Npc> byUuid = new HashMap<UUID, Npc>();
    private final Map<UUID, Long> cd = new HashMap<UUID, Long>();

    public NpcManager(HubCore pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "npcs.yml");
        Bukkit.getScheduler().runTaskTimer(pl, new Runnable() { public void run() { refreshHolos(); } }, 100L, 100L);
    }

    public Map<String, Npc> all() { return npcs; }
    public Npc get(String id) { return npcs.get(id.toLowerCase()); }
    public Npc byEntity(Entity e) { return byUuid.get(e.getUniqueId()); }

    public void load() {
        despawnAll();
        npcs.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String id : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(id);
            World w = Bukkit.getWorld(s.getString("world", ""));
            if (w == null) continue;
            Npc n = new Npc();
            n.id = id.toLowerCase();
            n.loc = new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
            try { n.type = EntityType.valueOf(s.getString("type", "VILLAGER").toUpperCase()); } catch (Exception ignored) {}
            n.name = s.getString("name", n.name);
            n.holos = new ArrayList<String>(s.getStringList("holograms"));
            n.actions = new ArrayList<String>(s.getStringList("actions"));
            n.stored = new ArrayList<String>(s.getStringList("uuids"));
            npcs.put(n.id, n);
        }
        for (Npc n : npcs.values()) spawn(n);
        save();
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Npc n : npcs.values()) {
            String k = n.id;
            y.set(k + ".world", n.loc.getWorld().getName());
            y.set(k + ".x", n.loc.getX()); y.set(k + ".y", n.loc.getY()); y.set(k + ".z", n.loc.getZ());
            y.set(k + ".yaw", n.loc.getYaw()); y.set(k + ".pitch", n.loc.getPitch());
            y.set(k + ".type", n.type.name());
            y.set(k + ".name", n.name);
            y.set(k + ".holograms", n.holos);
            y.set(k + ".actions", n.actions);
            y.set(k + ".uuids", n.stored);
        }
        try { y.save(file); } catch (IOException e) { pl.getLogger().warning("No se pudo guardar npcs.yml"); }
    }

    public Npc create(String id, Location l, EntityType type) {
        Npc n = new Npc();
        n.id = id.toLowerCase();
        n.loc = l.clone();
        n.type = type;
        n.holos.add("&7Click para jugar");
        n.actions.add("[MESSAGE] &eNPC sin accion. Usa /npc action " + n.id + " [SERVER] nombre");
        npcs.put(n.id, n);
        spawn(n);
        save();
        return n;
    }

    public void remove(Npc n) { despawn(n); npcs.remove(n.id); save(); }

    public void respawn(Npc n) { spawn(n); save(); }

    public void spawn(Npc n) {
        despawn(n);
        Location l = n.loc.clone();
        if (l.getWorld() == null) return;
        l.getChunk().load();
        Entity e;
        try { e = l.getWorld().spawnEntity(l, n.type); }
        catch (Throwable t) { pl.getLogger().warning("No se pudo spawnear NPC " + n.id + ": " + t.getMessage()); return; }
        e.setCustomName(Util.color(n.name));
        e.setCustomNameVisible(true);
        if (e instanceof LivingEntity) {
            LivingEntity le = (LivingEntity) e;
            if (Util.hasMethod(LivingEntity.class, "setAI", boolean.class)) Util.call(LivingEntity.class, le, "setAI", boolean.class, false);
            else {
                PotionEffectType slow = PotionEffectType.getByName("SLOW");
                if (slow == null) slow = PotionEffectType.getByName("SLOWNESS");
                if (slow != null) le.addPotionEffect(new PotionEffect(slow, Integer.MAX_VALUE, 255, false, false));
            }
            le.setRemoveWhenFarAway(false);
            le.setCanPickupItems(false);
            Util.call(Entity.class, e, "setInvulnerable", boolean.class, true);
            Util.call(Entity.class, e, "setSilent", boolean.class, true);
            Util.call(LivingEntity.class, e, "setCollidable", boolean.class, false);
        }
        n.entity = e;
        byUuid.put(e.getUniqueId(), n);
        n.stored.add(e.getUniqueId().toString());
        double start = pl.cfg("config").getDouble("npc.hologram-start-height", 2.35);
        int count = n.holos.size();
        for (int i = 0; i < count; i++) {
            Location hl = l.clone().add(0, start + (count - 1 - i) * 0.27, 0);
            ArmorStand as = (ArmorStand) l.getWorld().spawnEntity(hl, EntityType.ARMOR_STAND);
            as.setVisible(false);
            as.setGravity(false);
            as.setMarker(true);
            as.setCustomNameVisible(true);
            as.setCustomName(Hooks.apply(null, n.holos.get(i)));
            n.stands.add(as);
            n.stored.add(as.getUniqueId().toString());
        }
    }

    public void despawn(Npc n) {
        if (n.loc != null && n.loc.getWorld() != null && !n.stored.isEmpty()) {
            n.loc.getChunk().load();
            for (Entity en : n.loc.getChunk().getEntities())
                if (n.stored.contains(en.getUniqueId().toString())) en.remove();
        }
        if (n.entity != null) { byUuid.remove(n.entity.getUniqueId()); n.entity.remove(); n.entity = null; }
        for (Entity s : n.stands) s.remove();
        n.stands.clear();
        n.stored.clear();
    }

    public void despawnAll() { for (Npc n : npcs.values()) despawn(n); byUuid.clear(); save(); }

    private void refreshHolos() {
        for (Npc n : npcs.values())
            for (int i = 0; i < n.stands.size() && i < n.holos.size(); i++)
                if (n.stands.get(i).isValid()) n.stands.get(i).setCustomName(Hooks.apply(null, n.holos.get(i)));
    }

    public void click(Player p, Npc n) {
        long now = System.currentTimeMillis();
        Long last = cd.get(p.getUniqueId());
        if (last != null && now - last < pl.cfg("config").getLong("npc.click-cooldown-ms", 1000)) return;
        cd.put(p.getUniqueId(), now);
        pl.actions.run(p, n.actions);
    }
}
