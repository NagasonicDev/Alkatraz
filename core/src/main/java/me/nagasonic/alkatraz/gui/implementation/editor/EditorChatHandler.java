package me.nagasonic.alkatraz.gui.implementation.editor;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.lang.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public class EditorChatHandler implements Listener {

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    private static final Set<UUID> awaitingInput = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, BiConsumer<Player, String>> callbacks = new ConcurrentHashMap<>();
    private static EditorChatHandler instance;

    public static void prompt(Player player, String message, ItemDetailMenu menu) {
        prompt(player, message, menu, () -> {
            ItemDetailMenu detail = new ItemDetailMenu(player, menu.definition, menu.defKey, menu.sourceRecipe());
            detail.markNeedsSave();
            detail.open();
        });
    }

    public static void prompt(Player player, String message, ItemDetailMenu menu, Runnable onComplete) {
        if (instance == null) {
            instance = new EditorChatHandler();
            Bukkit.getPluginManager().registerEvents(instance, Alkatraz.getInstance());
        }
        EditorSession session = EditorSession.get(player.getUniqueId());
        if (session != null) {
            callbacks.put(player.getUniqueId(), (p, msg) -> {
                awaitingInput.remove(p.getUniqueId());
                if (!menu.mayEdit()) {
                    p.sendMessage(lang().get("commands.no_permission"));
                } else if (msg.equalsIgnoreCase("cancel")) {
                    p.sendMessage(lang().get("editor.chat_cancelled"));
                } else {
                    String action = session.pendingChatAction();
                    if (action != null) {
                        applyEdit(p, session, action, msg);
                    }
                }
                session.clearPendingChatAction();
                menu.markNeedsSave();
                Bukkit.getScheduler().runTask(Alkatraz.getInstance(), onComplete);
            });
            awaitingInput.add(player.getUniqueId());
        }
        player.sendMessage(lang().get("editor.chat_prefix", "message", message));
        player.sendMessage(lang().get("editor.chat_prompt"));
    }

    public static void clear(UUID uuid) {
        awaitingInput.remove(uuid);
        callbacks.remove(uuid);
    }

    public static void clearAll() {
        awaitingInput.clear();
        callbacks.clear();
    }

    /** Unregisters the chat listener and clears pending state; call on disable/reload. */
    public static void shutdown() {
        if (instance != null) {
            org.bukkit.event.HandlerList.unregisterAll(instance);
            instance = null;
        }
        clearAll();
    }


    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingInput.contains(player.getUniqueId())) return;
        event.setCancelled(true);
        BiConsumer<Player, String> callback = callbacks.remove(player.getUniqueId());
        if (callback == null) {
            awaitingInput.remove(player.getUniqueId());
            return;
        }
        String message = event.getMessage();
        Bukkit.getScheduler().runTask(Alkatraz.getInstance(), () -> callback.accept(player, message));
    }

    private static void applyEdit(Player player, EditorSession session, String action, String value) {
        value = value.trim();
        if (action.equals("edit_display_name")) {
            session.config().set("display_name", value);
            player.sendMessage(lang().get("editor.chat.set_display_name", "value", value));
            return;
        }
        if (action.equals("edit_material")) {
            org.bukkit.Material mat = me.nagasonic.alkatraz.util.MaterialCompat.resolve(value);
            if (mat == null) {
                player.sendMessage(lang().get("editor.chat.invalid_material", "value", value));
                return;
            }
            session.config().set("material", mat.name());
            player.sendMessage(lang().get("editor.chat.set_material", "value", mat.name()));
            return;
        }
        if (action.equals("edit_dye_color")) {
            if (value.equalsIgnoreCase("none")) {
                session.config().set("dye_color", null);
                player.sendMessage(lang().get("editor.chat.removed_dye_color"));
            } else {
                session.config().set("dye_color", value.toUpperCase());
                player.sendMessage(lang().get("editor.chat.set_dye_color", "value", value.toUpperCase()));
            }
            return;
        }
        if (action.equals("edit_cmd")) {
            try {
                int cmd = Integer.parseInt(value);
                if (cmd <= 0) {
                    session.config().set("custom_model_data", null);
                    player.sendMessage(lang().get("editor.chat.removed_custom_model_data"));
                } else {
                    session.config().set("custom_model_data", cmd);
                    player.sendMessage(lang().get("editor.chat.set_custom_model_data", "value", cmd));
                }
            } catch (NumberFormatException e) {
                player.sendMessage(lang().get("editor.chat.invalid_number", "value", value));
            }
            return;
        }
        if (action.equals("edit_max_engravings")) {
            try {
                int eng = Integer.parseInt(value);
                session.config().set("max_engravings", Math.max(0, eng));
                player.sendMessage(lang().get("editor.chat.set_max_engravings", "value", Math.max(0, eng)));
            } catch (NumberFormatException e) {
                player.sendMessage(lang().get("editor.chat.invalid_number", "value", value));
            }
            return;
        }
        if (action.equals("edit_spell_id")) {
            if (value.equalsIgnoreCase("none")) {
                session.config().set("spell_id", null);
                player.sendMessage(lang().get("editor.chat.removed_spell_id"));
            } else {
                session.config().set("spell_id", value.toLowerCase());
                player.sendMessage(lang().get("editor.chat.set_spell_id", "value", value.toLowerCase()));
            }
            return;
        }
        if (action.equals("add_lore_line")) {
            List<String> lore = new ArrayList<>(session.config().getStringList("lore"));
            lore.add(value);
            session.config().set("lore", lore);
            player.sendMessage(lang().get("editor.chat.added_lore_line", "value", value));
            return;
        }
        if (action.startsWith("edit_lore_line_")) {
            int index = Integer.parseInt(action.substring("edit_lore_line_".length()));
            List<String> lore = new ArrayList<>(session.config().getStringList("lore"));
            if (index >= 0 && index < lore.size()) {
                lore.set(index, value);
                session.config().set("lore", lore);
                player.sendMessage(lang().get("editor.chat.updated_lore_line", "index", index + 1, "value", value));
            }
            return;
        }
        if (action.startsWith("add_attr:")) {
            String section = action.substring("add_attr:".length());
            String[] parts = value.split(":", 2);
            if (parts.length == 2) {
                String attrKey = parts[0].trim();
                String attrVal = parts[1].trim();
                try {
                    double val = Double.parseDouble(attrVal);
                    session.config().set(section + "." + attrKey, val);
                    player.sendMessage(lang().get("editor.chat.added_attribute", "key", attrKey, "value", val));
                } catch (NumberFormatException e) {
                    player.sendMessage(lang().get("editor.chat.invalid_number", "value", attrVal));
                }
            } else {
                player.sendMessage(lang().get("editor.chat.invalid_attr_format"));
            }
            return;
        }
        if (action.startsWith("edit_attr:")) {
            String rest = action.substring("edit_attr:".length());
            int colonIdx = rest.lastIndexOf(':');
            if (colonIdx > 0) {
                String section = rest.substring(0, colonIdx);
                String attrKey = rest.substring(colonIdx + 1);
                try {
                    double val = Double.parseDouble(value);
                    session.config().set(section + "." + attrKey, val);
                    player.sendMessage(lang().get("editor.chat.set_attribute", "key", attrKey, "value", val));
                } catch (NumberFormatException e) {
                    player.sendMessage(lang().get("editor.chat.invalid_number", "value", value));
                }
            }
            return;
        }
        if (action.startsWith("recipe_ingredient:")) {
            char c = action.charAt("recipe_ingredient:".length());
            org.bukkit.Material mat = me.nagasonic.alkatraz.util.MaterialCompat.resolve(value);
            if (mat == null) {
                player.sendMessage(lang().get("editor.chat.invalid_material", "value", value));
                return;
            }
            session.config().set("recipe.ingredients." + c, mat.name());
            player.sendMessage(lang().get("editor.chat.set_ingredient", "char", c, "value", mat.name()));
            return;
        }
        if (action.equals("add_requirement")) {
            String[] parts = value.split(":", 2);
            if (parts.length >= 2) {
                String type = parts[0].trim();
                String[] fields = parts[1].split(",");
                Map<String, Object> req = new LinkedHashMap<>();
                req.put("type", type);
                for (String field : fields) {
                    String[] kv = field.split("=", 2);
                    if (kv.length == 2) {
                        String k = kv[0].trim();
                        String v = kv[1].trim();
                        try {
                            req.put(k, Integer.parseInt(v));
                        } catch (NumberFormatException e1) {
                            try {
                                req.put(k, Double.parseDouble(v));
                            } catch (NumberFormatException e2) {
                                req.put(k, v);
                            }
                        }
                    }
                }
                List<Map<String, Object>> reqs = new ArrayList<>();
                List<?> raw = session.config().getList("requirements");
                if (raw != null) {
                    for (Object obj : raw) {
                        if (obj instanceof Map) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> m = (Map<String, Object>) obj;
                            reqs.add(m);
                        }
                    }
                }
                reqs.add(req);
                session.config().set("requirements", reqs);
                player.sendMessage(lang().get("editor.chat.added_requirement", "type", type));
            } else {
                player.sendMessage(lang().get("editor.chat.invalid_requirement_format"));
            }
            return;
        }
        if (action.startsWith("edit_req:")) {
            int idx = Integer.parseInt(action.substring("edit_req:".length()));
            String[] parts = value.split(":", 2);
            if (parts.length >= 2) {
                String type = parts[0].trim();
                String[] fields = parts[1].split(",");
                Map<String, Object> req = new LinkedHashMap<>();
                req.put("type", type);
                for (String field : fields) {
                    String[] kv = field.split("=", 2);
                    if (kv.length == 2) {
                        String k = kv[0].trim();
                        String v = kv[1].trim();
                        try {
                            req.put(k, Integer.parseInt(v));
                        } catch (NumberFormatException e1) {
                            try {
                                req.put(k, Double.parseDouble(v));
                            } catch (NumberFormatException e2) {
                                req.put(k, v);
                            }
                        }
                    }
                }
                List<Map<String, Object>> reqs = new ArrayList<>();
                List<?> raw = session.config().getList("requirements");
                if (raw != null) {
                    for (Object obj : raw) {
                        if (obj instanceof Map) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> m = (Map<String, Object>) obj;
                            reqs.add(m);
                        }
                    }
                }
                if (idx >= 0 && idx < reqs.size()) {
                    reqs.set(idx, req);
                    session.config().set("requirements", reqs);
                    player.sendMessage(lang().get("editor.chat.updated_requirement", "index", idx + 1, "type", type));
                }
            } else {
                player.sendMessage(lang().get("editor.chat.invalid_requirement_format"));
            }
            return;
        }

        player.sendMessage(lang().get("editor.chat.unknown_action", "action", action));
    }
}
