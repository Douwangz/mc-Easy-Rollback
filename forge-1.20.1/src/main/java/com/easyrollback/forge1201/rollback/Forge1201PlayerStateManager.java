package com.easyrollback.forge1201.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.forge1201.EasyRollbackMod;
import com.easyrollback.forge1201.backup.DimensionIdMapper;
import com.easyrollback.forge1201.config.EasyRollbackConfig;
import com.easyrollback.forge1201.util.ServerChatHelper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class Forge1201PlayerStateManager {

    private Forge1201PlayerStateManager() {
    }

    public static void captureOnlinePlayers(File onlinePlayersDir) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        PlayerList playerList = server.getPlayerList();
        playerList.saveAll();

        if (onlinePlayersDir == null) {
            return;
        }
        if (!onlinePlayersDir.exists() && !onlinePlayersDir.mkdirs()) {
            return;
        }

        for (ServerPlayer player : playerList.getPlayers()) {
            if (player == null) {
                continue;
            }
            CompoundTag nbt = new CompoundTag();
            player.saveWithoutId(nbt);
            File outFile = new File(onlinePlayersDir, player.getUUID().toString() + ".dat");
            try {
                writeCompressedNbt(outFile, nbt);
            } catch (IOException e) {
                EasyRollbackMod.LOGGER.warn("Failed to capture online player NBT for " + player.getGameProfile().getName(), e);
            }
        }
    }

    public static int restoreAllPlayersAndWorldMeta(ServerLevel overworld, File metaSnapshotDir, File worldRootDir) {
        if (metaSnapshotDir == null || !metaSnapshotDir.isDirectory()) {
            return 0;
        }

        File archivedLevelDat = new File(metaSnapshotDir, "level.dat");
        CompoundTag levelRootNbt = null;
        if (archivedLevelDat.isFile() && overworld != null) {
            try {
                levelRootNbt = readCompressedNbt(archivedLevelDat);
                if (levelRootNbt != null && levelRootNbt.contains("Data", Tag.TAG_COMPOUND)) {
                    CompoundTag dataTag = levelRootNbt.getCompound("Data");
                    if (overworld.getLevelData() instanceof ServerLevelData) {
                        ServerLevelData info = (ServerLevelData) overworld.getLevelData();
                        if (dataTag.contains("Time", Tag.TAG_ANY_NUMERIC)) {
                            info.setGameTime(dataTag.getLong("Time"));
                        }
                        if (dataTag.contains("DayTime", Tag.TAG_ANY_NUMERIC)) {
                            info.setDayTime(dataTag.getLong("DayTime"));
                        }
                        info.setRaining(dataTag.getBoolean("raining"));
                        info.setRainTime(dataTag.getInt("rainTime"));
                        info.setThundering(dataTag.getBoolean("thundering"));
                        info.setThunderTime(dataTag.getInt("thunderTime"));
                    }
                }
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.warn("Failed to restore level.dat world time/weather", e);
            }
        }

        File onlineDir = new File(metaSnapshotDir, "online_players");
        File archivedPlayerDir = new File(metaSnapshotDir, "playerdata");

        if (worldRootDir != null && (onlineDir.isDirectory() || archivedPlayerDir.isDirectory())) {
            File targetPlayerDir = new File(worldRootDir, "playerdata");
            if (targetPlayerDir.exists() || targetPlayerDir.mkdirs()) {
                File[] existingTargetFiles = targetPlayerDir.listFiles();
                if (existingTargetFiles != null) {
                    for (File existing : existingTargetFiles) {
                        if (existing.isFile() && existing.getName().endsWith(".dat")) {
                            String name = existing.getName();
                            boolean inOnline = new File(onlineDir, name).isFile();
                            boolean inOffline = new File(archivedPlayerDir, name).isFile();
                            if (!inOnline && !inOffline) {
                                existing.delete();
                            }
                        }
                    }
                }
                if (archivedPlayerDir.isDirectory()) {
                    File[] files = archivedPlayerDir.listFiles();
                    if (files != null) {
                        for (File pf : files) {
                            if (pf.isFile()) {
                                try {
                                    java.nio.file.Files.copy(
                                            pf.toPath(),
                                            new File(targetPlayerDir, pf.getName()).toPath(),
                                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                                } catch (IOException e) {
                                    EasyRollbackMod.LOGGER.warn("Failed to restore offline player file: " + pf.getName(), e);
                                }
                            }
                        }
                    }
                }
            }
        }

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getPlayerList() == null) {
            return 0;
        }
        PlayerList playerList = server.getPlayerList();

        int restoredCount = 0;
        List<ServerPlayer> snapshotPlayers = new ArrayList<ServerPlayer>(playerList.getPlayers());
        for (ServerPlayer player : snapshotPlayers) {
            if (player == null) {
                continue;
            }
            try {
                CompoundTag snapNbt = resolvePlayerSnapshotNbt(
                        server, player, onlineDir, archivedPlayerDir, levelRootNbt);
                if (snapNbt != null) {
                    applySnapshotToOnlinePlayer(server, player, snapNbt);
                } else {
                    resetPostBackupNewPlayer(overworld, player);
                }
                restoredCount++;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.error("Failed to restore online player " + player.getGameProfile().getName(), t);
            }
        }

        playerList.saveAll();
        return restoredCount;
    }

    private static CompoundTag resolvePlayerSnapshotNbt(
            MinecraftServer server,
            ServerPlayer player,
            File onlineDir,
            File archivedPlayerDir,
            CompoundTag levelRootNbt) throws IOException {
        String uuidName = player.getUUID().toString() + ".dat";

        File onlineFile = new File(onlineDir, uuidName);
        if (onlineFile.isFile()) {
            return readCompressedNbt(onlineFile);
        }

        File offlineFile = new File(archivedPlayerDir, uuidName);
        if (offlineFile.isFile()) {
            return readCompressedNbt(offlineFile);
        }

        if (server != null
                && server.isSingleplayer()
                && server.isSingleplayerOwner(player.getGameProfile())
                && levelRootNbt != null
                && levelRootNbt.contains("Data", Tag.TAG_COMPOUND)) {
            CompoundTag data = levelRootNbt.getCompound("Data");
            if (data.contains("Player", Tag.TAG_COMPOUND)) {
                return data.getCompound("Player");
            }
        }
        return null;
    }

    private static void applySnapshotToOnlinePlayer(
            MinecraftServer server, ServerPlayer player, CompoundTag snapNbt) {
        player.closeContainer();
        player.containerMenu.setCarried(ItemStack.EMPTY);

        if (snapNbt.contains("Dimension", Tag.TAG_STRING)) {
            ResourceKey<Level> targetKey = DimensionIdMapper.fromLocationString(snapNbt.getString("Dimension"));
            ServerLevel targetWorld = server.getLevel(targetKey);
            if (targetWorld != null && !targetWorld.dimension().equals(player.serverLevel().dimension())) {
                player.teleportTo(targetWorld, player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            }
        }

        player.removeAllEffects();
        player.getInventory().clearContent();
        player.load(snapNbt);

        float maxHealth = Math.max(1.0F, player.getMaxHealth());
        if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
        } else if (player.getHealth() <= 0.0F) {
            player.setHealth(1.0F);
        }

        ServerLevel targetWorld = player.serverLevel();
        if (targetWorld != null) {
            int bx = Mth.floor(player.getX());
            int by = Mth.floor(player.getY());
            int bz = Mth.floor(player.getZ());
            boolean insideSolid = targetWorld.getBlockState(new BlockPos(bx, by, bz)).blocksMotion()
                    || targetWorld.getBlockState(new BlockPos(bx, by + 1, bz)).blocksMotion();
            if (insideSolid || by < targetWorld.getMinBuildHeight()) {
                int safeY = targetWorld.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) + 1;
                player.setPos(player.getX(), Math.max(targetWorld.getMinBuildHeight() + 1.0, safeY), player.getZ());
            }
        }

        syncPlayerClientState(player);
    }

    private static void resetPostBackupNewPlayer(ServerLevel overworld, ServerPlayer player) {
        player.closeContainer();
        player.containerMenu.setCarried(ItemStack.EMPTY);

        player.removeAllEffects();
        player.getInventory().clearContent();
        PlayerEnderChestContainer enderChest = player.getEnderChestInventory();
        if (enderChest != null) {
            enderChest.clearContent();
        }

        player.experienceLevel = 0;
        player.totalExperience = 0;
        player.experienceProgress = 0.0F;
        player.setHealth(player.getMaxHealth());
        player.getFoodData().eat(20, 5.0F);
        player.getInventory().selected = 0;

        if (overworld != null) {
            BlockPos spawn = overworld.getSharedSpawnPos();
            int safeY = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ()) + 1;
            player.teleportTo(overworld, spawn.getX() + 0.5, Math.max(1.0, safeY), spawn.getZ() + 0.5, 0.0F, 0.0F);
        }

        syncPlayerClientState(player);
        ServerChatHelper.sendToPlayer(
                player, EasyRollbackConfig.get().getNotifyPrefix(),
                LangText.of("easyrollback.chat.new_player_reset"));
    }

    private static void syncPlayerClientState(ServerPlayer player) {
        if (player.connection == null) {
            return;
        }
        player.connection.teleport(
                player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());

        player.inventoryMenu.broadcastChanges();
        player.inventoryMenu.sendAllDataToRemote();
        player.onUpdateAbilities();
        player.connection.send(new ClientboundSetHealthPacket(
                player.getHealth(),
                player.getFoodData().getFoodLevel(),
                player.getFoodData().getSaturationLevel()));
        player.connection.send(new ClientboundSetExperiencePacket(
                player.experienceProgress,
                player.totalExperience,
                player.experienceLevel));
        player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));

        for (MobEffectInstance eff : player.getActiveEffects()) {
            player.connection.send(new ClientboundUpdateMobEffectPacket(player.getId(), eff));
        }
    }

    private static void writeCompressedNbt(File file, CompoundTag nbt) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try {
            NbtIo.writeCompressed(nbt, out);
        } finally {
            out.close();
        }
    }

    private static CompoundTag readCompressedNbt(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            return NbtIo.readCompressed(in);
        } finally {
            in.close();
        }
    }
}
