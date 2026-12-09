package com.easyrollback.forge1165.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.forge1165.EasyRollbackMod;
import com.easyrollback.forge1165.backup.DimensionIdMapper;
import com.easyrollback.forge1165.config.EasyRollbackConfig;
import com.easyrollback.forge1165.util.ServerChatHelper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.inventory.EnderChestInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.network.play.server.SHeldItemChangePacket;
import net.minecraft.network.play.server.SPlayEntityEffectPacket;
import net.minecraft.network.play.server.SSetExperiencePacket;
import net.minecraft.network.play.server.SUpdateHealthPacket;
import net.minecraft.potion.EffectInstance;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.PlayerList;
import net.minecraft.util.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.world.storage.IServerWorldInfo;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.fml.server.ServerLifecycleHooks;

public final class Forge1165PlayerStateManager {

    private Forge1165PlayerStateManager() {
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

        for (ServerPlayerEntity player : playerList.getPlayers()) {
            if (player == null) {
                continue;
            }
            CompoundNBT nbt = new CompoundNBT();
            player.saveWithoutId(nbt);
            File outFile = new File(onlinePlayersDir, player.getUUID().toString() + ".dat");
            try {
                writeCompressedNbt(outFile, nbt);
            } catch (IOException e) {
                EasyRollbackMod.LOGGER.warn("Failed to capture online player NBT for " + player.getGameProfile().getName(), e);
            }
        }
    }

