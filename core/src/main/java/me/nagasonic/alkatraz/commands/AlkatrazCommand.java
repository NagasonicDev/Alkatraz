package me.nagasonic.alkatraz.commands;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.events.SpellDiscoveredEvent;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.mobs.MagicEntities;
import me.nagasonic.alkatraz.api.mobs.MagicEntityType;
import me.nagasonic.alkatraz.api.mobs.MagicBrainService;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.config.Configs;
import me.nagasonic.alkatraz.config.ParticleConfig;
import me.nagasonic.alkatraz.api.dom.Permission;
import me.nagasonic.alkatraz.gui.GUIItemRegistry;
import me.nagasonic.alkatraz.gui.implementation.EquipmentMenu;
import me.nagasonic.alkatraz.gui.implementation.StatsMenu;
import me.nagasonic.alkatraz.gui.implementation.editor.EditorChatHandler;
import me.nagasonic.alkatraz.gui.implementation.editor.EditorSession;
import me.nagasonic.alkatraz.gui.implementation.editor.ItemEditorMenu;
import me.nagasonic.alkatraz.gui.implementation.engraving.EngravingSession;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeChatHandler;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeCreateMenu;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeEditorSession;
import me.nagasonic.alkatraz.api.magic.definition.ItemDefinition;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.modifier.EngravingDefinition;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.MagicItemBootstrap;
import me.nagasonic.alkatraz.items.magic.adapter.PeriodicTriggerListener;
import me.nagasonic.alkatraz.loot.implementation.SpellbookLoot;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import de.tr7zw.changeme.nbtapi.NBT;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.progression.ProgressionService;
import me.nagasonic.alkatraz.progression.BoosterManager;
import me.nagasonic.alkatraz.progression.ProgressionMultiplierService;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.SpellRegistry;
import me.nagasonic.alkatraz.spells.util.TeleportSafety;
import me.nagasonic.alkatraz.spells.effect.ActiveEffect;
import me.nagasonic.alkatraz.spells.effect.EffectKind;
import me.nagasonic.alkatraz.spells.effect.EffectRegistry;
import me.nagasonic.alkatraz.spells.modifier.ModifierInstance;
import me.nagasonic.alkatraz.spells.modifier.ModifierManager;
import me.nagasonic.alkatraz.texturepack.TexturePackManager;
import me.nagasonic.alkatraz.util.StatUtils;
import me.nagasonic.alkatraz.util.Utils;
import me.nagasonic.alkatraz.util.WandUtils;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static me.nagasonic.alkatraz.util.ColorFormat.format;

public class AlkatrazCommand implements CommandExecutor, TabCompleter {

    private static LangManager lang() { return Alkatraz.getLangManager(); }
    private static final List<String> CAST_MODES = List.of("code", "hotbar");

