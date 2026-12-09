package com.easyrollback.forge1122.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.forge1122.EasyRollbackMod;
import com.easyrollback.forge1122.config.EasyRollbackConfig;
import com.easyrollback.forge1122.util.ServerChatHelper;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.InventoryEnderChest;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.SPacketEntityEffect;
import net.minecraft.network.play.server.SPacketHeldItemChange;
import net.minecraft.network.play.server.SPacketSetExperience;
import net.minecraft.network.play.server.SPacketUpdateHealth;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.PlayerList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.fml.common.FMLCommonHandler;

/**
 * Captures and hot-restores online & offline player inventories, health/food/XP,
 * active potions, positions, and all third-party mod player NBT, plus {@code level.dat} time/weather.
 *
 * <p>Strategy A for post-backup brand-new players: players without an archived snapshot
 * are reset to Overworld spawn with cleared inventory/ender-chest/XP.
 */
public final class Forge1122PlayerStateManager {

    private Forge1122PlayerStateManager() {
    }

    public static void captureOnlinePlayers(File onlinePlayersDir) {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null || server.getPlayerList() == null) {
            return;
        }
        PlayerList playerList = server.getPlayerList();
        playerList.saveAllPlayerData();

        if (onlinePlayersDir == null) {
            return;
        }
        if (!onlinePlayersDir.exists() && !onlinePlayersDir.mkdirs()) {
            EasyRollbackMod.LOGGER.warn("Failed to create online_players backup dir: {}", onlinePlayersDir.getAbsolutePath());
            return;
        }

