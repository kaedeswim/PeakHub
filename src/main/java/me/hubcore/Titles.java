package me.hubcore;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** Titles y ActionBar multiversion (1.8 por NMS/reflexion, 1.11+ por API). Nunca lanza excepciones. */
public final class Titles {
    private static String nms() { return "net.minecraft.server." + Bukkit.getServer().getClass().getPackage().getName().split("\\.")[3] + "."; }
    private static String json(String s) { return "{\"text\":\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}"; }
    private static Object en(Class<?> c, String n) {
        for (Object o : c.getEnumConstants()) if (((Enum<?>) o).name().equals(n)) return o;
        return null;
    }
    private static void sendPacket(Player p, Object pk) throws Exception {
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Object conn = handle.getClass().getField("playerConnection").get(handle);
        conn.getClass().getMethod("sendPacket", Class.forName(nms() + "Packet")).invoke(conn, pk);
    }

    public static void title(Player p, String title, String sub, int in, int stay, int out) {
        Method m = null;
        try { m = Player.class.getMethod("sendTitle", String.class, String.class, int.class, int.class, int.class); } catch (Throwable ignored) {}
        if (m != null) { try { m.invoke(p, title, sub, in, stay, out); return; } catch (Throwable ignored) {} }
        try {
            String n = nms();
            Class<?> comp = Class.forName(n + "IChatBaseComponent");
            Method ser = Class.forName(n + "IChatBaseComponent$ChatSerializer").getMethod("a", String.class);
            Class<?> act = Class.forName(n + "PacketPlayOutTitle$EnumTitleAction");
            Constructor<?> k = Class.forName(n + "PacketPlayOutTitle").getConstructor(act, comp, int.class, int.class, int.class);
            sendPacket(p, k.newInstance(en(act, "TITLE"), ser.invoke(null, json(title)), in, stay, out));
            sendPacket(p, k.newInstance(en(act, "SUBTITLE"), ser.invoke(null, json(sub)), in, stay, out));
        } catch (Throwable ignored) {}
    }

    public static void actionBar(Player p, String text) {
        try { // 1.9+ (Spigot/Paper)
            Class<?> typ = Class.forName("net.md_5.bungee.api.ChatMessageType");
            Object ab = typ.getField("ACTION_BAR").get(null);
            Class<?> tc = Class.forName("net.md_5.bungee.api.chat.TextComponent");
            Class<?> bc = Class.forName("net.md_5.bungee.api.chat.BaseComponent");
            Object comps = tc.getMethod("fromLegacyText", String.class).invoke(null, text);
            Object spigot = Player.class.getMethod("spigot").invoke(p);
            Class<?> sp = Class.forName("org.bukkit.entity.Player$Spigot");
            Method m = sp.getMethod("sendMessage", typ, Array.newInstance(bc, 0).getClass());
            m.invoke(spigot, ab, comps);
            return;
        } catch (Throwable ignored) {}
        try { // 1.8
            String n = nms();
            Class<?> comp = Class.forName(n + "IChatBaseComponent");
            Object c = Class.forName(n + "IChatBaseComponent$ChatSerializer").getMethod("a", String.class).invoke(null, json(text));
            sendPacket(p, Class.forName(n + "PacketPlayOutChat").getConstructor(comp, byte.class).newInstance(c, (byte) 2));
        } catch (Throwable ignored) {}
    }
}