    private static volatile List<String> spellIdCache;
    private static volatile List<String> magicMobIdCache;
    private static volatile List<String> giveItemIdCache;
    private static volatile List<String> cachedPlayerNames;
    private static volatile long cachedPlayerNamesStamp;
    private static volatile java.util.UUID cachedProfilePagePlayer;
    private static volatile int cachedProfilePageCount;
    private static volatile long cachedProfilePageStamp;

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String s, @NotNull String[] args) {
        if (args.length == 0) {
            handleHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help" -> handleHelp(sender);
            case "discoverspell" -> handleDiscover(sender, args, true);
            case "undiscoverspell" -> handleDiscover(sender, args, false);
            case "give" -> handleGive(sender, args);
            case "arcaneknowledge", "ak", "experience" -> handleArcaneKnowledge(sender, args);
            case "circle" -> handleCircle(sender, args);
            case "mastery" -> handleMastery(sender, args);
            case "stats" -> handleStats(sender, args);
            case "reload" -> handleReload(sender, args);
            case "castmode", "mode" -> handleCastMode(sender, args);
            case "teleportconsent", "tpconsent" -> handleTeleportConsent(sender, args);
            case "summon" -> handleSummon(sender, args);
            case "equipment", "eq" -> handleEquipment(sender, args);
            case "convert" -> handleConvert(sender, args);
            case "profile" -> handleProfile(sender, args);
            case "editor" -> handleEditor(sender, args);
            case "modifier" -> handleModifier(sender, args);
            case "effect", "effects" -> handleEffect(sender, args); // Debug-only hook; requires the dedicated debug permission.
            case "booster" -> handleBooster(sender, args);
            case "config" -> handleConfig(sender, args);
            case "diagnostics", "diagnose", "diag" -> handleDiagnostics(sender, args);
            case "gencode" -> {
                if (!Permission.hasPermission(sender, Permission.COMMAND_DEBUG)) {
                    sender.sendMessage(lang().get("commands.no_permission"));
                    return true;
                }
                sender.sendMessage(Utils.genCode());
            }
            default -> handleHelp(sender);
        }

        return true;
    }

    private record HelpEntry(String command, Permission permission, String descriptionKey) {}

    private static final List<HelpEntry> HELP_ENTRIES = List.of(
            new HelpEntry("stats", null, "commands.help.stats"),
            new HelpEntry("profile", null, "commands.help.profile"),
            new HelpEntry("castmode", null, "commands.help.castmode"),
            new HelpEntry("teleportconsent", null, "commands.help.teleportconsent"),
            new HelpEntry("equipment", Permission.COMMAND_EQUIPMENT, "commands.help.equipment"),
            new HelpEntry("discoverspell", Permission.COMMAND_DISCOVER, "commands.help.discoverspell"),
            new HelpEntry("undiscoverspell", Permission.COMMAND_UNDISCOVER, "commands.help.undiscoverspell"),
            new HelpEntry("give", Permission.COMMAND_GIVE, "commands.help.give"),
            new HelpEntry("arcaneknowledge", Permission.COMMAND_EXPERIENCE, "commands.help.arcaneknowledge"),
            new HelpEntry("circle", Permission.COMMAND_CIRCLE, "commands.help.circle"),
            new HelpEntry("mastery", Permission.COMMAND_MASTERY, "commands.help.mastery"),
            new HelpEntry("summon", Permission.COMMAND_SUMMON, "commands.help.summon"),
            new HelpEntry("convert", Permission.COMMAND_CONVERT, "commands.help.convert"),
            new HelpEntry("editor", Permission.COMMAND_EDITOR, "commands.help.editor"),
            new HelpEntry("modifier", Permission.COMMAND_MODIFIER, "commands.help.modifier"),
            new HelpEntry("booster", Permission.COMMAND_BOOSTER, "commands.help.booster"),
            new HelpEntry("config", Permission.COMMAND_CONFIG, "commands.help.config"),
            new HelpEntry("diagnostics", Permission.COMMAND_DIAGNOSE, "commands.help.diagnostics"),
            new HelpEntry("reload", Permission.COMMAND_RELOAD, "commands.help.reload"),
            new HelpEntry("gencode", Permission.COMMAND_DEBUG, "commands.help.gencode")
    );

    private void handleHelp(CommandSender sender) {
        sender.sendMessage(lang().get("commands.help.header"));
        for (HelpEntry entry : HELP_ENTRIES) {
            if (entry.permission() == null || Permission.hasPermission(sender, entry.permission())) {
                sender.sendMessage(lang().get("commands.help.line",
                        "command", entry.command(),
                        "description", lang().get(entry.descriptionKey())));
            }
        }
    }

    private void handleDiscover(CommandSender sender, String[] args, boolean discover) {
        Permission perm = discover ? Permission.COMMAND_DISCOVER : Permission.COMMAND_UNDISCOVER;
        if (!Permission.hasPermission(sender, perm)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2 || args.length > 3) {
            sender.sendMessage(lang().get("commands.discover_usage", "command", args[0]));
            return;
        }
        Spell spell = SpellRegistry.getSpellFromName(args[1]);
        if (spell == null) {
            sender.sendMessage(lang().get("commands.spell_not_found", "name", args[1]));
            return;
        }
        Player p = resolvePlayer(sender, args, 2);
        if (p == null) return;

        MagicProfile profile = ProfileManager.getOrLoadProfile(p.getUniqueId(), MagicProfile.class);
        boolean already = profile.hasDiscoveredSpell(spell);
        profile.setDiscoveredSpell(spell, discover);
        ProfileManager.saveProfile(profile);
        if (discover) {
            Bukkit.getPluginManager().callEvent(new SpellDiscoveredEvent(p, spell));
        }
        String key = discover
                ? (already ? "commands.discover_already" : "commands.discover_success")
                : (already ? "commands.undiscover_success" : "commands.undiscover_already");
        sender.sendMessage(lang().get(key, "spell", spell.getDisplayName(), "player", p.getName()));
    }

    private void handleGive(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_GIVE)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2 || args.length > 4) {
            sender.sendMessage(lang().get("commands.give_usage"));
            return;
        }

        NamespacedKey parsedKey = MagicKeys.parse(args[1].toLowerCase()).orElse(null);
        if (parsedKey == null) {
            sender.sendMessage(lang().get("commands.item_not_found", "name", args[1]));
            return;
        }

        int count = 1;
        int playerIndex = 2;
        if (args.length >= 3) {
            try {
                count = Integer.parseInt(args[2]);
                playerIndex = 3;
            } catch (NumberFormatException e) {
                playerIndex = 2;
                if (args.length >= 4) {
                    try {
                        count = Integer.parseInt(args[3]);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        if (count < 1 || count > 4096) {
            sender.sendMessage(lang().get("commands.give_usage"));
            return;
        }

        Player p = resolvePlayer(sender, args, playerIndex);
        if (p == null) return;

        // Try magic item definition first
        ItemDefinition itemDef = MagicItemRegistries.ITEM_DEFINITIONS.get(parsedKey).orElse(null);
        if (itemDef != null) {
            MagicItemInstance instance = MagicItemInstance.createDefault(itemDef.getKey());
            ItemStack stack = MagicItemStack.create(itemDef, instance);
            int effectiveCount = MagicItemStack.isNonStackable(stack) ? Math.min(count, 64) : count;
            if (effectiveCount < count) {
                sender.sendMessage(lang().get("commands.give_nonstackable_clamped", "count", String.valueOf(effectiveCount)));
            }
            giveCount(p, stack, effectiveCount);
            sender.sendMessage(lang().get("commands.gave_item", "item", itemDef.getKey().getKey(), "player", p.getName(), "count", String.valueOf(effectiveCount)));
            if (p != sender) p.sendMessage(lang().get("commands.give_received", "item", itemDef.getKey().getKey(), "count", String.valueOf(effectiveCount)));
            return;
        }

        // Try engraving definition
        EngravingDefinition engravingDef = MagicItemRegistries.ENGRAVING_DEFINITIONS.get(parsedKey).orElse(null);
        if (engravingDef != null) {
            ItemStack stack = MagicItemStack.createEngravingItem(engravingDef);
            giveCount(p, stack, count);
            sender.sendMessage(lang().get("commands.gave_item", "item", engravingDef.getKey().getKey(), "player", p.getName(), "count", String.valueOf(count)));
            if (p != sender) p.sendMessage(lang().get("commands.give_received", "item", engravingDef.getKey().getKey(), "count", String.valueOf(count)));
            return;
        }

        sender.sendMessage(lang().get("commands.item_not_found_or_engraving", "name", args[1]));
    }

    private void giveCount(Player p, ItemStack stack, int count) {
        int max = stack.getMaxStackSize();
        int remaining = count;
        while (remaining > 0) {
            ItemStack part = stack.clone();
            boolean nonStackable = MagicItemStack.isNonStackable(part);
            if (nonStackable) {
                MagicItemStack.refreshUniqueUuid(part);
            }
            part.setAmount(nonStackable ? 1 : Math.min(remaining, max));
            p.getInventory().addItem(part).values()
                    .forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
            remaining -= part.getAmount();
        }
    }

    /** Legacy wands only: a modern magic item must never be re-converted (that wipes its instance data). */
    static boolean isLegacyConversionCandidate(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        return isLegacyConversionCandidate(WandUtils.isLegacyWand(stack), MagicItemStack.isMagicItem(stack), false);
    }

    static boolean isLegacyConversionCandidate(boolean legacyWandTag, boolean magicItem, boolean air) {
        return !air && legacyWandTag && !magicItem;
    }

    private void handleConvert(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_CONVERT)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        Player target = resolvePlayer(sender, args, 1);
        if (target == null) return;

        PlayerInventory inv = target.getInventory();
        int converted = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.getType().isAir()) continue;
            if (!isLegacyConversionCandidate(stack)) continue;

            double magicPower = NBT.get(stack, nbt -> nbt.hasTag("magic_power") ? nbt.getDouble("magic_power") : 0.0);
            int circleLimit = NBT.get(stack, nbt -> nbt.hasTag("circle_limit") ? nbt.getInteger("circle_limit") : 0);
            double castTime = NBT.get(stack, nbt -> nbt.hasTag("casting_time") ? nbt.getDouble("casting_time") : 0.0);

            NamespacedKey defKey;
            if (circleLimit >= 5 && magicPower >= 10) {
                defKey = MagicKeys.alkatraz("reinforced_wand");
            } else {
                defKey = MagicKeys.alkatraz("wooden_wand");
            }
            MagicItemInstance instance = MagicItemInstance.createDefault(defKey);
            double legacyMana = NBT.get(stack, nbt -> nbt.hasTag("mana") ? nbt.getDouble("mana") : 0.0);
            instance.putCustomData("mana", Double.isFinite(legacyMana) ? Math.max(0, legacyMana) : 0.0);

            MagicItemStack.writeInstance(stack, instance);

            NBT.modify(stack, nbt -> {
                nbt.removeKey("wand");
                nbt.removeKey("cast_code");
                nbt.removeKey("circle_limit");
                nbt.removeKey("magic_power");
                nbt.removeKey("casting_time");
                nbt.removeKey("fire_damage");
                nbt.removeKey("air_damage");
                nbt.removeKey("earth_damage");
                nbt.removeKey("water_damage");
                nbt.removeKey("light_damage");
                nbt.removeKey("dark_damage");
            });

            inv.setItem(i, stack);
            converted++;
        }
        sender.sendMessage(lang().get("commands.converted_wands_for", "count", String.valueOf(converted), "player", target.getName()));
    }

    private void handleArcaneKnowledge(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_EXPERIENCE)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 3 || args.length > 4) {
            sender.sendMessage(lang().get("commands.ak_usage"));
            return;
        }
        Player p = resolvePlayer(sender, args, 3);
        if (p == null) return;

        MagicProfile data = ProfileManager.getOrLoadProfile(p.getUniqueId(), MagicProfile.class);
        double amount;
        try {
            amount = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(lang().get("commands.ak_usage"));
            return;
        }
        if (!Double.isFinite(amount)) {
            sender.sendMessage(lang().get("commands.ak_usage"));
            return;
        }

        switch (args[1].toLowerCase()) {
            case "set" -> {
                if (amount < 0) {
                    sender.sendMessage(lang().get("commands.ak_negative"));
                    return;
                }
                data.setArcaneKnowledge(amount);
                ProgressionService.advanceWhileEligible(p);
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.ak_set", "player", p.getName(), "amount", String.valueOf(amount)));
            }
            case "add" -> {
                if (data.getArcaneKnowledge() + amount < 0) {
                    sender.sendMessage(lang().get("commands.ak_negative"));
                    return;
                }
                double before = data.getArcaneKnowledge();
                StatUtils.addArcaneKnowledge(p, amount);
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.ak_add", "player", p.getName(), "amount", String.valueOf(data.getArcaneKnowledge() - before)));
            }
            default -> sender.sendMessage(lang().get("commands.ak_invalid_op"));
        }
    }

    private void handleCircle(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_CIRCLE)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 3 || args.length > 4) {
            sender.sendMessage(lang().get("commands.circle_usage"));
            return;
        }
        Player p = resolvePlayer(sender, args, 3);
        if (p == null) return;

        MagicProfile data = ProfileManager.getOrLoadProfile(p.getUniqueId(), MagicProfile.class);
        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(lang().get("commands.circle_usage"));
            return;
        }

        switch (args[1].toLowerCase()) {
            case "set" -> {
                if (amount < 0 || amount > 9) {
                    sender.sendMessage(lang().get("commands.circle_cannot_set"));
                    return;
                }
                StatUtils.addCircle(p, amount - data.getCircleLevel());
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.circle_set", "player", p.getName(), "amount", String.valueOf(amount)));
            }
            case "add" -> {
                int result = data.getCircleLevel() + amount;
                if (result < 0 || result > 9) {
                    sender.sendMessage(lang().get("commands.circle_cannot_add"));
                    return;
                }
                StatUtils.addCircle(p, amount);
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.circle_add", "player", p.getName(), "amount", String.valueOf(amount), "new", String.valueOf(data.getCircleLevel())));
            }
            default -> sender.sendMessage(lang().get("commands.ak_invalid_op"));
        }
    }

    private void handleMastery(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_MASTERY)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 4 || args.length > 5) {
            sender.sendMessage(lang().get("commands.mastery_usage"));
            return;
        }
        Spell spell = SpellRegistry.getSpellFromName(args[1]);
        if (spell == null) {
            sender.sendMessage(lang().get("commands.spell_not_found", "name", args[1]));
            return;
        }
        Player p = resolvePlayer(sender, args, 4);
        if (p == null) return;

        MagicProfile data = ProfileManager.getOrLoadProfile(p.getUniqueId(), MagicProfile.class);
        double amount;
        try {
            amount = Double.parseDouble(args[3]);
        } catch (NumberFormatException e) {
            sender.sendMessage(lang().get("commands.mastery_usage"));
            return;
        }
        if (!Double.isFinite(amount)) {
            sender.sendMessage(lang().get("commands.mastery_usage"));
            return;
        }

        switch (args[2].toLowerCase()) {
            case "add" -> {
                if (data.getSpellMastery(spell) + amount < 0) {
                    sender.sendMessage(lang().get("commands.mastery_negative"));
                    return;
                }
                int before = data.getSpellMastery(spell);
                int clamped = (int) Math.min(amount + before, spell.getMaxMastery());
                data.setSpellMastery(spell, clamped);
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.mastery_added", "player", p.getName(), "amount", String.valueOf(clamped - before), "spell", spell.getDisplayName()));
            }
            case "set" -> {
                if (amount < 0) {
                    sender.sendMessage(lang().get("commands.mastery_negative"));
                    return;
                }
                int clamped = (int) Math.min(amount, spell.getMaxMastery());
                data.setSpellMastery(spell, clamped);
                ProfileManager.saveProfile(data);
                sender.sendMessage(lang().get("commands.mastery_set", "player", p.getName(), "spell", spell.getDisplayName(), "value", String.valueOf(data.getSpellMastery(spell))));
            }
            default -> sender.sendMessage(lang().get("commands.ak_invalid_op"));
        }
    }

    private void handleStats(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.player_only"));
            return;
        }
        if (args.length > 2) {
            p.sendMessage(lang().get("commands.stats_usage"));
            return;
        }
        if (args.length == 2) {
            if (!Permission.hasPermission(p, Permission.COMMAND_STATS_OTHER)) {
                p.sendMessage(lang().get("commands.stats_no_permission"));
                return;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                p.sendMessage(lang().get("commands.player_not_found", "name", args[1]));
                return;
            }
            new StatsMenu(p, target).open();
        } else {
            new StatsMenu(p, p).open();
        }
    }

    private void handleReload(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_RELOAD)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length > 1) {
            sender.sendMessage(lang().get("commands.reload_usage"));
            return;
        }
        // Mirror the disable handler: return staged editor items before menus are cleared
        // below, because submenu onClose handlers no-op while menus are being cleared and
        // their parent menu is not the active one at that point.
        for (Player online : Bukkit.getOnlinePlayers()) {
            RecipeEditorSession recipeSession = RecipeEditorSession.get(online.getUniqueId());
            if (recipeSession != null) recipeSession.returnDropItems(online);
            RecipeCreateMenu.returnStagedResult(online);
        }
        RecipeEditorSession.clearAll();
        RecipeCreateMenu.clearAllStagedResults();
        EditorSession.clearAll();
        EngravingSession.clearAll();
        EditorChatHandler.clearAll();
        RecipeChatHandler.clearAll();
        me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.beginReload();
        me.nagasonic.alkatraz.items.magic.adapter.PeriodicTriggerListener.stop();
        java.util.Map<java.util.UUID, List<MagicProfile.SpellModifier>> snapSpellMods = new java.util.HashMap<>();
        java.util.Map<MagicProfile.SpellModifier, String> snapSpellModTypes = new java.util.HashMap<>();
        try {
        // Restore every transformed block before configs and spells are replaced.
        me.nagasonic.alkatraz.spells.domains.DomainManager.getInstance().forceEndAll();
        // config.yml first: reloadLangManager reads the language setting from pluginConfig.
        // It also feeds the particle performance settings, which otherwise stayed at
        // boot-time values because the static reference went stale.
        Alkatraz.reloadPluginConfig();
        // Language next: SpellRegistry.reload() re-runs Spell.loadCommonConfig, which is
        // where spell names and descriptions are read. A lang edit must land before that.
        Alkatraz.reloadLangManager();
        ConfigManager.reloadAll();
        ConfigManager.reloadConfig(me.nagasonic.alkatraz.spells.domains.DomainManager.CONFIG);
        me.nagasonic.alkatraz.spells.domains.DomainManager.getInstance().reloadConfig();
        ConfigManager.reloadConfig("progression.yml");
        ConfigManager.reloadConfig("modifiers.yml");
        ConfigManager.reloadConfig("boosters.yml");
        me.nagasonic.alkatraz.config.BoosterConfig.reload();
        Configs.reload();
        ParticleConfig.reload();
        // texturepack.yml feeds the menu title glyphs, the GUI custom model data and the GUI
        // materials. TexturePackManager has to reload first because GUIItemRegistry caches
        // ItemStacks built from it, so rebuilding them any earlier would reuse the old codes.
        TexturePackManager.reload();
        GUIItemRegistry.reload();
        // Capture per-player spell modifiers before the reload clears them; they
        // are re-applied in the finally block, so a reload failure cannot lose them.
        for (org.bukkit.entity.Player _sp : org.bukkit.Bukkit.getOnlinePlayers()) {
            MagicProfile _smp = ProfileManager.getProfile(_sp, MagicProfile.class);
            if (_smp == null) continue;
            List<MagicProfile.SpellModifier> _smods = _smp.getAllSpellModifiers();
            if (_smods.isEmpty()) continue;
            snapSpellMods.put(_sp.getUniqueId(), new ArrayList<>(_smods));
            for (MagicProfile.SpellModifier _sm : _smods) {
                String _smt = _smp.getSpellModifierType(_sm);
                if (_smt != null) snapSpellModTypes.put(_sm, _smt);
            }
        }
        // Revoke stale effect/modifier handles before spell definitions are replaced.
        EffectRegistry.clearAll();
        ModifierManager.clear();
        me.nagasonic.alkatraz.spells.modifier.PooledModifierSpellSupport.clearAllExpiryTasks();
        // Clear stale SpellModifier objects before spell maps are replaced.
        for (org.bukkit.entity.Player _p : org.bukkit.Bukkit.getOnlinePlayers()) {
            me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile _mp =
                    me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.getProfile(_p, me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile.class);
            if (_mp != null) _mp.clearAllSpellModifiers();
        }
        SpellRegistry.reload();
        MagicEntities.clearSpellCache();
        me.nagasonic.alkatraz.items.magic.equipment.EquipmentService.invalidateAll();
        ProgressionService.reload();
        me.nagasonic.alkatraz.progression.research.ResearchService.reload();
        for (org.bukkit.entity.Player _rp : org.bukkit.Bukkit.getOnlinePlayers()) {
            me.nagasonic.alkatraz.progression.research.ResearchService.applyCompletedRewards(_rp);
        }
        me.nagasonic.alkatraz.progression.BoosterManager.onReload();
        MagicEntities.registerProfiles();
        me.nagasonic.alkatraz.mobs.MobModifier.clearProfiles();
        MagicBrainService brainService = MagicBrainService.getInstance();
        if (brainService != null) brainService.reloadBrains();
        MagicItemBootstrap.reload();
        // Restarted in finally below, not here: an exception above must not leave
        // periodic triggers permanently stopped. start() cancels the previous task.
        // Spellbook weights are baked into ItemStack NBT at build time, and registerAll()
        // only ran from onEnable, so loot.yml edits did nothing until a restart. Rebuilding
        // here fixes every roll generated from now on. Books already in an inventory or
        // already generated into a chunk keep the weights they were built with, so a
        // spellbook.circle_weights change STILL needs a full restart - see
        // SpellbookLoot.reloadLoot's javadoc.
        Alkatraz.reloadLootConfig();
        SpellbookLoot.reloadLoot();
        me.nagasonic.alkatraz.gui.implementation.research.ResearchGraphMenu.clearCaches();
        // Drop stale timed effects/modifiers already revoked above; remaining cleanup.
        me.nagasonic.alkatraz.items.magic.adapter.MagicDamageListener.clearAll();
        me.nagasonic.alkatraz.items.magic.barrier.BarrierManager.disposeAll();
        me.nagasonic.alkatraz.items.magic.barrier.BarrierManager.initialize();
        Alkatraz.clearFocusCaches();
        me.nagasonic.alkatraz.gui.Menu.clearActiveMenus();
        refreshStaticCompletions();
        sender.sendMessage(lang().get("commands.reload_success"));
        } catch (Exception e) {
            Alkatraz.logSevere("Reload failed: " + e);
            sender.sendMessage(lang().get("commands.reload_failed", "error",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        } finally {
            // Re-apply the spell modifiers captured above: the reload clears them, but
            // Spell.getModifiedStat reads them off the player profile. This runs even
            // when the reload failed halfway, so a YAML typo cannot wipe them.
            for (java.util.Map.Entry<java.util.UUID, List<MagicProfile.SpellModifier>> _e : snapSpellMods.entrySet()) {
                org.bukkit.entity.Player _rp2 = org.bukkit.Bukkit.getPlayer(_e.getKey());
                if (_rp2 == null) continue;
                MagicProfile _rmp = ProfileManager.getProfile(_rp2, MagicProfile.class);
                if (_rmp == null) continue;
                for (MagicProfile.SpellModifier _rm : _e.getValue()) {
                    _rmp.setSpellModifier(_rm);
                    String _rmt = snapSpellModTypes.get(_rm);
                    if (_rmt != null) _rmp.setSpellModifierType(_rm, _rmt);
                }
            }
            new PeriodicTriggerListener().start();
            me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.endReload();
        }
    }

    private void handleSummon(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_SUMMON)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2 || args.length > 4) {
            sender.sendMessage(lang().get("commands.summon_usage"));
            return;
        }
        MagicEntityType type = MagicEntityType.fromId(args[1]).orElse(null);
        if (type == null) {
            sender.sendMessage(lang().get("commands.summon_invalid_type", "type", args[1], "valid", String.join(", ", magicMobIds())));
            return;
        }

        int count = 1;
        int targetIndex = 2;
        if (args.length >= 3) {
            try {
                count = Integer.parseInt(args[2]);
                targetIndex = 3;
            } catch (NumberFormatException e) {
                targetIndex = 2;
            }
        }
        if (count < 1 || count > 100) {
            sender.sendMessage(lang().get("commands.summon_usage"));
            return;
        }

        SummonTarget target = resolveSummonTarget(sender, args, targetIndex);
        if (target == null) return;

        int spawned = 0;
        for (int i = 0; i < count; i++) {
            if (MagicEntities.spawn(type, target.location()).isPresent()) spawned++;
        }
        sender.sendMessage(lang().get("commands.summon_success", "count", String.valueOf(spawned), "mob", type.getId(), "target", target.description()));
        if (target.player() != null && target.player() != sender) {
            target.player().sendMessage(lang().get("commands.summon_received", "count", String.valueOf(spawned), "mob", type.getId()));
        }
    }

    private SummonTarget resolveSummonTarget(CommandSender sender, String[] args, int argIndex) {
        if (args.length > argIndex) {
            String raw = args[argIndex];
            Player player = Bukkit.getPlayerExact(raw);
            if (player != null) return new SummonTarget(player.getLocation(), player.getName(), player);
            String[] coords = raw.split(",");
            if (coords.length == 3) {
                try {
                    double x = Double.parseDouble(coords[0]);
                    double y = Double.parseDouble(coords[1]);
                    double z = Double.parseDouble(coords[2]);
                    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                        throw new NumberFormatException("non-finite");
                    }
                    if (Math.abs(x) > 30000000 || Math.abs(y) > 30000000 || Math.abs(z) > 30000000) {
                        sender.sendMessage(lang().get("commands.summon_usage"));
                        return null;
                    }
                    World world = sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().get(0);
                    return new SummonTarget(new Location(world, x, y, z), raw, null);
                } catch (NumberFormatException ignored) {
                }
            }
            sender.sendMessage(lang().get("commands.summon_invalid_location", "target", raw));
            return null;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.summon_require_target"));
            return null;
        }
        return new SummonTarget(p.getLocation(), p.getName(), p);
    }

    private record SummonTarget(Location location, String description, Player player) {}

    private void handleCastMode(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.player_only"));
            return;
        }
        if (args.length != 2 || !CAST_MODES.contains(args[1].toLowerCase())) {
            sender.sendMessage(lang().get("commands.castmode_usage"));
            return;
        }
        String mode = args[1].toLowerCase();
        MagicProfile castModeProfile = ProfileManager.getOrLoadProfile(p.getUniqueId(), MagicProfile.class);
        castModeProfile.setString("castMode", mode);
        ProfileManager.saveProfile(castModeProfile);
        sender.sendMessage(lang().get("commands.cast_mode_set", "mode", mode));
    }

    private void handleTeleportConsent(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.player_only"));
            return;
        }
        if (args.length > 1) {
            sender.sendMessage(lang().get("commands.teleportconsent_usage"));
            return;
        }
        boolean enabled = TeleportSafety.toggleTeleportConsent(p);
        sender.sendMessage(lang().get(enabled ? "spells.teleport_consent.enabled"
                : "spells.teleport_consent.disabled"));
    }

    private void handleProfile(CommandSender sender, String[] args) {
        if (args.length > 3) {
            sender.sendMessage(lang().get("commands.profile_usage"));
            return;
        }

        int page = 1;
        int playerArg = 1;
        if (args.length > 1 && isPageNumber(args[1])) {
            if (args.length > 2) {
                sender.sendMessage(lang().get("commands.profile_usage"));
                return;
            }
            if (!(sender instanceof Player)) {
                sender.sendMessage(lang().get("commands.console_require_player"));
                return;
            }
            page = Integer.parseInt(args[1]);
            playerArg = -1;
        } else if (args.length > 2) {
            if (!isPageNumber(args[2])) {
                sender.sendMessage(lang().get("commands.profile_usage"));
                return;
            }
            page = Integer.parseInt(args[2]);
        }

        Player target = playerArg < 0 ? (Player) sender : resolvePlayer(sender, args, playerArg);
        if (target == null) return;

        boolean isSelf = sender == target;
        if (!isSelf && !Permission.hasPermission(sender, Permission.COMMAND_PROFILE)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }

        MagicProfile profile = ProfileManager.getOrLoadProfile(target.getUniqueId(), MagicProfile.class);
        List<ProfilePages.Page> pages = new ProfilePages(key -> lang().get(key)).build(profile);
        int total = pages.size();
        int current = Math.max(1, Math.min(page, total));
        ProfilePages.Page shownPage = pages.get(current - 1);

        sender.sendMessage(format(lang().get("commands.profile.header", "player", target.getName())));
        sender.sendMessage(format(lang().get("commands.profile.section_line",
                "section", lang().get(shownPage.sectionKey()))));
        for (String line : shownPage.lines()) {
            sender.sendMessage(format(line));
        }
        sender.sendMessage("");
        String nextPage = String.valueOf(current == total ? 1 : current + 1);
        String baseCommand = "/alkatraz profile" + (isSelf ? "" : " " + target.getName());
        String footer = format(lang().get("commands.profile.footer",
                "page", String.valueOf(current),
                "pages", String.valueOf(total),
                "command", baseCommand,
                "next", nextPage));
        if (sender instanceof Player viewer) {
            TextComponent line = new TextComponent(TextComponent.fromLegacyText(footer));
            line.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, baseCommand + " " + nextPage));
            viewer.spigot().sendMessage(line);
        } else {
            sender.sendMessage(footer);
        }
    }

    private static boolean isPageNumber(String token) {
        // Minecraft names cannot be all digits, so a numeric token is always a page;
        // six digits keeps Integer.parseInt safe.
        return token != null && token.matches("\\d{1,6}");
    }

    private void handleEditor(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.player_only"));
            return;
        }
        if (!Permission.hasPermission(p, Permission.COMMAND_EDITOR)) {
            p.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        new ItemEditorMenu(p).open();
    }

    private void handleEquipment(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.player_only"));
            return;
        }
        if (!Permission.hasPermission(p, Permission.COMMAND_EQUIPMENT)) {
            p.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        new EquipmentMenu(p).open();
    }

    private void handleModifier(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_MODIFIER)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(lang().get("commands.modifier_usage"));
            return;
        }
        switch (args[1].toLowerCase()) {
            case "revoke" -> handleModifierRevoke(sender, args);
            case "list", "inspect", "show" -> handleModifierList(sender, args);
            default -> sender.sendMessage(lang().get("commands.modifier_usage"));
        }
    }

    private void handleModifierRevoke(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(lang().get("commands.modifier_usage"));
            return;
        }
        java.util.UUID instanceId;
        try {
            instanceId = java.util.UUID.fromString(args[2]);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(lang().get("commands.modifier_usage"));
            return;
        }
        Player target = resolvePlayer(sender, args, 3);
        if (target == null) return;
        boolean removed = ModifierManager.revoke(target.getUniqueId(), instanceId);
        sender.sendMessage(removed ? lang().get("commands.modifier_revoked")
                : lang().get("commands.modifier_not_found"));
    }

    private void handleModifierList(CommandSender sender, String[] args) {
        Player target = resolvePlayer(sender, args, 2);
        if (target == null) return;
        java.util.List<ModifierInstance> mods = ModifierManager.list(target.getUniqueId());
        if (mods.isEmpty()) {
            sender.sendMessage(lang().get("commands.modifier_list_empty"));
            return;
        }
        sender.sendMessage(lang().get("commands.modifier_list_header", "player", target.getName()));
        long now = System.currentTimeMillis();
        for (ModifierInstance mod : mods) {
            long remaining = mod.expiresAtMillis() == Long.MAX_VALUE
                    ? Long.MAX_VALUE
                    : Math.max(0L, mod.expiresAtMillis() - now);
            String duration = remaining == Long.MAX_VALUE ? lang().get("commands.duration_permanent") : (remaining / 1000L) + "s";
            sender.sendMessage(lang().get("commands.modifier_line",
                    "source", mod.source(),
                    "target", mod.statOrAttributeId(),
                    "operation", mod.operation(),
                    "amount", String.valueOf(mod.amount()),
                    "duration", duration,
                    "type", mod.type()));
        }
    }

    private void handleEffect(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_DEBUG)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        // Accept both "/alkatraz effects <player>" and "/alkatraz effect list <player>".
        int playerArgIndex = 1;
        if (args.length >= 2 && ("list".equals(args[1].toLowerCase())
                || "inspect".equals(args[1].toLowerCase())
                || "show".equals(args[1].toLowerCase()))) {
            playerArgIndex = 2;
        }
        Player target = resolvePlayer(sender, args, playerArgIndex);
        if (target == null) return;
        java.util.List<ActiveEffect> effects = EffectRegistry.effectsOn(target.getUniqueId());
        if (effects.isEmpty()) {
            sender.sendMessage(lang().get("commands.effect_list_empty"));
            return;
        }
        sender.sendMessage(lang().get("commands.effect_list_header", "player", target.getName()));
        long now = System.currentTimeMillis();
        for (ActiveEffect effect : effects) {
            long remaining = effect.expiresAtMillis() == Long.MAX_VALUE
                    ? Long.MAX_VALUE
                    : Math.max(0L, effect.expiresAtMillis() - now);
            String duration = remaining == Long.MAX_VALUE ? lang().get("commands.duration_permanent") : (remaining / 1000L) + "s";
            sender.sendMessage(lang().get("commands.effect_line",
                    "source", effect.sourceSpellId(),
                    "kind", effect.kind(),
                    "duration", duration,
                    "circle", effect.sourceCircle(),
                    "element", effect.element()));
        }
    }

    private void handleBooster(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_BOOSTER)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(lang().get("commands.booster_usage"));
            return;
        }
        String action = args[1].toLowerCase();
        switch (action) {
            case "start" -> {
                int idx = 2;
                String scope = "world";
                if (idx < args.length && isBoosterScope(args[idx])) {
                    scope = args[idx++].toLowerCase();
                }
                String target = idx < args.length ? args[idx++] : null;
                double multiplier = 2.0;
                if (idx < args.length) {
                    try {
                        multiplier = Double.parseDouble(args[idx++]);
                    } catch (NumberFormatException e) {
                        sender.sendMessage(lang().get("commands.booster_usage"));
                        return;
                    }
                }
                if (target == null) {
                    if (sender instanceof Player p && scope.equals("world")) {
                        target = p.getWorld().getName();
                    } else {
                        sender.sendMessage(lang().get("commands.booster_usage"));
                        return;
                    }
                }
                if (!Double.isFinite(multiplier) || multiplier <= 0 || multiplier > 100) {
                    sender.sendMessage(lang().get("commands.booster_usage"));
                    return;
                }
                boolean ok = BoosterManager.start(scope, target, multiplier);
                sender.sendMessage(lang().get(ok ? "commands.booster_started" : "commands.booster_failed",
                        "scope", scope, "target", target, "multiplier", String.valueOf(multiplier)));
            }
            case "stop" -> {
                int idx = 2;
                String scope = "world";
                if (idx < args.length && isBoosterScope(args[idx])) {
                    scope = args[idx++].toLowerCase();
                }
                String target = idx < args.length ? args[idx++] : null;
                if (target == null) {
                    if (sender instanceof Player p && scope.equals("world")) {
                        target = p.getWorld().getName();
                    } else {
                        sender.sendMessage(lang().get("commands.booster_usage"));
                        return;
                    }
                }
                boolean ok = BoosterManager.stop(scope, target);
                sender.sendMessage(lang().get(ok ? "commands.booster_stopped" : "commands.booster_not_found",
                        "scope", scope, "target", target));
            }
            case "list" -> {
                int idx = 2;
                String scopeFilter = null;
                if (idx < args.length && isBoosterScope(args[idx])) {
                    scopeFilter = args[idx++].toLowerCase();
                }
                List<BoosterManager.Booster> boosters = BoosterManager.list(scopeFilter);
                if (boosters.isEmpty()) {
                    sender.sendMessage(lang().get("commands.booster_list_empty"));
                    return;
                }
                for (BoosterManager.Booster b : boosters) {
                    sender.sendMessage(lang().get("commands.booster_line",
                            "scope", b.scope(), "target", b.target(), "multiplier", String.valueOf(b.multiplier())));
                }
            }
            default -> sender.sendMessage(lang().get("commands.booster_usage"));
        }
    }

    private void handleConfig(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_CONFIG)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(lang().get("commands.config_usage"));
            return;
        }
        switch (args[1].toLowerCase()) {
            case "show", "list" -> handleConfigShow(sender, args);
            case "validate" -> handleConfigValidate(sender, args);
            case "diagnose", "diagnostics" -> handleConfigDiagnose(sender, args);
            default -> sender.sendMessage(lang().get("commands.config_usage"));
        }
    }

    private void handleConfigShow(CommandSender sender, String[] args) {
        if (args.length == 2) {
            sender.sendMessage(lang().get("commands.config_files_header"));
            List<String> names = new java.util.ArrayList<>(ConfigManager.getConfigs().keySet());
            names.addAll(ConfigManager.getDefaultConfigs().keySet());
            names = names.stream().distinct().sorted().collect(Collectors.toList());
            for (String name : names) sender.sendMessage(format("&7" + name));
            sender.sendMessage(lang().get("commands.config_files_hint"));
            return;
        }
        String name = args[2];
        org.bukkit.configuration.file.YamlConfiguration yml;
        try {
            yml = ConfigManager.getConfig(name).get();
        } catch (Exception e) {
            sender.sendMessage(lang().get("commands.config_load_error", "file", name, "error", String.valueOf(e.getMessage())));
            return;
        }
        if (yml == null) {
            sender.sendMessage(lang().get("commands.config_not_found", "file", name));
            return;
        }
        sender.sendMessage(lang().get("commands.config_file_header", "file", name));
        sender.sendMessage(lang().get("commands.config_key_count", "count", String.valueOf(yml.getKeys(false).size())));
        for (String key : yml.getKeys(false)) {
            String type = yml.isConfigurationSection(key)
                    ? lang().get("commands.config_type_section")
                    : lang().get("commands.config_type_value");
            sender.sendMessage(lang().get("commands.config_key_line", "key", key, "type", type));
        }
    }

    private void handleConfigValidate(CommandSender sender, String[] args) {
        String target = args.length >= 3 ? args[2] : "all";
        List<String> names;
        if ("all".equalsIgnoreCase(target)) {
            java.util.Set<String> collected = new java.util.LinkedHashSet<>();
            collected.addAll(ConfigManager.getConfigs().keySet());
            collected.addAll(ConfigManager.getDefaultConfigs().keySet());
            names = new java.util.ArrayList<>(collected);
        } else {
            names = List.of(target);
        }
        int issueCount = 0;
        sender.sendMessage(lang().get("commands.config_validation_header"));
        for (String name : names) {
            try {
                org.bukkit.configuration.file.YamlConfiguration yml = ConfigManager.getConfig(name).reload().get();
                org.bukkit.configuration.file.YamlConfiguration def = ConfigManager.getDefault(name);
                int warnings = 0;
                if (yml.getKeys(false).isEmpty()) warnings++;
                if (def != null) {
                    for (String key : def.getKeys(false)) {
                        if (!yml.isSet(key)) {
                            warnings++;
                            sender.sendMessage(lang().get("commands.config_missing_key", "file", name, "key", key));
                        }
                    }
                }
                issueCount += warnings;
                sender.sendMessage(warnings == 0
                        ? lang().get("commands.config_file_ok", "file", name, "count", String.valueOf(yml.getKeys(false).size()))
                        : lang().get("commands.config_file_warnings", "file", name, "count", String.valueOf(warnings)));
            } catch (Exception e) {
                issueCount++;
                sender.sendMessage(lang().get("commands.config_file_error", "file", name, "error", String.valueOf(e.getMessage())));
            }
        }
        sender.sendMessage(issueCount == 0
                ? lang().get("commands.config_validation_ok")
                : lang().get("commands.config_validation_issues", "count", String.valueOf(issueCount)));
    }

    private void handleConfigDiagnose(CommandSender sender, String[] args) {
        handleDiagnostics(sender, args);
    }

    private void handleDiagnostics(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_DIAGNOSE)) {
            sender.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        sender.sendMessage(lang().get("commands.diagnostics_header"));
        for (String line : me.nagasonic.alkatraz.util.PluginDiagnostics.run()) {
            sender.sendMessage(format(line));
        }
    }

    private boolean isBoosterScope(String token) {
        if (token == null) return false;
        String t = token.toLowerCase();
        return t.equals("world") || t.equals("worlds") || t.equals("group") || t.equals("groups");
    }

    private Player resolvePlayer(CommandSender sender, String[] args, int argIndex) {
        if (args.length > argIndex) {
            Player p = Bukkit.getPlayerExact(args[argIndex]);
            if (p == null) {
                sender.sendMessage(lang().get("commands.player_not_found", "name", args[argIndex]));
            }
            return p;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(lang().get("commands.console_require_player"));
            return null;
        }
        return p;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            return buildSubcommandList(sender);
        }

        return switch (args[0].toLowerCase()) {
            case "discoverspell" -> tabDiscover(sender, args, Permission.COMMAND_DISCOVER);
            case "undiscoverspell" -> tabDiscover(sender, args, Permission.COMMAND_UNDISCOVER);
            case "give" -> tabGive(sender, args);
            case "arcaneknowledge", "ak", "experience" -> tabSetAdd(sender, args, Permission.COMMAND_EXPERIENCE, 4);
            case "circle" -> tabSetAdd(sender, args, Permission.COMMAND_CIRCLE, 4);
            case "mastery" -> tabMastery(sender, args);
            case "stats" -> tabStats(sender, args);
            case "castmode", "mode" -> tabCastMode(sender, args);
            case "teleportconsent", "tpconsent" -> List.of();
            case "summon" -> tabSummon(sender, args);
            case "equipment", "eq" -> List.of();
            case "profile" -> tabProfile(sender, args);
            case "convert" -> tabConvert(sender, args);
            case "editor" -> List.of();
            case "modifier" -> tabModifier(sender, args);
            case "effect", "effects" -> tabEffect(sender, args);
            case "booster" -> tabBooster(sender, args);
            case "config" -> tabConfig(sender, args);
            case "diagnostics", "diagnose", "diag" -> tabDiagnostics(sender, args);
            default -> List.of();
        };
    }

    private List<String> buildSubcommandList(CommandSender sender) {
        var list = new java.util.ArrayList<String>();
        if (Permission.hasPermission(sender, Permission.COMMAND_DISCOVER)) list.add("discoverspell");
        if (Permission.hasPermission(sender, Permission.COMMAND_UNDISCOVER)) list.add("undiscoverspell");
        if (Permission.hasPermission(sender, Permission.COMMAND_GIVE)) list.add("give");
        if (Permission.hasPermission(sender, Permission.COMMAND_EXPERIENCE)) list.add("arcaneknowledge");
        if (Permission.hasPermission(sender, Permission.COMMAND_CIRCLE)) list.add("circle");
        if (Permission.hasPermission(sender, Permission.COMMAND_MASTERY)) list.add("mastery");
        if (Permission.hasPermission(sender, Permission.COMMAND_RELOAD)) list.add("reload");
        if (Permission.hasPermission(sender, Permission.COMMAND_SUMMON)) list.add("summon");
        if (Permission.hasPermission(sender, Permission.COMMAND_CONVERT)) list.add("convert");
        if (Permission.hasPermission(sender, Permission.COMMAND_EDITOR)) list.add("editor");
        if (Permission.hasPermission(sender, Permission.COMMAND_MODIFIER)) list.add("modifier");
        if (Permission.hasPermission(sender, Permission.COMMAND_BOOSTER)) list.add("booster");
        if (Permission.hasPermission(sender, Permission.COMMAND_CONFIG)) list.add("config");
        if (Permission.hasPermission(sender, Permission.COMMAND_DIAGNOSE)) {
            list.add("diagnostics");
            list.add("diagnose");
            list.add("diag");
        }
        list.add("stats");
        list.add("profile");
        list.add("castmode");
        list.add("mode");
        list.add("teleportconsent");
        list.add("tpconsent");
        list.add("equipment");
        list.add("eq");
        if (Permission.hasPermission(sender, Permission.COMMAND_DEBUG)) {
            list.add("effect");
            list.add("gencode");
        }
        return list;
    }

    private List<String> tabDiscover(CommandSender sender, String[] args, Permission perm) {
        if (!Permission.hasPermission(sender, perm)) return List.of();
        return switch (args.length) {
            case 2 -> spellIds();
            case 3 -> playerNames();
            default -> List.of();
        };
    }

    private List<String> tabGive(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_GIVE)) return List.of();
        return switch (args.length) {
            case 2 -> giveItemIds();
            case 3, 4 -> playerNames();
            default -> List.of();
        };
    }

    private List<String> giveItemIds() {
        List<String> cached = giveItemIdCache;
        if (cached == null) {
            java.util.List<String> ids = new java.util.ArrayList<>();
            ids.addAll(MagicItemRegistries.ITEM_DEFINITIONS.values().stream().map(def -> def.getKey().getKey()).collect(Collectors.toList()));
            ids.addAll(MagicItemRegistries.ENGRAVING_DEFINITIONS.values().stream().map(def -> def.getKey().getKey()).collect(Collectors.toList()));
            cached = ids;
            giveItemIdCache = cached;
        }
        return cached;
    }

    private List<String> tabConvert(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_CONVERT)) return List.of();
        if (args.length == 2) return playerNames();
        return List.of();
    }

    private List<String> tabSetAdd(CommandSender sender, String[] args, Permission perm, int playerArgIndex) {
        if (!Permission.hasPermission(sender, perm)) return List.of();
        return switch (args.length) {
            case 2 -> List.of("add", "set");
            case 3 -> List.of();
            case 4 -> args.length == playerArgIndex ? playerNames() : List.of();
            default -> List.of();
        };
    }

    private List<String> tabMastery(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_MASTERY)) return List.of();
        return switch (args.length) {
            case 2 -> spellIds();
            case 3 -> List.of("set", "add");
            case 4 -> List.of();
            case 5 -> playerNames();
            default -> List.of();
        };
    }

    private List<String> tabProfile(CommandSender sender, String[] args) {
        // Execution allows self without a permission but others only with COMMAND_PROFILE;
        // completion must not leak online names to senders who could not view them.
        if (args.length == 2) {
            List<String> completions = new java.util.ArrayList<>();
            if (sender instanceof Player self) completions.addAll(pageNumbers(self));
            if (Permission.hasPermission(sender, Permission.COMMAND_PROFILE)) completions.addAll(playerNames());
            return completions;
        }
        if (args.length == 3) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target != null && (sender == target || Permission.hasPermission(sender, Permission.COMMAND_PROFILE))) {
                return pageNumbers(target);
            }
        }
        return List.of();
    }

    private List<String> pageNumbers(Player target) {
        long now = System.currentTimeMillis();
        int total;
        if (target.getUniqueId().equals(cachedProfilePagePlayer) && now - cachedProfilePageStamp < 1000L) {
            total = cachedProfilePageCount;
        } else {
            MagicProfile profile = ProfileManager.getOrLoadProfile(target.getUniqueId(), MagicProfile.class);
            total = new ProfilePages(key -> lang().get(key)).build(profile).size();
            cachedProfilePagePlayer = target.getUniqueId();
            cachedProfilePageCount = total;
            cachedProfilePageStamp = now;
        }
        List<String> numbers = new java.util.ArrayList<>(total);
        for (int i = 1; i <= total; i++) numbers.add(String.valueOf(i));
        return numbers;
    }

    private List<String> tabStats(CommandSender sender, String[] args) {
        if (args.length == 2 && Permission.hasPermission(sender, Permission.COMMAND_STATS_OTHER)) return playerNames();
        return List.of();
    }


    private List<String> tabConfig(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_CONFIG)) return List.of();
        if (args.length == 2) return List.of("show", "validate", "diagnose");
        if (args.length == 3) {
            if (args[1].equalsIgnoreCase("validate") || args[1].equalsIgnoreCase("show")) {
                List<String> names = new java.util.ArrayList<>(ConfigManager.getConfigs().keySet());
                names.addAll(ConfigManager.getDefaultConfigs().keySet());
                return names.stream().distinct().collect(Collectors.toList());
            }
        }
        return List.of();
    }

    private List<String> tabDiagnostics(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_DIAGNOSE)) return List.of();
        return List.of();
    }

    private List<String> tabCastMode(CommandSender sender, String[] args) {
        if (args.length == 2) return CAST_MODES;
        return List.of();
    }

    private List<String> tabModifier(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_MODIFIER)) return List.of();
        return switch (args.length) {
            case 2 -> List.of("revoke", "list", "inspect", "show");
            case 3 -> switch (args[1].toLowerCase()) {
                case "revoke" -> List.of();
                case "list", "inspect", "show" -> playerNames();
                default -> List.of();
            };
            case 4 -> switch (args[1].toLowerCase()) {
                case "revoke" -> playerNames();
                default -> List.of();
            };
            default -> List.of();
        };
    }

    private List<String> tabBooster(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_BOOSTER)) return List.of();
        return switch (args.length) {
            case 2 -> List.of("start", "stop", "list");
            case 3 -> List.of("world", "group");
            case 4 -> {
                String scope = args[2].toLowerCase();
                if (scope.equals("world") || scope.equals("worlds"))
                    yield Bukkit.getWorlds().stream().map(World::getName).collect(Collectors.toList());
                if (scope.equals("group") || scope.equals("groups"))
                    yield new java.util.ArrayList<>(ProgressionMultiplierService.getGroupMultipliers().keySet());
                yield List.of();
            }
            default -> List.of();
        };
    }

    private List<String> tabEffect(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_DEBUG)) return List.of();
        if (args.length == 2) return playerNames();
        if (args.length == 3 && ("list".equals(args[1].toLowerCase())
                || "inspect".equals(args[1].toLowerCase())
                || "show".equals(args[1].toLowerCase()))) return playerNames();
        return List.of();
    }
    private List<String> tabSummon(CommandSender sender, String[] args) {
        if (!Permission.hasPermission(sender, Permission.COMMAND_SUMMON)) return List.of();
        return switch (args.length) {
            case 2 -> magicMobIds();
            case 3, 4 -> playerNames();
            default -> List.of();
        };
    }

    private List<String> magicMobIds() {
        List<String> cached = magicMobIdCache;
        if (cached == null) {
            cached = Arrays.stream(MagicEntityType.values()).map(MagicEntityType::getId).collect(Collectors.toList());
            magicMobIdCache = cached;
        }
        return cached;
    }

    private List<String> spellIds() {
        List<String> cached = spellIdCache;
        if (cached == null) {
            cached = SpellRegistry.getAllSpells().values().stream().map(Spell::getId).collect(Collectors.toList());
            spellIdCache = cached;
        }
        return cached;
    }

    private List<String> playerNames() {
        long now = System.currentTimeMillis();
        List<String> cached = cachedPlayerNames;
        if (cached != null && now - cachedPlayerNamesStamp < 1000L) return cached;
        List<String> names = Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
        cachedPlayerNames = names;
        cachedPlayerNamesStamp = now;
        return names;
    }

    public static void refreshStaticCompletions() {
        spellIdCache = SpellRegistry.getAllSpells().values().stream().map(Spell::getId).collect(Collectors.toList());
        magicMobIdCache = Arrays.stream(MagicEntityType.values()).map(MagicEntityType::getId).collect(Collectors.toList());
        giveItemIdCache = null;
        RecipesCommand.invalidateRecipeIdCache();
    }
}
