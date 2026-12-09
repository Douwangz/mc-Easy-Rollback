package com.easyrollback.forge1710.rollback;

import com.easyrollback.core.i18n.LangText;
import com.easyrollback.core.model.PlayerPermissionEntry;
import com.easyrollback.core.model.RollbackResult;
import com.easyrollback.forge1710.config.EasyRollbackConfig;
import com.easyrollback.forge1710.data.RollbackPermissionData;
import com.easyrollback.forge1710.util.ServerChatHelper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

/**
 * Enforces host/owner-only initial permissions and allows the owner to grant/revoke
 * backup & rollback access for other players in-game.
 */
public final class PermissionManager {

    private PermissionManager() {
    }

    public static boolean isOwner(EntityPlayerMP player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return false;
        }
        if (server.isSinglePlayer()) {
            String host = server.getServerOwner();
            return host != null && host.equalsIgnoreCase(player.getCommandSenderName());
        }
        String configuredOwner = EasyRollbackConfig.getOwnerName();
        if (configuredOwner != null && !configuredOwner.isEmpty()) {
            return configuredOwner.equalsIgnoreCase(player.getCommandSenderName());
        }
        return player.canCommandSenderUseCommand(4, "easyrollback");
    }

    public static boolean hasBackupPermission(EntityPlayerMP player) {
        if (player == null) {
            return false;
        }
        if (isOwner(player)) {
            return true;
        }
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return false;
        }
        RollbackPermissionData data = RollbackPermissionData.getOrCreate(overworld);
        return data.isAuthorized(player.getUniqueID().toString(), player.getCommandSenderName());
    }

    @SuppressWarnings("unchecked")
    public static List<PlayerPermissionEntry> buildPermissionListForOwner(EntityPlayerMP owner) {
        WorldServer overworld = DimensionManager.getWorld(0);
        RollbackPermissionData data = overworld != null ? RollbackPermissionData.getOrCreate(overworld) : null;

        List<PlayerPermissionEntry> result = new ArrayList<PlayerPermissionEntry>();
        Set<String> seenKeys = new HashSet<String>();

        MinecraftServer server = MinecraftServer.getServer();
        if (server != null && server.getConfigurationManager() != null) {
            List<EntityPlayerMP> onlinePlayers = server.getConfigurationManager().playerEntityList;
            for (EntityPlayerMP p : onlinePlayers) {
                if (p == null || isOwner(p)) {
                    continue;
                }
                String uuid = p.getUniqueID().toString();
                String name = p.getCommandSenderName();
                boolean auth = data != null && data.isAuthorized(uuid, name);
                result.add(new PlayerPermissionEntry(uuid, name, auth, true));
                seenKeys.add(uuid.toLowerCase());
                seenKeys.add(name.toLowerCase());
            }
        }

        if (data != null) {
            for (RollbackPermissionData.AuthorizedRecord rec : data.getEntries()) {
                boolean alreadyOnline = (!rec.uuid.isEmpty() && seenKeys.contains(rec.uuid.toLowerCase()))
                        || (!rec.name.isEmpty() && seenKeys.contains(rec.name.toLowerCase()));
                if (!alreadyOnline) {
                    result.add(new PlayerPermissionEntry(rec.uuid, rec.name, true, false));
                }
            }
        }

        Collections.sort(result, new Comparator<PlayerPermissionEntry>() {
            @Override
            public int compare(PlayerPermissionEntry a, PlayerPermissionEntry b) {
                if (a.isOnline() != b.isOnline()) {
                    return a.isOnline() ? -1 : 1;
                }
                return a.getPlayerName().compareToIgnoreCase(b.getPlayerName());
            }
        });
        return result;
    }

    @SuppressWarnings("unchecked")
    public static RollbackResult modifyPermission(
            EntityPlayerMP actor,
            String targetUuid,
            String targetName,
            boolean grant) {
        if (!isOwner(actor)) {
            return RollbackResult.fail(LangText.of("easyrollback.err.no_permission_owner"));
        }

        String safeUuid = targetUuid != null ? targetUuid.trim() : "";
        String safeName = targetName != null ? targetName.trim() : "";
        if (safeUuid.isEmpty() && safeName.isEmpty()) {
            return RollbackResult.fail(LangText.of("easyrollback.err.empty_player_name"));
        }
        if (safeName.equalsIgnoreCase(actor.getCommandSenderName())) {
            return RollbackResult.fail(LangText.of("easyrollback.err.owner_self"));
        }

        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) {
            return RollbackResult.fail(LangText.of("easyrollback.err.overworld_not_loaded"));
        }

        // Resolve online player if connected so both UUID and username are stored accurately
        EntityPlayerMP onlineTarget = null;
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null && server.getConfigurationManager() != null) {
            List<EntityPlayerMP> players = server.getConfigurationManager().playerEntityList;
            for (EntityPlayerMP p : players) {
                if (p == null) {
                    continue;
                }
                if ((!safeUuid.isEmpty() && safeUuid.equalsIgnoreCase(p.getUniqueID().toString()))
                        || (!safeName.isEmpty() && safeName.equalsIgnoreCase(p.getCommandSenderName()))) {
                    onlineTarget = p;
                    safeUuid = p.getUniqueID().toString();
                    safeName = p.getCommandSenderName();
                    break;
                }
            }
        }

        RollbackPermissionData data = RollbackPermissionData.getOrCreate(overworld);
        if (grant) {
            data.grant(safeUuid, safeName);
            overworld.perWorldStorage.saveAllData();
            if (onlineTarget != null) {
                ServerChatHelper.sendToPlayer(
                        onlineTarget,
                        EasyRollbackConfig.get().getNotifyPrefix(),
                        LangText.of("easyrollback.chat.perm_granted_notice"));
            }
            return RollbackResult.ok(LangText.of("easyrollback.ok.perm_granted", safeName), 0);
        } else {
            data.revoke(safeUuid, safeName);
            overworld.perWorldStorage.saveAllData();
            if (onlineTarget != null) {
                ServerChatHelper.sendToPlayer(
                        onlineTarget,
                        EasyRollbackConfig.get().getNotifyPrefix(),
                        LangText.of("easyrollback.chat.perm_revoked_notice"));
            }
            return RollbackResult.ok(LangText.of("easyrollback.ok.perm_revoked", safeName), 0);
        }
    }
}