    public static int restoreAllPlayersAndWorldMeta(ServerWorld overworld, File metaSnapshotDir, File worldRootDir) {
        if (metaSnapshotDir == null || !metaSnapshotDir.isDirectory()) {
            return 0;
        }

        File archivedLevelDat = new File(metaSnapshotDir, "level.dat");
        CompoundNBT levelRootNbt = null;
        if (archivedLevelDat.isFile() && overworld != null) {
            try {
                levelRootNbt = readCompressedNbt(archivedLevelDat);
                if (levelRootNbt != null && levelRootNbt.contains("Data", Constants.NBT.TAG_COMPOUND)) {
                    CompoundNBT dataTag = levelRootNbt.getCompound("Data");
                    if (overworld.getLevelData() instanceof IServerWorldInfo) {
                        IServerWorldInfo info = (IServerWorldInfo) overworld.getLevelData();
                        if (dataTag.contains("Time", Constants.NBT.TAG_ANY_NUMERIC)) {
                            info.setGameTime(dataTag.getLong("Time"));
                        }
                        if (dataTag.contains("DayTime", Constants.NBT.TAG_ANY_NUMERIC)) {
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
        List<ServerPlayerEntity> snapshotPlayers = new ArrayList<ServerPlayerEntity>(playerList.getPlayers());
        for (ServerPlayerEntity player : snapshotPlayers) {
            if (player == null) {
                continue;
            }
            try {
                CompoundNBT snapNbt = resolvePlayerSnapshotNbt(
                        server, player, onlineDir, archivedPlayerDir, levelRootNbt);
                if (snapNbt != null) {
                    applySnapshotToOnlinePlayer(server, player, snapNbt);
                } else {
                    resetPostBackupNewPlayer(server, overworld, player);
                }
                restoredCount++;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.error("Failed to restore online player " + player.getGameProfile().getName(), t);
            }
        }

        playerList.saveAll();
        return restoredCount;
    }

    private static CompoundNBT resolvePlayerSnapshotNbt(
            MinecraftServer server,
            ServerPlayerEntity player,
            File onlineDir,
            File archivedPlayerDir,
            CompoundNBT levelRootNbt) throws IOException {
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
                && player.getGameProfile().getName().equals(server.getSingleplayerName())
                && levelRootNbt != null
                && levelRootNbt.contains("Data", Constants.NBT.TAG_COMPOUND)) {
            CompoundNBT data = levelRootNbt.getCompound("Data");
            if (data.contains("Player", Constants.NBT.TAG_COMPOUND)) {
                return data.getCompound("Player");
            }
        }
        return null;
    }

    private static void applySnapshotToOnlinePlayer(
            MinecraftServer server,
            ServerPlayerEntity player,
            CompoundNBT snapNbt) {
        player.closeContainer();
        player.inventory.setCarried(ItemStack.EMPTY);

        if (snapNbt.contains("Dimension", Constants.NBT.TAG_STRING)) {
            RegistryKey<World> targetKey = DimensionIdMapper.fromLocationString(snapNbt.getString("Dimension"));
            ServerWorld targetWorld = server.getLevel(targetKey);
            if (targetWorld != null && !targetWorld.dimension().equals(player.getLevel().dimension())) {
                player.teleportTo(targetWorld, player.getX(), player.getY(), player.getZ(), player.yRot, player.xRot);
            }
        }

        player.removeAllEffects();
        player.inventory.clearContent();
        player.load(snapNbt);

        float maxHealth = Math.max(1.0F, player.getMaxHealth());
        if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
        } else if (player.getHealth() <= 0.0F) {
            player.setHealth(1.0F);
        }

        ServerWorld targetWorld = player.getLevel();
        if (targetWorld != null) {
            int bx = MathHelper.floor(player.getX());
            int by = MathHelper.floor(player.getY());
            int bz = MathHelper.floor(player.getZ());
            boolean insideSolid = targetWorld.getBlockState(new BlockPos(bx, by, bz)).getMaterial().isSolid()
                    || targetWorld.getBlockState(new BlockPos(bx, by + 1, bz)).getMaterial().isSolid();
            if (insideSolid || by < 1) {
                int safeY = targetWorld.getHeight(Heightmap.Type.MOTION_BLOCKING, bx, bz) + 1;
                player.setPos(player.getX(), Math.max(1.0, safeY), player.getZ());
            }
        }

        syncPlayerClientState(player);
    }

    private static void resetPostBackupNewPlayer(
            MinecraftServer server,
            ServerWorld overworld,
            ServerPlayerEntity player) {
        player.closeContainer();
        player.inventory.setCarried(ItemStack.EMPTY);

        if (overworld != null && !overworld.dimension().equals(player.getLevel().dimension())) {
            BlockPos spawn = overworld.getSharedSpawnPos();
            int safeY = overworld.getHeight(Heightmap.Type.MOTION_BLOCKING, spawn.getX(), spawn.getZ()) + 1;
            player.teleportTo(overworld, spawn.getX() + 0.5, Math.max(1.0, safeY), spawn.getZ() + 0.5, 0.0F, 0.0F);
        }

        player.removeAllEffects();
        player.inventory.clearContent();
        EnderChestInventory enderChest = player.getEnderChestInventory();
        if (enderChest != null) {
            enderChest.clearContent();
        }

        player.experienceLevel = 0;
        player.totalExperience = 0;
        player.experienceProgress = 0.0F;
        player.setHealth(player.getMaxHealth());
        player.getFoodData().eat(20, 5.0F);
        player.inventory.selected = 0;

        if (overworld != null) {
            BlockPos spawn = overworld.getSharedSpawnPos();
            int safeY = overworld.getHeight(Heightmap.Type.MOTION_BLOCKING, spawn.getX(), spawn.getZ()) + 1;
            player.teleportTo(overworld, spawn.getX() + 0.5, Math.max(1.0, safeY), spawn.getZ() + 0.5, 0.0F, 0.0F);
        }

        syncPlayerClientState(player);
        ServerChatHelper.sendToPlayer(
                player,
                EasyRollbackConfig.get().getNotifyPrefix(),
                LangText.of("easyrollback.chat.new_player_reset"));
    }

    private static void syncPlayerClientState(ServerPlayerEntity player) {
        if (player.connection == null) {
            return;
        }
        player.connection.teleport(
                player.getX(), player.getY(), player.getZ(), player.yRot, player.xRot);

        player.inventoryMenu.broadcastChanges();
        player.refreshContainer(player.inventoryMenu);
        player.onUpdateAbilities();
        player.connection.send(new SUpdateHealthPacket(
                player.getHealth(),
                player.getFoodData().getFoodLevel(),
                player.getFoodData().getSaturationLevel()));
        player.connection.send(new SSetExperiencePacket(
                player.experienceProgress,
                player.totalExperience,
                player.experienceLevel));
        player.connection.send(new SHeldItemChangePacket(player.inventory.selected));

        for (EffectInstance eff : player.getActiveEffects()) {
            player.connection.send(new SPlayEntityEffectPacket(player.getId(), eff));
        }
    }

    private static void writeCompressedNbt(File file, CompoundNBT nbt) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try {
            CompressedStreamTools.writeCompressed(nbt, out);
        } finally {
            out.close();
        }
    }

    private static CompoundNBT readCompressedNbt(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            return CompressedStreamTools.readCompressed(in);
        } finally {
            in.close();
        }
    }
}
