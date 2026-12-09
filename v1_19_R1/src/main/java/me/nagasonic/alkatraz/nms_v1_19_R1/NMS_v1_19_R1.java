package me.nagasonic.alkatraz.nms_v1_19_R1;
import me.nagasonic.alkatraz.nms.NMS;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.datafixers.util.Pair;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.nms_v1_19_R1.entity.AiSpecRegistration;
import me.nagasonic.alkatraz.nms_v1_19_R1.entity.MagicEntitySpawner;
import me.nagasonic.alkatraz.nms_v1_19_R1.entity.GoalBridge;
import me.nagasonic.alkatraz.nms_v1_19_R1.entity.NmsMobBrainContext;
import me.nagasonic.alkatraz.util.Skin;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_19_R1.entity.CraftEntity;
import org.bukkit.craftbukkit.v1_19_R1.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_19_R1.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.v1_19_R1.inventory.CraftItemStack;
import org.bukkit.entity.Horse;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import net.minecraft.world.item.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.*;

public final class NMS_v1_19_R1 implements NMS {

    @Override
    public void setTransparent(org.bukkit.entity.Entity e, Player target, boolean trans) {
        if (!(e instanceof Player entityPlayer)) return;

        // Send a private team to this viewer only: mutating the shared scoreboard would
        // broadcast every entry change to all players.
        ServerPlayer viewer = ((CraftPlayer) target).getHandle();
        PlayerTeam team = new PlayerTeam(new Scoreboard(), NMS.transparentTeamName(target.getUniqueId(), entityPlayer.getUniqueId()));
        team.setSeeFriendlyInvisibles(true);

        if (trans) {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, target.getName(), ClientboundSetPlayerTeamPacket.Action.ADD));
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, entityPlayer.getName(), ClientboundSetPlayerTeamPacket.Action.ADD));
        } else {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, entityPlayer.getName(), ClientboundSetPlayerTeamPacket.Action.REMOVE));
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createRemovePacket(team));
        }
    }

    @Override
    public void sendGlowingPacket(org.bukkit.entity.Entity entity, Player viewer, boolean glowing) {
        net.minecraft.world.entity.Entity nmsEntity = ((CraftEntity) entity).getHandle();
        byte flags = 0;
        net.minecraft.network.syncher.EntityDataAccessor<Byte> flagsAccessor = null;
        for (SynchedEntityData.DataItem<?> item : nmsEntity.getEntityData().getAll()) {
            if (item.getAccessor().getId() == 0 && item.getValue() instanceof Byte current) {
                flags = current;
                @SuppressWarnings("unchecked")
                var accessor = (net.minecraft.network.syncher.EntityDataAccessor<Byte>) item.getAccessor();
                flagsAccessor = accessor;
                break;
            }
        }
        if (flagsAccessor == null) return;
        byte out = glowing ? (byte) (flags | (1 << 6)) : (byte) (flags & ~(1 << 6));
        // 1.19.1 has no DataValue list ctor: the packet takes a SynchedEntityData
        // (true = send all items), so hand it a temp one holding only flag id 0.
        SynchedEntityData temp = new SynchedEntityData(nmsEntity);
        temp.define(flagsAccessor, out);
        var packet = new ClientboundSetEntityDataPacket(nmsEntity.getId(), temp, true);
        ((CraftPlayer) viewer).getHandle().connection.send(packet);
    }

    @Override
    public void fakeArmor(HumanEntity e, Player target, org.bukkit.inventory.ItemStack helmet, org.bukkit.inventory.ItemStack chest, org.bukkit.inventory.ItemStack legs, org.bukkit.inventory.ItemStack boots) {
        net.minecraft.world.entity.Entity nmsEntity = ((CraftEntity) e).getHandle();
        ServerPlayer viewer = ((CraftPlayer) target).getHandle();

        List<Pair<EquipmentSlot, ItemStack>> equipmentList = new ArrayList<>();
        java.util.function.Function<org.bukkit.inventory.ItemStack, ItemStack> toNms =
                (item) -> item != null ? org.bukkit.craftbukkit.v1_19_R1.inventory.CraftItemStack.asNMSCopy(item) : ItemStack.EMPTY;
        equipmentList.add(new Pair<>(EquipmentSlot.HEAD, toNms.apply(helmet)));
        equipmentList.add(new Pair<>(EquipmentSlot.CHEST, toNms.apply(chest)));
        equipmentList.add(new Pair<>(EquipmentSlot.LEGS, toNms.apply(legs)));
        equipmentList.add(new Pair<>(EquipmentSlot.FEET, toNms.apply(boots)));

        ClientboundSetEquipmentPacket packet =
                new ClientboundSetEquipmentPacket(nmsEntity.getId(), equipmentList);

        viewer.connection.send(packet);
    }

    @Override
    public void fakeExp(Player player, float progress, int level, int totalExp) {
        ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();

        ClientboundSetExperiencePacket packet = new ClientboundSetExperiencePacket(progress, totalExp, level);
        nmsPlayer.connection.send(packet);
    }

    @Override
    public void changeSkin(Player player, List<Player> viewers, Skin skin) {
        changeSkinElse(player, viewers, skin);
        refresh(player);
    }

    @Override
    public void changeSkinElse(Player player, List<Player> viewers, Skin skin) {
        ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();
        GameProfile profile = nmsPlayer.getGameProfile();
        profile.getProperties().removeAll("textures");
        profile.getProperties().put("textures", new Property("textures", skin.getTexture(), skin.getSignature()));
        for (Player other : viewers){
            if (other != player){
                hideAndShow(other, player);
            }
        }
    }

    @Override
    public void registerMagicEntities() {
        AiSpecRegistration.registerAll();
    }

    @Override
    public Optional<org.bukkit.entity.Entity> spawnMagicEntity(String key, Location location) {
        return MagicEntitySpawner.INSTANCE.spawnMagicEntity(key, location);
    }

    @Override
    public Object unwrapMob(org.bukkit.entity.LivingEntity entity) {
        return ((CraftLivingEntity) entity).getHandle();
    }

    @Override
    public void wipeGoals(Object nativeMob) {
        Mob mob = (Mob) nativeMob;
        mob.goalSelector.removeAllGoals();
        mob.targetSelector.removeAllGoals();
    }

    @Override
    public void addGoal(Object nativeMob, Object nativeGoal, int priority, boolean target) {
        Mob mob = (Mob) nativeMob;
        Goal goal = (Goal) nativeGoal;
        if (target) mob.targetSelector.addGoal(priority, goal);
        else mob.goalSelector.addGoal(priority, goal);
    }

    @Override
    public Object bridgeCustomGoal(Object nativeMob, me.nagasonic.alkatraz.api.mobs.Goal apiGoal) {
        Mob mob = (Mob) nativeMob;
        return new GoalBridge(apiGoal, new NmsMobBrainContext(mob));
    }

    public void refresh(Player player){
        ServerPlayer nmsPlayer = ((CraftPlayer) player).getHandle();
        resendInfoPackets(player, player);
        ServerLevel world = nmsPlayer.getLevel();

        // --- Collect data for the packet
        ResourceKey<DimensionType> dimensionTypeKey = world.dimensionTypeId(); // e.g. "minecraft:overworld"
        ResourceKey<Level> dimensionKey = world.dimension();                  // e.g. "minecraft:overworld"
        long seed = world.getSeed();

        GameType currentGamemode = nmsPlayer.gameMode.getGameModeForPlayer();
        GameType previousGamemode = nmsPlayer.gameMode.getPreviousGameModeForPlayer();

        boolean debug = world.isDebug();
        boolean flat = world.isFlat();
        boolean keepAllPlayerData = true;

        Optional<GlobalPos> lastDeathLocation = nmsPlayer.getLastDeathLocation(); // Optional.empty() if none

        ClientboundRespawnPacket packet = new ClientboundRespawnPacket(
                dimensionTypeKey,
                dimensionKey,
                seed,
                currentGamemode,
                previousGamemode,
                debug,
                flat,
                keepAllPlayerData,
                lastDeathLocation
        );
        nmsPlayer.connection.send(packet);
        Location l = player.getLocation();
        nmsPlayer.connection.teleport(l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
        nmsPlayer.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().getHeldItemSlot()));
        for (var effect : nmsPlayer.getActiveEffects()) {
            nmsPlayer.connection.send(new ClientboundUpdateMobEffectPacket(nmsPlayer.getId(), effect));
        }
        nmsPlayer.connection.send(new ClientboundPlayerAbilitiesPacket(nmsPlayer.getAbilities()));
        fakeExp(player, player.getExp(), player.getLevel(), player.getTotalExperience());
        ((CraftPlayer) player).updateScaledHealth();
        player.updateInventory();
    }

    public void resendInfoPackets(Player toResend, Player toSendTo) {
        ServerPlayer nmsPlayer = ((CraftPlayer) toResend).getHandle();
        ServerPlayer nmsViewer = ((CraftPlayer) toSendTo).getHandle();
        ClientboundPlayerInfoPacket removePacket = new ClientboundPlayerInfoPacket(ClientboundPlayerInfoPacket.Action.REMOVE_PLAYER, nmsPlayer);
        ClientboundPlayerInfoPacket addPacket = new ClientboundPlayerInfoPacket(ClientboundPlayerInfoPacket.Action.ADD_PLAYER, nmsPlayer);
        nmsViewer.connection.send(removePacket);
        nmsViewer.connection.send(addPacket);
    }

    @SuppressWarnings("deprecation")
    private void hideAndShow(Player player, Player other) {
        try {
            player.hidePlayer(Alkatraz.getInstance(), other);
        } catch (NoSuchMethodError ignored) {
            // Backwards compatibility
            player.hidePlayer(other);
        }

        try {
            player.showPlayer(Alkatraz.getInstance(), other);
        } catch (NoSuchMethodError ignored) {
            // Backwards compatibility
            player.showPlayer(other);
        }
    }

}
