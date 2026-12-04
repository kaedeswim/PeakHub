package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType.SlotType;
import org.bukkit.event.player.*;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MainListener implements Listener {
    private final HubCore pl;
    private final Map<UUID, Long> cd = new HashMap<UUID, Long>();
    private final Map<UUID, Long> chatLast = new ConcurrentHashMap<UUID, Long>();
    private final Set<UUID> sprinting = new HashSet<UUID>();

    public MainListener(HubCore pl) { this.pl = pl; }

    private FileConfiguration c() { return pl.cfg("config"); }
    private boolean inWorld(World w) { List<String> l = c().getStringList("worlds"); return l.isEmpty() || l.contains(w.getName()); }
    private boolean bypass(Player p) { return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("hubcore.build"); }
    private boolean prot(String key, World w) { return c().getBoolean("protection." + key, true) && inWorld(w); }

    // ---------------- JOIN / QUIT ----------------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        final Player p = e.getPlayer();
        FileConfiguration c = c();
        String jm = "";
        if (c.getBoolean("join.join-message-enabled", true)) {
            String g = Hooks.group(p).toLowerCase();
            jm = Hooks.apply(p, c.getString("join.group-join-messages." + g, c.getString("join.join-message", "")));
        }
        e.setJoinMessage(jm.isEmpty() ? null : jm);
        Bukkit.getScheduler().runTask(pl, new Runnable() { public void run() { if (p.isOnline()) setup(p); } });
    }

    private void setup(Player p) {
        FileConfiguration c = c();
        if (inWorld(p.getWorld())) {
            if (c.getBoolean("join.heal", true)) { p.setHealth(p.getMaxHealth()); p.setFoodLevel(20); p.setFireTicks(0); }
            if (c.getBoolean("join.clear-inventory", true)) { p.getInventory().clear(); p.getInventory().setArmorContents(new ItemStack[4]); }
            try { p.setGameMode(GameMode.valueOf(c.getString("join.gamemode", "ADVENTURE").toUpperCase())); } catch (Exception ignored) {}
            ConfigurationSection items = pl.cfg("hotbar").getConfigurationSection("items");
            if (pl.cfg("hotbar").getBoolean("give-on-join", true) && items != null)
                for (String k : items.getKeys(false)) {
                    ConfigurationSection s = items.getConfigurationSection(k);
                    if (s != null) p.getInventory().setItem(s.getInt("slot", 0), Util.item(s, p));
                }
            if (c.getBoolean("join.teleport-to-spawn", true)) pl.spawns.teleport(p, null);
            if (c.getBoolean("double-jump.enabled", true)) p.setAllowFlight(true);
            for (String l : c.getStringList("join.welcome")) p.sendMessage(Hooks.apply(p, l));
            if (c.getBoolean("join.title.enabled", true))
                Titles.title(p, Hooks.apply(p, c.getString("join.title.title", "")), Hooks.apply(p, c.getString("join.title.subtitle", "")),
                        c.getInt("join.title.fade-in", 10), c.getInt("join.title.stay", 50), c.getInt("join.title.fade-out", 10));
            Util.sound(p, c.getString("join.sound", ""), 1f, 1f);
        }
        applySpeed(p);
        pl.cosmetics.onJoin(p);
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && pl.actions.isHiding(o)) Util.setHidden(pl, o, p, true);
        pl.board.update(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        String qm = c().getBoolean("join.quit-message-enabled", true) ? Hooks.apply(p, c().getString("join.quit-message", "")) : "";
        e.setQuitMessage(qm.isEmpty() ? null : qm);
        pl.cosmetics.onQuit(p);
        pl.actions.forget(p);
        pl.flyMode.remove(p.getUniqueId());
        pl.board.remove(p);
        cd.remove(p.getUniqueId());
        chatLast.remove(p.getUniqueId());
        sprinting.remove(p.getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        final Player p = e.getPlayer();
        if (c().getBoolean("spawn.teleport-on-respawn", true) && inWorld(p.getWorld())) {
            Location l = pl.spawns.pick(null);
            if (l != null) e.setRespawnLocation(l);
        }
        Bukkit.getScheduler().runTask(pl, new Runnable() { public void run() { applySpeed(p); } });
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) { applySpeed(e.getPlayer()); }

    // ---------------- VELOCIDAD ----------------
    private void applySpeed(Player p) {
        FileConfiguration c = c();
        if (inWorld(p.getWorld()) && c.getBoolean("speed.enabled", true)) {
            p.setWalkSpeed((float) Math.max(0.0, Math.min(1.0, c.getDouble("speed.walk-speed", 0.25))));
        } else {
            p.setWalkSpeed(0.2f);
            if (sprinting.remove(p.getUniqueId())) p.removePotionEffect(PotionEffectType.SPEED);
        }
    }

    @EventHandler
    public void onSprint(PlayerToggleSprintEvent e) {
        Player p = e.getPlayer();
        if (!inWorld(p.getWorld()) || !c().getBoolean("speed.enabled", true) || !c().getBoolean("speed.sprint-boost.enabled", true)) return;
        if (e.isSprinting()) {
            int amp = Math.max(0, c().getInt("speed.sprint-boost.level", 1));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, Integer.MAX_VALUE, amp, false, false), true);
            sprinting.add(p.getUniqueId());
        } else if (sprinting.remove(p.getUniqueId())) {
            p.removePotionEffect(PotionEffectType.SPEED);
        }
    }

    // ---------------- HOTBAR / INTERACCION ----------------
    private ConfigurationSection hotbarFor(Player p) {
        ItemStack it = p.getItemInHand();
        if (it == null || it.getType() == Material.AIR) return null;
        ConfigurationSection items = pl.cfg("hotbar").getConfigurationSection("items");
        if (items == null) return null;
        int slot = p.getInventory().getHeldItemSlot();
        for (String k : items.getKeys(false)) {
            ConfigurationSection s = items.getConfigurationSection(k);
            if (s != null && s.getInt("slot", 0) == slot && it.getType() == Util.material(s.getString("material"))) return s;
        }
        return null;
    }

    private void launch(Player p) {
        FileConfiguration c = c();
        Vector d = p.getLocation().getDirection();
        d.setY(0);
        if (d.lengthSquared() > 0) d.normalize();
        d.multiply(c.getDouble("launchpad.power", 2.0)).setY(c.getDouble("launchpad.height", 1.0));
        p.setFallDistance(0f);
        p.setVelocity(d);
        Util.sound(p, c.getString("launchpad.sound", "ENTITY_FIREWORK_ROCKET_LAUNCH|ENTITY_FIREWORK_LAUNCH|FIREWORK_LAUNCH"), 1f, 1f);
        Util.particle(p.getLocation(), c.getString("launchpad.particle", "CLOUD"), 12, 0.3, 0.02);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!inWorld(p.getWorld())) return;
        if (e.getAction() == Action.PHYSICAL) {
            Block b = e.getClickedBlock();
            if (b == null) return;
            if (c().getBoolean("launchpad.enabled", true) && b.getType() == Util.material(c().getString("launchpad.block", "LIGHT_WEIGHTED_PRESSURE_PLATE|GOLD_PLATE"))) {
                launch(p);
                return;
            }
            if (b.getType().name().matches("SOIL|FARMLAND") && prot("no-trample", p.getWorld())) e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ConfigurationSection hs = hotbarFor(p);
        if (hs != null) {
            e.setCancelled(true);
            long now = System.currentTimeMillis();
            Long last = cd.get(p.getUniqueId());
            if (last != null && now - last < 300) return; // evita doble evento (mano principal/secundaria)
            cd.put(p.getUniqueId(), now);
            pl.actions.run(p, hs.getStringList("actions"));
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && prot("block-interact", p.getWorld()) && !bypass(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (e.getView().getTopInventory().getHolder() instanceof HubGui) {
            e.setCancelled(true);
            HubGui g = (HubGui) e.getView().getTopInventory().getHolder();
            if (e.getRawSlot() >= 0 && e.getRawSlot() < g.inv.getSize()) {
                List<String> a = g.actions.get(e.getRawSlot());
                if (a != null) pl.actions.run(p, a);
            }
            return;
        }
        if (prot("inventory-lock", p.getWorld()) && !bypass(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof HubGui) e.setCancelled(true);
    }

    @EventHandler
    public void onCreativeInv(InventoryCreativeEvent e) {
        // evita tirar items desde el inventario creativo
        if (e.getSlotType() == SlotType.OUTSIDE && inWorld(e.getWhoClicked().getWorld()) && c().getBoolean("protection.item-drop", true)) e.setCancelled(true);
    }

    // ---------------- NPCs ----------------
    @EventHandler
    public void onNpcClick(PlayerInteractEntityEvent e) {
        NpcManager.Npc n = pl.npcs.byEntity(e.getRightClicked());
        if (n == null) return;
        e.setCancelled(true);
        pl.npcs.click(e.getPlayer(), n);
    }

    @EventHandler
    public void onNpcHit(EntityDamageByEntityEvent e) {
        NpcManager.Npc n = pl.npcs.byEntity(e.getEntity());
        if (n == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player) pl.npcs.click((Player) e.getDamager(), n);
    }

    // ---------------- PROTECCION ----------------
    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (pl.npcs.byEntity(e.getEntity()) != null) { e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof Player)) return;
        Player p = (Player) e.getEntity();
        if (!inWorld(p.getWorld())) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID && c().getBoolean("spawn.void-teleport", true)) {
            e.setCancelled(true);
            pl.spawns.teleport(p, null);
            return;
        }
        if (prot("damage", p.getWorld())) e.setCancelled(true);
    }

    @EventHandler public void onBreak(BlockBreakEvent e) { if (prot("block-break", e.getPlayer().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (prot("block-place", e.getPlayer().getWorld()) && !bypass(e.getPlayer())) e.setCancelled(true); }
    @EventHandler public void onHunger(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player && prot("hunger", e.getEntity().getWorld())) e.setCancelled(true); }
    @EventHandler public void onWeather(WeatherChangeEvent e) { if (e.toWeatherState() && prot("weather", e.getWorld())) e.setCancelled(true); }

    // Items: NADIE puede tirar ni recoger (ni en creativo)
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (prot("item-drop", e.getPlayer().getWorld())) e.setCancelled(true); }
    @EventHandler public void onPickup(PlayerPickupItemEvent e) { if (prot("item-pickup", e.getPlayer().getWorld())) e.setCancelled(true); }
    @EventHandler public void onItemSpawn(ItemSpawnEvent e) { if (prot("item-spawn", e.getLocation().getWorld())) e.setCancelled(true); }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getSpawnReason() != SpawnReason.CUSTOM && prot("mob-spawn", e.getLocation().getWorld())) e.setCancelled(true);
    }

    // ---------------- MOVIMIENTO: VOID + DOBLE SALTO ----------------
    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!inWorld(p.getWorld()) || e.getTo() == null) return;
        if (c().getBoolean("spawn.void-teleport", true) && e.getTo().getY() < c().getInt("spawn.void-y", 0)) {
            pl.spawns.teleport(p, null);
            return;
        }
        if (c().getBoolean("double-jump.enabled", true) && !p.getAllowFlight()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) && p.isOnGround()) p.setAllowFlight(true);
    }

    @EventHandler
    public void onFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!inWorld(p.getWorld()) || !c().getBoolean("double-jump.enabled", true)) return;
        if (pl.flyMode.contains(p.getUniqueId())) return; // /fly activo: vuelo normal
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return;
        if (!e.isFlying()) return;
        e.setCancelled(true);
        p.setAllowFlight(false);
        p.setFlying(false);
        Vector v = p.getLocation().getDirection().multiply(c().getDouble("double-jump.power", 1.1)).setY(c().getDouble("double-jump.height", 0.9));
        p.setVelocity(v);
        Util.sound(p, c().getString("double-jump.sound", "ENTITY_BAT_TAKEOFF|BAT_TAKEOFF"), 1f, 1f);
        Util.particle(p.getLocation(), c().getString("double-jump.particle", "CLOUD"), 10, 0.3, 0.02);
    }

    // ---------------- CHAT: prefijos de Vault + cooldown ----------------
    @EventHandler(priority = EventPriority.HIGH)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        int cdSec = c().getInt("chat.cooldown-seconds", 2);
        if (cdSec > 0 && !p.hasPermission("hubcore.bypass.chat")) {
            long now = System.currentTimeMillis();
            Long last = chatLast.get(p.getUniqueId());
            if (last != null && now - last < cdSec * 1000L) {
                e.setCancelled(true);
                pl.send(p, "chat-cooldown", "%seconds%", String.valueOf(Math.max(1, (cdSec * 1000L - (now - last) + 999) / 1000)));
                return;
            }
            chatLast.put(p.getUniqueId(), now);
        }
        if (!c().getBoolean("chat.enabled", true)) return;
        String f = Hooks.apply(p, c().getString("chat.format", "%prefix%%player%&7: &f%message%").replace("%message%", "\u0001"));
        e.setFormat(f.replace("%", "%%").replace("\u0001", "%2$s"));
    }
}
