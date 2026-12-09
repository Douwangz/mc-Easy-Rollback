package com.easyrollback.forge1710.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.forge1710.EasyRollbackMod;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.util.ServerChatHelper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.InventoryEnderChest;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S09PacketHeldItemChange;
import net.minecraft.network.play.server.S1DPacketEntityEffect;
import net.minecraft.network.play.server.S1FPacketSetExperience;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ServerConfigurationManager;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.Constants;

/**
 * Captures and hot-restores online and offline player inventories, health/food/XP,
 * active potions, positions, and all third-party mod player NBT ({@code ForgeData},
 * {@code IExtendedEntityProperties}) as well as {@code level.dat} world time/weather.
 *
 * <p>Strategy A for post-backup new players: players who first joined after the backup
 * snapshot (and thus have no archived player NBT) are reset to Overworld spawn with a
 * clean inventory/XP/ender-chest so items cannot be duplicated across a rollback.
 */
public final class Forge1710PlayerStateManager {

    private Forge1710PlayerStateManager() {
    }

    @SuppressWarnings("unchecked")
    public static void captureOnlinePlayers(File onlinePlayersDir) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager() == null) {
            return;
        }
        ServerConfigurationManager scm = server.getConfigurationManager();
        scm.saveAllPlayerData();

        if (onlinePlayersDir == null) {
            return;
        }
        if (!onlinePlayersDir.exists() && !onlinePlayersDir.mkdirs()) {
            EasyRollbackMod.LOGGER.warn("Failed to create online_players backup dir: {}", onlinePlayersDir.getAbsolutePath());
            return;
        }

        List<EntityPlayerMP> players = scm.playerEntityList;
        for (EntityPlayerMP player : players) {
            if (player == null) {
                continue;
            }
            NBTTagCompound nbt = new NBTTagCompound();
            player.writeToNBT(nbt);
            File outFile = new File(onlinePlayersDir, player.getUniqueID().toString() + ".dat");
            try {
                writeCompressedNbt(outFile, nbt);
            } catch (IOException e) {
                EasyRollbackMod.LOGGER.warn("Failed to capture online player NBT for " + player.getCommandSenderName(), e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static int restoreAllPlayersAndWorldMeta(WorldServer overworld, File metaSnapshotDir, File worldRootDir) {
        if (metaSnapshotDir == null || !metaSnapshotDir.isDirectory()) {
            return 0;
        }

        // 1. Restore level.dat time & weather onto live WorldInfo
        File archivedLevelDat = new File(metaSnapshotDir, "level.dat");
        NBTTagCompound levelRootNbt = null;
        if (archivedLevelDat.isFile() && overworld != null) {
            try {
                levelRootNbt = readCompressedNbt(archivedLevelDat);
                if (levelRootNbt != null && levelRootNbt.hasKey("Data", Constants.NBT.TAG_COMPOUND)) {
                    NBTTagCompound dataTag = levelRootNbt.getCompoundTag("Data");
                    WorldInfo info = overworld.getWorldInfo();
                    if (dataTag.hasKey("Time", Constants.NBT.TAG_ANY_NUMERIC)) {
                        info.incrementTotalWorldTime(dataTag.getLong("Time") - info.getWorldTotalTime());
                    }
                    if (dataTag.hasKey("DayTime", Constants.NBT.TAG_ANY_NUMERIC)) {
                        info.setWorldTime(dataTag.getLong("DayTime"));
                    }
                    info.setRaining(dataTag.getBoolean("raining"));
                    info.setRainTime(dataTag.getInteger("rainTime"));
                    info.setThundering(dataTag.getBoolean("thundering"));
                    info.setThunderTime(dataTag.getInteger("thunderTime"));
                }
            } catch (Exception e) {
                EasyRollbackMod.LOGGER.warn("Failed to restore level.dat world time/weather", e);
            }
        }

        File onlineDir = new File(metaSnapshotDir, "online_players");
        File archivedPlayerDir = new File(metaSnapshotDir, "playerdata");

        // 2. Restore offline playerdata/*.dat and prune post-backup offline player files (Strategy A)
        if (worldRootDir != null && (onlineDir.isDirectory() || archivedPlayerDir.isDirectory())) {
            File targetPlayerDir = new File(worldRootDir, "playerdata");
            if (targetPlayerDir.exists() || targetPlayerDir.mkdirs()) {
                // Remove offline playerdata files for players who first joined after the backup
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

        // 3. Hot-restore all currently online players (or reset post-backup brand-new players)
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager() == null) {
            return 0;
        }
        ServerConfigurationManager scm = server.getConfigurationManager();

        int restoredCount = 0;
        List<EntityPlayerMP> players = scm.playerEntityList;
        for (EntityPlayerMP player : players) {
            if (player == null) {
                continue;
            }
            try {
                NBTTagCompound snapNbt = resolvePlayerSnapshotNbt(
                        server,
                        player,
                        onlineDir,
                        archivedPlayerDir,
                        levelRootNbt);
                if (snapNbt != null) {
                    applySnapshotToOnlinePlayer(scm, player, snapNbt);
                } else {
                    resetPostBackupNewPlayer(scm, overworld, player);
                }
                restoredCount++;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.error("Failed to restore online player " + player.getCommandSenderName(), t);
            }
        }

        scm.saveAllPlayerData();
        return restoredCount;
    }

    private static NBTTagCompound resolvePlayerSnapshotNbt(
            MinecraftServer server,
            EntityPlayerMP player,
            File onlineDir,
            File archivedPlayerDir,
            NBTTagCompound levelRootNbt) throws IOException {
        String uuidName = player.getUniqueID().toString() + ".dat";

        File onlineFile = new File(onlineDir, uuidName);
        if (onlineFile.isFile()) {
            return readCompressedNbt(onlineFile);
        }

        File offlineFile = new File(archivedPlayerDir, uuidName);
        if (offlineFile.isFile()) {
            return readCompressedNbt(offlineFile);
        }

        // Singleplayer host-only fallback (never apply Data.Player to LAN guests!)
        if (server != null
                && server.isSinglePlayer()
                && player.getCommandSenderName().equals(server.getServerOwner())
                && levelRootNbt != null
                && levelRootNbt.hasKey("Data", Constants.NBT.TAG_COMPOUND)) {
            NBTTagCompound data = levelRootNbt.getCompoundTag("Data");
            if (data.hasKey("Player", Constants.NBT.TAG_COMPOUND)) {
                return data.getCompoundTag("Player");
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void applySnapshotToOnlinePlayer(
            ServerConfigurationManager scm,
            EntityPlayerMP player,
            NBTTagCompound snapNbt) {
        // Close open containers and clear cursor item to prevent ghost items
        player.closeScreen();
        player.inventory.setItemStack(null);

        // Transfer dimension first if the snapshot was taken in a different loaded dimension
        if (snapNbt.hasKey("Dimension", Constants.NBT.TAG_ANY_NUMERIC)) {
            int targetDim = snapNbt.getInteger("Dimension");
            if (targetDim != player.dimension && DimensionManager.getWorld(targetDim) != null) {
                scm.transferPlayerToDimension(player, targetDim);
            }
        }

        // Clear current potions and inventory before applying snapshot NBT
        player.clearActivePotions();
        player.inventory.clearInventory(null, -1);

        // Apply complete player NBT (inventory, armor, ender chest, XP, health, food, ForgeData, mod properties)
        player.readFromNBT(snapNbt);

        // Clamp health safely for mods that alter max health (e.g., Tinkers' Construct heart canisters)
        float maxHealth = Math.max(1.0F, player.getMaxHealth());
        if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
        } else if (player.getHealth() <= 0.0F) {
            player.setHealth(1.0F);
        }

        // Ensure safe non-suffocating position
        WorldServer targetWorld = player.getServerForPlayer();
        if (targetWorld != null) {
            int bx = MathHelper.floor_double(player.posX);
            int by = MathHelper.floor_double(player.posY);
            int bz = MathHelper.floor_double(player.posZ);
            boolean insideSolid = targetWorld.getBlock(bx, by, bz).getMaterial().isSolid()
                    || targetWorld.getBlock(bx, by + 1, bz).getMaterial().isSolid();
            if (insideSolid || by < 1) {
                int safeY = targetWorld.getTopSolidOrLiquidBlock(bx, bz) + 1;
                player.setPosition(player.posX, Math.max(1.0, safeY), player.posZ);
            }
        }

        syncPlayerClientState(player);
    }

    private static void resetPostBackupNewPlayer(
            ServerConfigurationManager scm,
            WorldServer overworld,
            EntityPlayerMP player) {
        player.closeScreen();
        player.inventory.setItemStack(null);

        if (player.dimension != 0 && DimensionManager.getWorld(0) != null) {
            scm.transferPlayerToDimension(player, 0);
        }

        player.clearActivePotions();
        player.inventory.clearInventory(null, -1);
        InventoryEnderChest enderChest = player.getInventoryEnderChest();
        if (enderChest != null) {
            for (int i = 0; i < enderChest.getSizeInventory(); i++) {
                enderChest.setInventorySlotContents(i, null);
            }
        }

        player.experienceLevel = 0;
        player.experienceTotal = 0;
        player.experience = 0.0F;
        player.setHealth(player.getMaxHealth());
        player.getFoodStats().addStats(20, 5.0F);
        player.inventory.currentItem = 0;

        if (overworld != null) {
            ChunkCoordinates spawn = overworld.getSpawnPoint();
            int safeY = overworld.getTopSolidOrLiquidBlock(spawn.posX, spawn.posZ) + 1;
            player.setPosition(spawn.posX + 0.5, Math.max(1.0, safeY), spawn.posZ + 0.5);
        }

        syncPlayerClientState(player);

        String prefix = EasyRollbackConfig.get().getNotifyPrefix();
        ServerChatHelper.sendToPlayer(player, prefix, LangText.of("easyrollback.chat.new_player_reset"));
    }

    @SuppressWarnings("unchecked")
    private static void syncPlayerClientState(EntityPlayerMP player) {
        if (player.playerNetServerHandler == null) {
            return;
        }
        player.playerNetServerHandler.setPlayerLocation(
                player.posX,
                player.posY,
                player.posZ,
                player.rotationYaw,
                player.rotationPitch);

        player.inventoryContainer.detectAndSendChanges();
        player.sendContainerToPlayer(player.inventoryContainer);
        player.sendPlayerAbilities();
        player.playerNetServerHandler.sendPacket(new S06PacketUpdateHealth(
                player.getHealth(),
                player.getFoodStats().getFoodLevel(),
                player.getFoodStats().getSaturationLevel()));
        player.playerNetServerHandler.sendPacket(new S1FPacketSetExperience(
                player.experience,
                player.experienceTotal,
                player.experienceLevel));
        player.playerNetServerHandler.sendPacket(new S09PacketHeldItemChange(player.inventory.currentItem));

        for (Object effObj : player.getActivePotionEffects()) {
            if (effObj instanceof PotionEffect) {
                player.playerNetServerHandler.sendPacket(
                        new S1DPacketEntityEffect(player.getEntityId(), (PotionEffect) effObj));
            }
        }
    }

    private static void writeCompressedNbt(File file, NBTTagCompound nbt) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try {
            CompressedStreamTools.writeCompressed(nbt, out);
        } finally {
            out.close();
        }
    }

    private static NBTTagCompound readCompressedNbt(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            return CompressedStreamTools.readCompressed(in);
        } finally {
            in.close();
        }
    }
}