        for (EntityPlayerMP player : playerList.getPlayers()) {
            if (player == null) {
                continue;
            }
            NBTTagCompound nbt = new NBTTagCompound();
            player.writeToNBT(nbt);
            File outFile = new File(onlinePlayersDir, player.getUniqueID().toString() + ".dat");
            try {
                writeCompressedNbt(outFile, nbt);
            } catch (IOException e) {
                EasyRollbackMod.LOGGER.warn("Failed to capture online player NBT for " + player.getName(), e);
            }
        }
    }

    public static int restoreAllPlayersAndWorldMeta(WorldServer overworld, File metaSnapshotDir, File worldRootDir) {
        if (metaSnapshotDir == null || !metaSnapshotDir.isDirectory()) {
            return 0;
        }

        File archivedLevelDat = new File(metaSnapshotDir, "level.dat");
        NBTTagCompound levelRootNbt = null;
        if (archivedLevelDat.isFile() && overworld != null) {
            try {
                levelRootNbt = readCompressedNbt(archivedLevelDat);
                if (levelRootNbt != null && levelRootNbt.hasKey("Data", Constants.NBT.TAG_COMPOUND)) {
                    NBTTagCompound dataTag = levelRootNbt.getCompoundTag("Data");
                    WorldInfo info = overworld.getWorldInfo();
                    if (dataTag.hasKey("Time", Constants.NBT.TAG_ANY_NUMERIC)) {
                        info.setWorldTotalTime(dataTag.getLong("Time"));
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

        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null || server.getPlayerList() == null) {
            return 0;
        }
        PlayerList playerList = server.getPlayerList();

        int restoredCount = 0;
        List<EntityPlayerMP> snapshotPlayers = new ArrayList<EntityPlayerMP>(playerList.getPlayers());
        for (EntityPlayerMP player : snapshotPlayers) {
            if (player == null) {
                continue;
            }
            try {
                NBTTagCompound snapNbt = resolvePlayerSnapshotNbt(
                        server, player, onlineDir, archivedPlayerDir, levelRootNbt);
                if (snapNbt != null) {
                    applySnapshotToOnlinePlayer(playerList, player, snapNbt);
                } else {
                    resetPostBackupNewPlayer(playerList, overworld, player);
                }
                restoredCount++;
            } catch (Throwable t) {
                EasyRollbackMod.LOGGER.error("Failed to restore online player " + player.getName(), t);
            }
        }

        playerList.saveAllPlayerData();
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

        if (server != null
                && server.isSinglePlayer()
                && player.getName().equals(server.getServerOwner())
                && levelRootNbt != null
                && levelRootNbt.hasKey("Data", Constants.NBT.TAG_COMPOUND)) {
            NBTTagCompound data = levelRootNbt.getCompoundTag("Data");
            if (data.hasKey("Player", Constants.NBT.TAG_COMPOUND)) {
                return data.getCompoundTag("Player");
            }
        }
        return null;
    }

    private static void applySnapshotToOnlinePlayer(
            PlayerList playerList,
            EntityPlayerMP player,
            NBTTagCompound snapNbt) {
        player.closeScreen();
        player.inventory.setItemStack(ItemStack.EMPTY);

        if (snapNbt.hasKey("Dimension", Constants.NBT.TAG_ANY_NUMERIC)) {
            int targetDim = snapNbt.getInteger("Dimension");
            if (targetDim != player.dimension && DimensionManager.getWorld(targetDim) != null) {
                transferWithoutPortal(playerList, player, targetDim);
            }
        }

        player.clearActivePotions();
        player.inventory.clear();
        player.readFromNBT(snapNbt);

        float maxHealth = Math.max(1.0F, player.getMaxHealth());
        if (player.getHealth() > maxHealth) {
            player.setHealth(maxHealth);
        } else if (player.getHealth() <= 0.0F) {
            player.setHealth(1.0F);
        }

        WorldServer targetWorld = player.getServerWorld();
        if (targetWorld != null) {
            int bx = MathHelper.floor(player.posX);
            int by = MathHelper.floor(player.posY);
            int bz = MathHelper.floor(player.posZ);
            boolean insideSolid = targetWorld.getBlockState(new BlockPos(bx, by, bz)).getMaterial().isSolid()
                    || targetWorld.getBlockState(new BlockPos(bx, by + 1, bz)).getMaterial().isSolid();
            if (insideSolid || by < 1) {
                int safeY = targetWorld.getTopSolidOrLiquidBlock(new BlockPos(bx, 0, bz)).getY() + 1;
                player.setPosition(player.posX, Math.max(1.0, safeY), player.posZ);
            }
        }

        syncPlayerClientState(player);
    }

    private static void resetPostBackupNewPlayer(
            PlayerList playerList,
            WorldServer overworld,
            EntityPlayerMP player) {
        player.closeScreen();
        player.inventory.setItemStack(ItemStack.EMPTY);

        if (player.dimension != 0 && DimensionManager.getWorld(0) != null) {
            transferWithoutPortal(playerList, player, 0);
        }

        player.clearActivePotions();
        player.inventory.clear();
        InventoryEnderChest enderChest = player.getInventoryEnderChest();
        if (enderChest != null) {
            for (int i = 0; i < enderChest.getSizeInventory(); i++) {
                enderChest.setInventorySlotContents(i, ItemStack.EMPTY);
            }
        }

        player.experienceLevel = 0;
        player.experienceTotal = 0;
        player.experience = 0.0F;
        player.setHealth(player.getMaxHealth());
        player.getFoodStats().addStats(20, 5.0F);
        player.inventory.currentItem = 0;

        if (overworld != null) {
            BlockPos spawn = overworld.getSpawnPoint();
            int safeY = overworld.getTopSolidOrLiquidBlock(new BlockPos(spawn.getX(), 0, spawn.getZ())).getY() + 1;
            player.setPosition(spawn.getX() + 0.5, Math.max(1.0, safeY), spawn.getZ() + 0.5);
        }

        syncPlayerClientState(player);

        String prefix = EasyRollbackConfig.get().getNotifyPrefix();
        ServerChatHelper.sendToPlayer(player, prefix, LangText.of("easyrollback.chat.new_player_reset"));
    }

    private static void transferWithoutPortal(PlayerList playerList, EntityPlayerMP player, int targetDim) {
        playerList.transferPlayerToDimension(player, targetDim, new ITeleporter() {
            @Override
            public void placeEntity(World world, Entity entity, float yaw) {
                // Keep exact coordinates; no portal placement.
            }
        });
    }

    private static void syncPlayerClientState(EntityPlayerMP player) {
        if (player.connection == null) {
            return;
        }
        player.connection.setPlayerLocation(
                player.posX, player.posY, player.posZ, player.rotationYaw, player.rotationPitch);

        player.inventoryContainer.detectAndSendChanges();
        player.sendContainerToPlayer(player.inventoryContainer);
        player.sendPlayerAbilities();
        player.connection.sendPacket(new SPacketUpdateHealth(
                player.getHealth(),
                player.getFoodStats().getFoodLevel(),
                player.getFoodStats().getSaturationLevel()));
        player.connection.sendPacket(new SPacketSetExperience(
                player.experience,
                player.experienceTotal,
                player.experienceLevel));
        player.connection.sendPacket(new SPacketHeldItemChange(player.inventory.currentItem));

        for (PotionEffect eff : player.getActivePotionEffects()) {
            player.connection.sendPacket(new SPacketEntityEffect(player.getEntityId(), eff));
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
