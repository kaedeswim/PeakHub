package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class GuiManager {
    private final HubCore pl;
    public GuiManager(HubCore pl) { this.pl = pl; }

    public void openSelector(Player p) {
        ConfigurationSection c = pl.cfg("selector");
        int rows = Math.max(1, Math.min(6, c.getInt("rows", 3)));
        HubGui h = new HubGui();
        Inventory inv = Bukkit.createInventory(h, rows * 9, Util.cut(Hooks.apply(p, c.getString("title", "&8Selector")), 32));
        h.inv = inv;
        ConfigurationSection f = c.getConfigurationSection("filler");
        if (f != null && f.getBoolean("enabled", true)) {
            ItemStack fill = Util.item(f, p);
            for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, fill);
        }
        ConfigurationSection items = c.getConfigurationSection("items");
        if (items != null) for (String k : items.getKeys(false)) {
            ConfigurationSection s = items.getConfigurationSection(k);
            if (s == null) continue;
            int slot = s.getInt("slot", 0);
            if (slot < 0 || slot >= inv.getSize()) continue;
            inv.setItem(slot, Util.item(s, p));
            h.actions.put(slot, s.getStringList("actions"));
        }
        p.openInventory(inv);
        Util.sound(p, c.getString("open-sound", "UI_BUTTON_CLICK|CLICK"), 1f, 1f);
    }

    public void openCosmetics(Player p) {
        ConfigurationSection g = pl.cfg("cosmetics").getConfigurationSection("gui");
        int rows = Math.max(1, Math.min(6, g.getInt("rows", 5)));
        HubGui h = new HubGui();
        Inventory inv = Bukkit.createInventory(h, rows * 9, Util.cut(Hooks.apply(p, g.getString("title", "&8Cosmeticos")), 32));
        h.inv = inv;
        ConfigurationSection ra = g.getConfigurationSection("remove-all");
        if (ra != null) {
            int slot = ra.getInt("slot", rows * 9 - 5);
            if (slot >= 0 && slot < inv.getSize()) {
                inv.setItem(slot, Util.item(ra, p));
                h.actions.put(slot, Collections.singletonList("[COSMETIC] none"));
            }
        }
        int auto = 10;
        for (CosmeticManager.Cosmetic c : pl.cosmetics.all()) {
            ItemStack it = Util.item(c.sec, p);
            ItemMeta m = it.getItemMeta();
            List<String> lore = m.getLore() != null ? new ArrayList<String>(m.getLore()) : new ArrayList<String>();
            lore.add(" ");
            String st = pl.cosmetics.isActive(p, c) ? "status-equipped" : pl.cosmetics.has(p, c) ? "status-unlocked" : "status-locked";
            lore.add(Hooks.apply(p, g.getString(st, st)));
            m.setLore(lore);
            it.setItemMeta(m);
            int slot = c.sec.getInt("slot", -1);
            if (slot < 0) {
                while (auto < inv.getSize() && (inv.getItem(auto) != null || auto % 9 == 0 || auto % 9 == 8)) auto++;
                slot = auto;
            }
            if (slot >= inv.getSize()) continue;
            inv.setItem(slot, it);
            h.actions.put(slot, Collections.singletonList("[COSMETIC] " + c.id));
        }
        p.openInventory(inv);
    }
}
